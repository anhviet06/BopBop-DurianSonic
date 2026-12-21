//! Public API: PCM + sample rate -> per-tap and whole-recording class probabilities.
use crate::aggregate::{aggregate, entropy};
use crate::dsp::{build_3ch_spectrogram, normalize_3ch_spectrogram, ChannelNormStats};
use crate::error::CoreError;
use crate::meta::BundleMeta;
use crate::model::{DurianMobileNetV4, PoolingMode};
use crate::taps::{DetectionMode, Extraction, StrictGate, TapExtractor};
use burn::tensor::{Device, Tensor, TensorData};
use ndarray::Array2;
use std::path::Path;

/// Exact parameter count of MobileNetV4-Conv-Small + AcousticFusionHead (freq_preserve, 4 bands, head 128), measured on the original code.
pub const EXPECTED_NUM_PARAMS: usize = 2_752_835;

/// Class order used by the original: 0 = Unripe, 1 = Ripe, 2 = Overripe.
pub const CLASS_NAMES: [&str; 3] = ["Unripe", "Ripe", "Overripe"];

#[derive(Debug, Clone)]
pub struct Analysis {
    /// Taps used (at most 12).
    pub valid_taps: usize,
    /// Onsets found before the 12-tap cap.
    pub onsets_found: usize,
    pub tap_probs: Vec<[f32; 3]>,
    /// Shannon entropy per tap (nats; max ln 3 = 1.0986).
    pub tap_entropy: Vec<f32>,
    pub recording_probs: [f32; 3],
    pub recording_entropy: f32,
    /// argmax of `recording_probs` (index into `CLASS_NAMES`). NOT a decision: "Chưa chắc" is applied by the app.
    pub predicted_class: usize,
    /// True only in `OriginalCompat` mode when the loudest-frame fallback was used.
    pub used_fallback: bool,
}

pub struct Analyzer {
    model: DurianMobileNetV4,
    extractor: TapExtractor,
    norm: ChannelNormStats,
    device: Device,
}

impl Analyzer {
    /// Load `<stem>.mpk` weights and the pipeline-written meta JSON text.
    pub fn load(mpk_path: &Path, meta_json: &str) -> Result<Self, CoreError> {
        let meta = BundleMeta::from_json(meta_json)?;
        let device = Device::flex();
        let model = DurianMobileNetV4::new(
            PoolingMode::FreqPreserve { freq_bands: meta.freq_bands.unwrap_or(4) },
            meta.head_proj_dim,
            meta.num_classes,
            0.0,
            &device,
        );
        let model = model.load_mpk(mpk_path).map_err(|e| CoreError::ModelLoad(format!("{e:#}")))?;
        let n = model.num_params_count();
        // The architecture is fixed, so the model must always have exactly this many parameters.
        if n != EXPECTED_NUM_PARAMS {
            return Err(CoreError::MetaInvalid(format!(
                "parameter count mismatch: model has {n}, expected {EXPECTED_NUM_PARAMS}"
            )));
        }
        // meta.num_parameters == 0 means "not recorded" (the real meta.json has 0). A non-zero value must match.
        if meta.num_parameters != 0 && meta.num_parameters != n {
            return Err(CoreError::MetaInvalid(format!(
                "parameter count mismatch: model {n}, meta {}",
                meta.num_parameters
            )));
        }
        Ok(Self { model, extractor: TapExtractor::new(), norm: meta.norm_stats(), device })
    }

    /// Test/parity constructor: caller supplies model and stats (no meta checks).
    pub fn from_parts(model: DurianMobileNetV4, norm: ChannelNormStats) -> Self {
        Self { model, extractor: TapExtractor::new(), norm, device: Device::flex() }
    }

    pub fn extractor(&self) -> &TapExtractor {
        &self.extractor
    }

    pub fn num_params(&self) -> usize {
        self.model.num_params_count()
    }

    /// Analyse a whole recording. `mode` should be `Strict` in the app.
    pub fn analyze(&self, pcm: &[f32], sample_rate: u32, mode: DetectionMode) -> Result<Analysis, CoreError> {
        self.analyze_gated(pcm, sample_rate, mode, &StrictGate::default())
    }

    /// Same, with the noise gate values supplied by the caller (the app reads them from thresholds.json).
    pub fn analyze_gated(
        &self,
        pcm: &[f32],
        sample_rate: u32,
        mode: DetectionMode,
        gate: &StrictGate,
    ) -> Result<Analysis, CoreError> {
        let ex = self.extractor.extract_gated(pcm, sample_rate, mode, gate)?;
        self.classify(&ex)
    }

    /// Run the model on already-extracted taps.
    pub fn classify(&self, ex: &Extraction) -> Result<Analysis, CoreError> {
        let n = ex.taps.len();
        if n == 0 {
            return Err(CoreError::NoTapsDetected);
        }
        let mut mel = Vec::with_capacity(n * 3 * 128 * 128);
        let mut phys = Vec::with_capacity(n * 4);
        for tap in &ex.taps {
            let log_mel = Array2::from_shape_vec((128, 128), tap.log_mel.clone())
                .map_err(|e| CoreError::Inference(e.to_string()))?;
            let ch = build_3ch_spectrogram(&log_mel);
            mel.extend(normalize_3ch_spectrogram(&ch, &self.norm));
            phys.extend_from_slice(&tap.physics);
        }
        let mel_t = Tensor::<4>::from_data(TensorData::new(mel, [n, 3, 128, 128]), &self.device);
        let phys_t = Tensor::<2>::from_data(TensorData::new(phys, [n, 4]), &self.device);
        let probs = self.model.forward_proba(mel_t, phys_t);
        let flat: Vec<f32> = probs
            .into_data()
            .to_vec::<f32>()
            .map_err(|e| CoreError::Inference(format!("{e:?}")))?;
        if flat.len() != n * 3 || flat.iter().any(|p| !p.is_finite()) {
            return Err(CoreError::Inference("model produced non-finite or wrongly-shaped output".into()));
        }
        let tap_probs: Vec<[f32; 3]> = flat.chunks_exact(3).map(|c| [c[0], c[1], c[2]]).collect();
        let tap_entropy = tap_probs.iter().map(entropy).collect();
        let recording_probs = aggregate(&tap_probs);
        let predicted_class = (0..3)
            .max_by(|&a, &b| recording_probs[a].partial_cmp(&recording_probs[b]).unwrap_or(std::cmp::Ordering::Equal))
            .unwrap_or(0);
        Ok(Analysis {
            valid_taps: n,
            onsets_found: ex.onsets_found,
            tap_probs,
            tap_entropy,
            recording_entropy: entropy(&recording_probs),
            recording_probs,
            predicted_class,
            used_fallback: ex.used_fallback,
        })
    }
}

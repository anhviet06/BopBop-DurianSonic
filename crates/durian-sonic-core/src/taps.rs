//! Tap extraction: mirrors `training::extraction::extract_tap_samples_from_waveform` (canonical,
//! non-train branch) from the original crate, with an explicit strict mode for the app.
use crate::dsp::{
    build_mel_filterbank, detect_onset_centers, extract_tap_features, normalize_peak, resample_mono,
    ImpulseConfig, SpectrogramConfig,
};
use crate::error::CoreError;
use ndarray::Array2;

/// Original code keeps at most this many taps per recording.
pub const MAX_TAPS_PER_RECORDING: usize = 12;

/// Noise gate applied in `Strict` mode only (never in `OriginalCompat`). TẠM: the app passes the values from
/// `android/app/src/main/assets/thresholds.json`; `Default` exists for tests and callers that do not care.
///
/// A candidate tap is kept only if its peak 256-sample RMS is at least `min_peak_to_floor` times the recording's noise
/// floor (median frame RMS) and at least `min_peak_rms` in absolute terms. Steady noise has peaks of ~1-1.5x its own
/// median, so it is rejected; a real tap rises >10x above the floor. Spectral "sharpness" is deliberately NOT used:
/// bright (high-pitched) taps may be unripe fruit and must not be dropped.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct StrictGate {
    pub min_peak_to_floor: f32,
    pub min_peak_rms: f32,
}

impl Default for StrictGate {
    fn default() -> Self {
        Self { min_peak_to_floor: 4.0, min_peak_rms: 0.002 }
    }
}

/// Result of the cheap live count (no spectrogram, no model).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct TapCount {
    /// Taps that already have a full 0.8 s window (at most 12).
    pub count: usize,
    /// Position of the last counted tap, in samples at 22,050 Hz (0 when `count == 0`).
    pub last_center_22k: usize,
    /// Length of the audio that was counted, in samples at 22,050 Hz.
    pub samples_22k: usize,
}

const ENV_FRAME: usize = 256;

fn rms_envelope(samples: &[f32]) -> Vec<f32> {
    samples
        .chunks(ENV_FRAME)
        .map(|c| (c.iter().map(|x| x * x).sum::<f32>() / c.len() as f32).sqrt())
        .collect()
}

fn apply_gate(samples: &[f32], centers: Vec<usize>, gate: &StrictGate) -> Vec<usize> {
    if centers.is_empty() {
        return centers;
    }
    let env = rms_envelope(samples);
    let mut sorted = env.clone();
    sorted.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
    let floor = sorted[sorted.len() / 2];
    let needed = (gate.min_peak_to_floor * floor).max(gate.min_peak_rms);
    centers
        .into_iter()
        .filter(|&c| env.get(c / ENV_FRAME).map(|&p| p >= needed).unwrap_or(false))
        .collect()
}

/// What to do when no onset is found.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum DetectionMode {
    /// App behaviour: empty / too short / no tap -> error.
    Strict,
    /// Original behaviour kept ONLY for parity checks: short audio -> tap at 0; no onset ->
    /// loudest 256-sample frame (`used_fallback = true`).
    OriginalCompat,
}

/// One tap, before normalisation: 128x128 Log-Mel (row-major, 16384 values) and 4 physics features.
#[derive(Debug, Clone)]
pub struct Tap {
    pub center_sample: usize,
    pub log_mel: Vec<f32>,
    pub physics: [f32; 4],
}

#[derive(Debug, Clone)]
pub struct Extraction {
    pub taps: Vec<Tap>,
    pub used_fallback: bool,
    /// Number of onsets found before the 12-tap cap.
    pub onsets_found: usize,
}

pub struct TapExtractor {
    pub impulse_cfg: ImpulseConfig,
    pub spec_cfg: SpectrogramConfig,
    mel_basis: Array2<f32>,
}

impl Default for TapExtractor {
    fn default() -> Self {
        Self::new()
    }
}

impl TapExtractor {
    /// Default config of the original (22,050 Hz, 0.8 s, 128 mels, 50-8000 Hz, top_db 80).
    pub fn new() -> Self {
        let impulse_cfg = ImpulseConfig::default();
        let spec_cfg = SpectrogramConfig::default();
        let mel_basis = build_mel_filterbank(
            spec_cfg.sample_rate,
            spec_cfg.n_fft,
            spec_cfg.n_mels,
            spec_cfg.fmin,
            spec_cfg.fmax,
        );
        Self { impulse_cfg, spec_cfg, mel_basis }
    }

    /// Validate raw input and resample to the target rate.
    pub fn prepare(&self, pcm: &[f32], sample_rate: u32) -> Result<Vec<f32>, CoreError> {
        if pcm.is_empty() {
            return Err(CoreError::EmptyAudio);
        }
        if !(1_000..=384_000).contains(&sample_rate) {
            return Err(CoreError::InvalidSampleRate(sample_rate));
        }
        if pcm.iter().any(|x| !x.is_finite()) {
            return Err(CoreError::InvalidSamples);
        }
        resample_mono(pcm, sample_rate, self.impulse_cfg.target_sr)
            .map_err(|e| CoreError::Resample(format!("{e:#}")))
    }

    /// Extract taps from audio ALREADY at the target rate (22,050 Hz). `Strict` uses the default [`StrictGate`].
    pub fn extract_from_target_rate(&self, samples: &[f32], mode: DetectionMode) -> Result<Extraction, CoreError> {
        self.extract_from_target_rate_gated(samples, mode, &StrictGate::default())
    }

    pub fn extract_from_target_rate_gated(
        &self,
        samples: &[f32],
        mode: DetectionMode,
        gate: &StrictGate,
    ) -> Result<Extraction, CoreError> {
        let win_len = self.impulse_cfg.window_samples();
        if samples.is_empty() {
            return Err(CoreError::EmptyAudio);
        }
        if mode == DetectionMode::Strict && samples.len() < win_len {
            let sr = self.impulse_cfg.target_sr as u64;
            return Err(CoreError::TooShort {
                got_ms: (samples.len() as u64 * 1000 / sr) as u32,
                need_ms: (win_len as u64 * 1000 / sr) as u32,
            });
        }

        let mut centers = detect_onset_centers(samples, &self.impulse_cfg);
        if mode == DetectionMode::Strict {
            centers = apply_gate(samples, centers, gate);
        }
        let onsets_found = centers.len();
        let pre_len = self.impulse_cfg.pre_onset_samples();

        if centers.len() > MAX_TAPS_PER_RECORDING {
            let mut scored: Vec<(usize, f32)> = centers
                .into_iter()
                .map(|c| {
                    let start = c.saturating_sub(pre_len / 2);
                    let end = (c + pre_len).min(samples.len());
                    let slice = &samples[start..end];
                    let rms = if slice.is_empty() {
                        0.0
                    } else {
                        (slice.iter().map(|&x| x * x).sum::<f32>() / slice.len() as f32).sqrt()
                    };
                    (c, rms)
                })
                .collect();
            scored.sort_by(|a, b| b.1.partial_cmp(&a.1).unwrap_or(std::cmp::Ordering::Equal));
            scored.truncate(MAX_TAPS_PER_RECORDING);
            scored.sort_by_key(|&(c, _)| c);
            centers = scored.into_iter().map(|(c, _)| c).collect();
        }

        let mut used_fallback = false;
        if centers.is_empty() {
            if mode == DetectionMode::Strict {
                return Err(CoreError::NoTapsDetected);
            }
            used_fallback = true;
            if samples.len() < win_len {
                centers.push(samples.len() / 2);
            } else {
                let frame_size = 256;
                let mut max_rms = 0.0;
                let mut max_idx = 0;
                for i in (0..samples.len().saturating_sub(frame_size)).step_by(frame_size) {
                    let rms: f32 = samples[i..i + frame_size].iter().map(|&x| x * x).sum::<f32>()
                        / frame_size as f32;
                    if rms > max_rms {
                        max_rms = rms;
                        max_idx = i + frame_size / 2;
                    }
                }
                centers.push(max_idx);
            }
        }

        let taps = centers
            .iter()
            .map(|&center| {
                let raw_start = center.saturating_sub(pre_len);
                let window = if samples.len() < win_len {
                    let copy_start = raw_start.min(samples.len());
                    let available = samples.len() - copy_start;
                    let mut padded = vec![0.0; win_len];
                    padded[..available].copy_from_slice(&samples[copy_start..]);
                    normalize_peak(&padded)
                } else {
                    let start = raw_start.min(samples.len() - win_len);
                    normalize_peak(&samples[start..start + win_len])
                };
                let feats = extract_tap_features(&window, &self.spec_cfg, &self.mel_basis);
                Tap {
                    center_sample: center,
                    log_mel: feats.mel_spec.iter().copied().collect(),
                    physics: feats.physics_features,
                }
            })
            .collect();

        Ok(Extraction { taps, used_fallback, onsets_found })
    }

    /// Strict path used by the app: validate -> resample -> extract (default gate).
    pub fn extract(&self, pcm: &[f32], sample_rate: u32, mode: DetectionMode) -> Result<Extraction, CoreError> {
        self.extract_gated(pcm, sample_rate, mode, &StrictGate::default())
    }

    pub fn extract_gated(
        &self,
        pcm: &[f32],
        sample_rate: u32,
        mode: DetectionMode,
        gate: &StrictGate,
    ) -> Result<Extraction, CoreError> {
        let samples = self.prepare(pcm, sample_rate)?;
        self.extract_from_target_rate_gated(&samples, mode, gate)
    }

    /// Cheap live counter for the "listening" screen: same onset detector and gate as the final analysis,
    /// but no spectrogram and no model. It only drives the on-screen number and the auto-stop; the result
    /// always comes from [`Self::extract_gated`] on the whole recording.
    pub fn count_taps(&self, pcm: &[f32], sample_rate: u32, gate: &StrictGate) -> Result<TapCount, CoreError> {
        let samples = self.prepare(pcm, sample_rate)?;
        let n = samples.len();
        if n < self.impulse_cfg.window_samples() {
            return Ok(TapCount { count: 0, last_center_22k: 0, samples_22k: n });
        }
        let centers = apply_gate(&samples, detect_onset_centers(&samples, &self.impulse_cfg), gate);
        let count = centers.len().min(MAX_TAPS_PER_RECORDING);
        let last = centers.last().copied().unwrap_or(0);
        Ok(TapCount { count, last_center_22k: last, samples_22k: n })
    }
}

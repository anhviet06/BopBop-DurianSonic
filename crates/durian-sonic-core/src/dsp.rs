//! DSP copied from `durian-sonic/src/dsp.rs` (resample, onset detection, Log-Mel, physics features).
//! Decoding (symphonia) and `DspConfig` conversions removed. Numeric code is unchanged.
//! Parity with the original is enforced by `tests/golden_parity.rs` and root `tests/core_parity.rs`.


use anyhow::{anyhow, Context, Result};
use ndarray::Array2;
use serde::{Deserialize, Serialize};


/// Resample mono audio from source to target sample rate.
///
/// Uses rubato 5.1.0 FFT resampling with anti-aliasing filter and automatic
/// startup delay trimming. Identity passthrough when src_sr == target_sr.
///
/// # Arguments
///
/// * `samples` - Input mono waveform
/// * `src_sr` - Source sample rate (must be > 0)
/// * `target_sr` - Target sample rate (must be > 0)
///
/// # Returns
///
/// Resampled waveform with length round(N_src * target_sr / src_sr)
///
/// # Errors
///
/// Returns error if samples is empty, or if src_sr or target_sr is 0
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::resample_mono;
///
/// let samples = vec![0.5, -0.3, 0.8];
/// let resampled = resample_mono(&samples, 22_050, 22_050).unwrap();
/// assert_eq!(resampled.len(), samples.len());
/// ```
pub fn resample_mono(samples: &[f32], src_sr: u32, target_sr: u32) -> Result<Vec<f32>> {
    anyhow::ensure!(!samples.is_empty(), "Input samples cannot be empty");
    anyhow::ensure!(src_sr > 0, "Source sample rate must be > 0");
    anyhow::ensure!(target_sr > 0, "Target sample rate must be > 0");

    if src_sr == target_sr {
        return Ok(samples.to_vec());
    }

    use rubato::{audioadapter_buffers::direct::InterleavedSlice, Fft, FixedSync, Resampler};

    let mut resampler = Fft::<f32>::new(
        src_sr as usize,
        target_sr as usize,
        1024,
        1,
        FixedSync::Both,
    )
    .context("Failed to create FFT resampler")?;

    let input_adapter = InterleavedSlice::new(samples, 1, samples.len())
        .context("Failed to create input adapter")?;

    let output = resampler
        .process_all(&input_adapter, samples.len(), None)
        .context("Failed to resample audio")?;

    let expected_len =
        ((samples.len() as f64) * (target_sr as f64) / (src_sr as f64)).round() as usize;
    let mut resampled = output.take_data();

    if resampled.len() > expected_len {
        resampled.truncate(expected_len);
    } else if resampled.len() < expected_len {
        resampled.resize(expected_len, 0.0);
    }

    Ok(resampled)
}


/// Configuration for transient tap onset detection and window extraction.
///
/// Encapsulates physical time-domain parameters for detecting percussive impulses
/// in 22,050 Hz mono waveforms and extracting normalized 0.8s tap windows.
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::ImpulseConfig;
/// use durian_sonic::config::DspConfig;
///
/// let cfg = ImpulseConfig::default();
/// assert_eq!(cfg.window_samples(), 17_640);
/// assert_eq!(cfg.pre_onset_samples(), 2_205);
///
/// let dsp_cfg = DspConfig::default();
/// let impulse_cfg = ImpulseConfig::from(&dsp_cfg);
/// assert_eq!(impulse_cfg.target_sr, 22_050);
/// ```
#[derive(Debug, Clone, PartialEq)]
pub struct ImpulseConfig {
    /// Unified target mono sampling rate (> 0)
    pub target_sr: u32,
    /// Total duration of an extracted tap impulse window (> 0.0)
    pub window_sec: f32,
    /// Attack lead-in before RMS peak (100 ms, >= 0.0 and < window_sec)
    pub pre_onset_sec: f32,
    /// Minimum refractory interval between consecutive tap peaks (400 ms, > 0.0)
    pub min_interval_sec: f32,
    /// Adaptive RMS threshold ratio (> 0.0 and <= 1.0, floored at 1e-4)
    pub threshold_ratio: f32,
}

impl Default for ImpulseConfig {
    fn default() -> Self {
        Self {
            target_sr: 22_050,
            window_sec: 0.8,
            pre_onset_sec: 0.1,
            min_interval_sec: 0.4,
            threshold_ratio: 0.25,
        }
    }
}


impl ImpulseConfig {
    /// Total window length in samples (window_sec * target_sr, rounded)
    pub fn window_samples(&self) -> usize {
        (self.window_sec * self.target_sr as f32).round() as usize
    }

    /// Pre-onset lead-in length in samples (pre_onset_sec * target_sr, rounded)
    pub fn pre_onset_samples(&self) -> usize {
        (self.pre_onset_sec * self.target_sr as f32).round() as usize
    }

    /// Minimum gap between consecutive peaks in samples (min_interval_sec * target_sr, rounded)
    pub fn min_gap_samples(&self) -> usize {
        (self.min_interval_sec * self.target_sr as f32).round() as usize
    }
}

/// Configuration for STFT power spectrogram and Log-Mel filterbank.
///
/// Encapsulates time-frequency transformation parameters for computing
/// 128-frame 1024-point RealFFT power spectrograms and projecting onto
/// 128 Mel frequency bands over 50-8,000 Hz.
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::SpectrogramConfig;
///
/// let cfg = SpectrogramConfig::default();
/// assert_eq!(cfg.num_freq_bins(), 513);
/// assert_eq!(cfg.n_mels, 128);
/// ```
#[derive(Debug, Clone, PartialEq)]
pub struct SpectrogramConfig {
    /// Input waveform sampling rate (> 0)
    pub sample_rate: u32,
    /// Hann window & RealFFT size (> 0, power of two; frequency bin width ~21.533 Hz)
    pub n_fft: usize,
    /// STFT frame step size (> 0; frame 127 ends at sample 127 * 128 + 1024 = 17,280)
    pub hop_length: usize,
    /// Number of triangular Mel filterbank channels (> 0)
    pub n_mels: usize,
    /// Lower frequency cutoff (>= 0.0 and < fmax)
    pub fmin: f32,
    /// Upper frequency cutoff (> fmin and <= sample_rate / 2.0)
    pub fmax: f32,
    /// Dynamic range below window maximum power before clamping (> 0.0)
    pub top_db: f32,
}

impl Default for SpectrogramConfig {
    fn default() -> Self {
        Self {
            sample_rate: 22_050,
            n_fft: 1024,
            hop_length: 128,
            n_mels: 128,
            fmin: 50.0,
            fmax: 8_000.0,
            top_db: 80.0,
        }
    }
}


impl SpectrogramConfig {
    /// Number of non-negative frequency bins in RealFFT output (n_fft / 2 + 1)
    pub fn num_freq_bins(&self) -> usize {
        self.n_fft / 2 + 1
    }
}

/// Combined dual-branch feature representation for a single tap impulse.
///
/// Contains both a 128x128 Log-Mel spectrogram (visual CNN input) and
/// 4 normalized acoustic physics features (auxiliary MLP input).
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::TapFeatures;
/// use ndarray::Array2;
///
/// let mel_spec = Array2::<f32>::zeros((128, 128));
/// let physics = [0.5, 0.6, 0.7, 0.8];
/// let features = TapFeatures {
///     mel_spec,
///     physics_features: physics,
/// };
/// assert_eq!(features.mel_spec.dim(), (128, 128));
/// assert_eq!(features.physics_features.len(), 4);
/// ```
#[derive(Debug, Clone, PartialEq)]
pub struct TapFeatures {
    /// Log-Mel spectrogram (0.0 = -80 dB noise floor, 1.0 = 0 dB peak)
    pub mel_spec: Array2<f32>,
    /// [f_peak, C_s, R_85, beta_decay] all in [0.0, 1.0]
    pub physics_features: [f32; 4],
}

/// Normalize a waveform to peak amplitude 1.0.
///
/// Divides every sample by the maximum absolute amplitude, with a denominator
/// floor of 1e-8 to safely handle all-zero silent inputs without producing NaN.
///
/// # Arguments
///
/// * `window` - Input waveform slice
///
/// # Returns
///
/// Normalized waveform with peak absolute amplitude 1.0 (or 0.0 for silent input)
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::normalize_peak;
///
/// let signal = vec![0.5, -0.8, 0.3];
/// let normalized = normalize_peak(&signal);
/// assert!((normalized.iter().map(|x| x.abs()).fold(0.0f32, f32::max) - 1.0).abs() < 1e-6);
///
/// let silent = vec![0.0; 1000];
/// let normalized_silent = normalize_peak(&silent);
/// assert!(normalized_silent.iter().all(|&x| x == 0.0));
/// ```
pub fn normalize_peak(window: &[f32]) -> Vec<f32> {
    let peak = window
        .iter()
        .map(|x| x.abs())
        .fold(0.0f32, f32::max)
        .max(1e-8);
    window.iter().map(|x| x / peak).collect()
}

/// Detect onset centers in mono waveform using short-time RMS envelope.
///
/// Scans the input signal in non-overlapping 256-sample frames (~11.61 ms at 22,050 Hz),
/// computes RMS energy per frame, and identifies local peaks above an adaptive threshold
/// separated by at least min_interval_sec (0.4s refractory period).
///
/// # Arguments
///
/// * `samples` - Input mono waveform at target_sr Hz
/// * `cfg` - Impulse detection configuration
///
/// # Returns
///
/// Vector of sample indices marking detected onset centers
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{ImpulseConfig, detect_onset_centers};
///
/// let cfg = ImpulseConfig::default();
/// let samples = vec![0.0; 50_000];
/// let centers = detect_onset_centers(&samples, &cfg);
/// ```
pub fn detect_onset_centers(samples: &[f32], cfg: &ImpulseConfig) -> Vec<usize> {
    let win_len = cfg.window_samples();

    if samples.is_empty() || win_len == 0 {
        return Vec::new();
    }

    if samples.len() < win_len {
        return vec![0];
    }

    const ENV_FRAME: usize = 256;

    let rms_envelope: Vec<f32> = samples
        .chunks(ENV_FRAME)
        .map(|chunk| {
            let sum_sq: f32 = chunk.iter().map(|x| x * x).sum();
            (sum_sq / chunk.len() as f32).sqrt()
        })
        .collect();

    if rms_envelope.len() < 3 {
        return Vec::new();
    }

    let max_rms = rms_envelope.iter().cloned().fold(0.0f32, f32::max);
    let threshold = (max_rms * cfg.threshold_ratio).max(1e-4);

    let pre_len = cfg.pre_onset_samples();
    let min_gap = cfg.min_gap_samples();

    let mut centers = Vec::new();

    for i in 1..(rms_envelope.len() - 1) {
        let is_peak = rms_envelope[i] >= threshold
            && rms_envelope[i] >= rms_envelope[i - 1]
            && rms_envelope[i] > rms_envelope[i + 1];

        if !is_peak {
            continue;
        }

        let center_sample = i * ENV_FRAME;

        if let Some(&prev_center) = centers.last() {
            if center_sample.saturating_sub(prev_center) < min_gap {
                continue;
            }
        }

        let start = center_sample.saturating_sub(pre_len);
        if start + win_len > samples.len() {
            break;
        }

        centers.push(center_sample);
    }

    centers
}

/// Extract normalized tap impulse windows from mono waveform.
///
/// Delegates onset detection to detect_onset_centers, then slices out 0.8s windows
/// (-100ms pre-onset to +700ms decay tail) and normalizes each to peak amplitude 1.0.
///
/// # Arguments
///
/// * `samples` - Input mono waveform at target_sr Hz
/// * `cfg` - Impulse detection configuration
///
/// # Returns
///
/// Vector of normalized tap windows, each of length window_samples() (17,640)
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{ImpulseConfig, extract_tap_impulses};
///
/// let cfg = ImpulseConfig::default();
/// let samples = vec![0.5; 50_000];
/// let impulses = extract_tap_impulses(&samples, &cfg);
/// ```
pub fn extract_tap_impulses(samples: &[f32], cfg: &ImpulseConfig) -> Vec<Vec<f32>> {
    let win_len = cfg.window_samples();

    if samples.is_empty() || win_len == 0 {
        return Vec::new();
    }

    if samples.len() < win_len {
        let mut padded = samples.to_vec();
        padded.resize(win_len, 0.0);
        return vec![normalize_peak(&padded)];
    }

    let centers = detect_onset_centers(samples, cfg);
    let pre_len = cfg.pre_onset_samples();

    centers
        .into_iter()
        .map(|center| {
            let start = center.saturating_sub(pre_len);
            let window = &samples[start..(start + win_len)];
            normalize_peak(window)
        })
        .collect()
}

/// Compute single-pass STFT power spectrogram using RealFFT.
///
/// Uses 1024-point FFT with 128-sample hop, always producing shape (513, 128).
/// Each frame is Hann-windowed before FFT. Power = |FFT|^2 (unfloored raw power).
/// Out-of-bounds frames are zero-padded.
///
/// # Arguments
///
/// * `audio` - Input mono waveform (typically 17,640 samples for 0.8s window)
/// * `cfg` - Spectrogram configuration
///
/// # Returns
///
/// Power spectrogram of shape (513, 128) with unfloored raw power values
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{SpectrogramConfig, compute_power_spectrogram};
///
/// let cfg = SpectrogramConfig::default();
/// let signal = vec![0.0; 17_640];
/// let spec = compute_power_spectrogram(&signal, &cfg);
/// assert_eq!(spec.shape(), &[513, 128]);
/// ```
pub fn compute_power_spectrogram(audio: &[f32], cfg: &SpectrogramConfig) -> Array2<f32> {
    use realfft::RealFftPlanner;
    use std::f32::consts::PI;

    let n_fft = cfg.n_fft;
    let hop = cfg.hop_length;
    let n_bins = n_fft / 2 + 1;
    let target_frames = 128;

    let mut planner = RealFftPlanner::<f32>::new();
    let r2c = planner.plan_fft_forward(n_fft);
    let mut spectrum = r2c.make_output_vec();

    let hann: Vec<f32> = (0..n_fft)
        .map(|i| 0.5 * (1.0 - (2.0 * PI * i as f32 / n_fft as f32).cos()))
        .collect();

    let mut power_spec = Array2::<f32>::zeros((n_bins, target_frames));

    for frame_idx in 0..target_frames {
        let frame_start = frame_idx * hop;
        let mut windowed = vec![0.0f32; n_fft];

        for i in 0..n_fft {
            let sample_idx = frame_start + i;
            if sample_idx < audio.len() {
                windowed[i] = audio[sample_idx] * hann[i];
            }
        }

        r2c.process(&mut windowed, &mut spectrum).unwrap_or(());

        for (bin, complex_val) in spectrum.iter().enumerate() {
            let power = complex_val.re * complex_val.re + complex_val.im * complex_val.im;
            power_spec[[bin, frame_idx]] = power;
        }
    }

    power_spec
}

/// Convert frequency in Hz to Mel scale.
///
/// Uses the formula: m = 2595 * log10(1 + f / 700)
///
/// # Arguments
///
/// * `hz` - Frequency in Hertz
///
/// # Returns
///
/// Frequency in Mel scale
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::hz_to_mel;
///
/// let mel = hz_to_mel(1000.0);
/// assert!(mel > 0.0);
/// ```
pub fn hz_to_mel(hz: f32) -> f32 {
    2595.0 * (1.0 + hz / 700.0).log10()
}

/// Convert frequency in Mel scale to Hz.
///
/// Uses the formula: f = 700 * (10^(m / 2595) - 1)
///
/// # Arguments
///
/// * `mel` - Frequency in Mel scale
///
/// # Returns
///
/// Frequency in Hertz
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{hz_to_mel, mel_to_hz};
///
/// let hz = 1000.0;
/// let mel = hz_to_mel(hz);
/// let hz_back = mel_to_hz(mel);
/// assert!((hz - hz_back).abs() < 1e-3);
/// ```
pub fn mel_to_hz(mel: f32) -> f32 {
    700.0 * (10.0f32.powf(mel / 2595.0) - 1.0)
}

/// Build Mel filterbank matrix with Slaney area normalization.
///
/// Creates triangular filters spaced uniformly on Mel scale between fmin and fmax.
/// Each filter is normalized using Slaney area normalization: enorm = 2.0 / (f_right - f_left).
///
/// # Arguments
///
/// * `sample_rate` - Audio sample rate in Hz
/// * `n_fft` - FFT size (number of frequency bins = n_fft / 2 + 1)
/// * `n_mels` - Number of Mel bands
/// * `fmin` - Lower frequency cutoff in Hz
/// * `fmax` - Upper frequency cutoff in Hz
///
/// # Returns
///
/// Mel filterbank matrix of shape (n_mels, n_fft/2 + 1)
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::build_mel_filterbank;
///
/// let filterbank = build_mel_filterbank(22_050, 1024, 128, 50.0, 8_000.0);
/// assert_eq!(filterbank.shape(), &[128, 513]);
/// ```
pub fn build_mel_filterbank(
    sample_rate: u32,
    n_fft: usize,
    n_mels: usize,
    fmin: f32,
    fmax: f32,
) -> Array2<f32> {
    let n_bins = n_fft / 2 + 1;

    let mel_min = hz_to_mel(fmin);
    let mel_max = hz_to_mel(fmax);

    let mel_points: Vec<f32> = (0..=n_mels + 1)
        .map(|i| mel_to_hz(mel_min + (mel_max - mel_min) * i as f32 / (n_mels + 1) as f32))
        .collect();

    let bin_freqs: Vec<f32> = (0..n_bins)
        .map(|i| i as f32 * sample_rate as f32 / n_fft as f32)
        .collect();

    let mut filters = Array2::<f32>::zeros((n_mels, n_bins));

    for m in 0..n_mels {
        let f_left = mel_points[m];
        let f_center = mel_points[m + 1];
        let f_right = mel_points[m + 2];

        let enorm = 2.0 / (f_right - f_left).max(1e-8);

        for (k, &freq) in bin_freqs.iter().enumerate() {
            let weight = if freq >= f_left && freq <= f_center {
                (freq - f_left) / (f_center - f_left + 1e-8)
            } else if freq > f_center && freq <= f_right {
                (f_right - freq) / (f_right - f_center + 1e-8)
            } else {
                0.0
            };
            filters[[m, k]] = weight * enorm;
        }
    }

    filters
}

/// Compute log-Mel spectrogram with dynamic range compression.
///
/// Projects power spectrogram through pre-built Mel filterbank, converts to Log-dB
/// relative to window peak power, clamps to dynamic range, and normalizes to [0, 1].
///
/// # Arguments
///
/// * `audio` - Input mono waveform (typically 17,640 samples)
/// * `cfg` - Spectrogram configuration
/// * `mel_basis` - Pre-built Mel filterbank matrix (n_mels x n_bins)
///
/// # Returns
///
/// Log-Mel spectrogram (128 x 128), normalized to [0, 1] where 0.0 = -80 dB noise floor, 1.0 = 0 dB peak
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{SpectrogramConfig, build_mel_filterbank, compute_log_mel_spectrogram};
///
/// let cfg = SpectrogramConfig::default();
/// let mel_basis = build_mel_filterbank(cfg.sample_rate, cfg.n_fft, cfg.n_mels, cfg.fmin, cfg.fmax);
/// let signal = vec![0.0; 17_640];
/// let log_mel = compute_log_mel_spectrogram(&signal, &cfg, &mel_basis);
/// assert_eq!(log_mel.shape(), &[128, 128]);
/// ```
pub fn compute_log_mel_spectrogram(
    audio: &[f32],
    cfg: &SpectrogramConfig,
    mel_basis: &Array2<f32>,
) -> Array2<f32> {
    let power_spec = compute_power_spectrogram(audio, cfg);
    let mel_spec = mel_basis.dot(&power_spec);

    let p_max = mel_spec.iter().cloned().fold(0.0f32, f32::max).max(1e-10);

    let mut log_mel = mel_spec.mapv(|x| 10.0 * (x.max(1e-10) / p_max).log10());

    let top_db = cfg.top_db;
    log_mel.mapv_inplace(|x| ((x + top_db) / top_db).clamp(0.0, 1.0));

    log_mel
}

/// Extract 4 normalized acoustic physics features from power spectrogram.
///
/// Returns [0.0, 0.0, 0.0, 0.0] if total power <= 1e-10 (silent input).
/// Otherwise computes:
/// - Index 0: Peak Resonance Frequency (f_peak) in [80, 1200] Hz, frames 0..64
/// - Index 1: Spectral Centroid (C_s) normalized by 4000 Hz, frames 0..64
/// - Index 2: Spectral Roll-off 85% (R_85) normalized by 6000 Hz, frames 0..64
/// - Index 3: Temporal Decay Slope (beta_decay) via OLS on frames 26..=86
///
/// # Arguments
///
/// * `power_spec` - Power spectrogram of shape (n_bins, n_frames)
/// * `cfg` - Spectrogram configuration
///
/// # Returns
///
/// Array of 4 features, all normalized to [0.0, 1.0]
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{SpectrogramConfig, compute_power_spectrogram, extract_physics_features_from_power_spec};
///
/// let cfg = SpectrogramConfig::default();
/// let signal = vec![0.0; 17_640];
/// let power_spec = compute_power_spectrogram(&signal, &cfg);
/// let features = extract_physics_features_from_power_spec(&power_spec, &cfg);
/// assert_eq!(features.len(), 4);
/// ```
pub fn extract_physics_features_from_power_spec(
    power_spec: &Array2<f32>,
    cfg: &SpectrogramConfig,
) -> [f32; 4] {
    let total_power: f32 = power_spec.iter().sum();
    if total_power <= 1e-10 {
        return [0.0, 0.0, 0.0, 0.0];
    }

    let n_bins = power_spec.nrows();
    let n_frames = power_spec.ncols();

    let bin_freqs: Vec<f32> = (0..n_bins)
        .map(|i| i as f32 * cfg.sample_rate as f32 / cfg.n_fft as f32)
        .collect();

    // Compute per-frame broadband power to locate the true impact peak frame
    // (skips the ~100ms pre-onset lead-in noise on real recordings while remaining at
    // frame 0 for synthetic decaying signals that start at t = 0).
    let mut frame_powers = vec![0.0f32; n_frames];
    for t in 0..n_frames {
        let mut fp = 0.0f32;
        for k in 0..n_bins {
            fp += power_spec[[k, t]];
        }
        frame_powers[t] = fp;
    }

    let search_end = 40.min(n_frames).max(1);
    let peak_frame = (0..search_end)
        .max_by(|&a, &b| {
            frame_powers[a]
                .partial_cmp(&frame_powers[b])
                .unwrap_or(std::cmp::Ordering::Equal)
        })
        .unwrap_or(0);

    // Focus spectral integration on the active impact resonance window (peak_frame..peak_frame+28, ~160ms)
    // weighted by frame energy so background noise frames do not dilute resonance peaks.
    let impact_start = peak_frame;
    let impact_end = (peak_frame + 28).min(n_frames).max(impact_start + 1);
    let impact_energy_sum: f32 = frame_powers[impact_start..impact_end].iter().sum();

    let mut mean_power = vec![0.0f32; n_bins];
    if impact_energy_sum > 1e-10 {
        for k in 0..n_bins {
            let mut weighted_p = 0.0f32;
            for t in impact_start..impact_end {
                weighted_p += power_spec[[k, t]] * frame_powers[t];
            }
            mean_power[k] = weighted_p / impact_energy_sum;
        }
    } else {
        let n_impact = (impact_end - impact_start).max(1) as f32;
        for k in 0..n_bins {
            for t in impact_start..impact_end {
                mean_power[k] += power_spec[[k, t]];
            }
            mean_power[k] /= n_impact;
        }
    }

    let max_band_power_in_range = bin_freqs
        .iter()
        .enumerate()
        .filter(|(_, &f)| (80.0..=1200.0).contains(&f))
        .map(|(i, _)| mean_power[i])
        .fold(0.0f32, f32::max);

    let f_peak_norm = if max_band_power_in_range <= 1e-10 {
        0.0
    } else {
        let f_peak = bin_freqs
            .iter()
            .enumerate()
            .filter(|(_, &f)| (80.0..=1200.0).contains(&f))
            .max_by(|(i, _), (j, _)| {
                mean_power[*i]
                    .partial_cmp(&mean_power[*j])
                    .unwrap_or(std::cmp::Ordering::Equal)
            })
            .map(|(_, &f)| f)
            .unwrap_or(80.0);

        ((f_peak - 80.0) / (1200.0 - 80.0)).clamp(0.0, 1.0)
    };

    let mean_magnitude: Vec<f32> = mean_power.iter().map(|&p| p.sqrt()).collect();

    let total_mag: f32 = mean_magnitude.iter().sum();
    let c_s = if total_mag > 1e-8 {
        let weighted_sum: f32 = bin_freqs
            .iter()
            .zip(mean_magnitude.iter())
            .map(|(f, m)| f * m)
            .sum();
        weighted_sum / (total_mag + 1e-8)
    } else {
        0.0
    };
    let c_s_norm = (c_s / 4000.0).clamp(0.0, 1.0);

    let total_power_impact: f32 = mean_power.iter().sum();
    let r_85_norm = if total_power_impact <= 1e-10 {
        0.0
    } else {
        let threshold = 0.85 * total_power_impact;
        let mut cumsum = 0.0f32;
        let r_85 = bin_freqs
            .iter()
            .zip(mean_power.iter())
            .find_map(|(&f, &m)| {
                cumsum += m;
                if cumsum >= threshold {
                    Some(f)
                } else {
                    None
                }
            })
            .unwrap_or(cfg.fmax);
        (r_85 / 6000.0).clamp(0.0, 1.0)
    };

    // Measure temporal decay slope right from the impact peak over ~185ms (32 frames),
    // capturing the true structural damping before the signal hits the ambient noise floor.
    let decay_start = peak_frame;
    let decay_end = (peak_frame + 32).min(n_frames);
    let n_decay = decay_end.saturating_sub(decay_start);

    let beta_decay_norm = if n_decay > 10 {
        let mut e_db = Vec::with_capacity(n_decay);
        for &frame_power in &frame_powers[decay_start..decay_end] {
            e_db.push(10.0 * (frame_power + 1e-10).log10());
        }

        let n = e_db.len() as f32;
        let mean_e: f32 = e_db.iter().sum::<f32>() / n;
        let mean_t = (n - 1.0) / 2.0;

        let cov: f32 = e_db
            .iter()
            .enumerate()
            .map(|(i, &e)| (i as f32 - mean_t) * (e - mean_e))
            .sum();

        let var_t: f32 = (0..e_db.len())
            .map(|i| {
                let diff = i as f32 - mean_t;
                diff * diff
            })
            .sum();

        let beta_decay = cov / (var_t + 1e-8);
        ((-beta_decay) / 2.0).clamp(0.0, 1.0)
    } else {
        0.0
    };

    [f_peak_norm, c_s_norm, r_85_norm, beta_decay_norm]
}

/// Extract 4 normalized acoustic physics features from audio waveform.
///
/// Convenience wrapper that computes power spectrogram then extracts features.
/// Returns [0.0, 0.0, 0.0, 0.0] if total power <= 1e-10 (silent input).
///
/// # Arguments
///
/// * `audio` - Input mono waveform (typically 17,640 samples)
/// * `cfg` - Spectrogram configuration
///
/// # Returns
///
/// Array of 4 features: [f_peak, C_s, R_85, beta_decay], all in [0.0, 1.0]
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{SpectrogramConfig, extract_physics_features};
///
/// let cfg = SpectrogramConfig::default();
/// let signal = vec![0.0; 17_640];
/// let features = extract_physics_features(&signal, &cfg);
/// assert_eq!(features.len(), 4);
/// ```
pub fn extract_physics_features(audio: &[f32], cfg: &SpectrogramConfig) -> [f32; 4] {
    let power_spec = compute_power_spectrogram(audio, cfg);
    extract_physics_features_from_power_spec(&power_spec, cfg)
}

/// Extract full TapFeatures using single-pass STFT with pre-built mel_basis.
///
/// Computes power spectrogram once, then uses it for both Log-Mel spectrogram
/// and 4 acoustic physics features, maximizing efficiency.
///
/// # Arguments
///
/// * `audio` - Normalized tap impulse (17,640 samples)
/// * `cfg` - Spectrogram configuration
/// * `mel_basis` - Pre-built Mel filterbank matrix (n_mels x n_bins)
///
/// # Returns
///
/// TapFeatures with 128x128 log-Mel and [f_peak, C_s, R_85, beta_decay]
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{SpectrogramConfig, build_mel_filterbank, extract_tap_features};
///
/// let cfg = SpectrogramConfig::default();
/// let mel_basis = build_mel_filterbank(cfg.sample_rate, cfg.n_fft, cfg.n_mels, cfg.fmin, cfg.fmax);
/// let signal = vec![0.0; 17_640];
/// let features = extract_tap_features(&signal, &cfg, &mel_basis);
/// assert_eq!(features.mel_spec.shape(), &[128, 128]);
/// assert_eq!(features.physics_features.len(), 4);
/// ```
pub fn extract_tap_features(
    audio: &[f32],
    cfg: &SpectrogramConfig,
    mel_basis: &Array2<f32>,
) -> TapFeatures {
    let power_spec = compute_power_spectrogram(audio, cfg);

    let mel_spec = mel_basis.dot(&power_spec);
    let p_max = mel_spec.iter().cloned().fold(0.0f32, f32::max).max(1e-10);
    let mut log_mel = mel_spec.mapv(|x| 10.0 * (x.max(1e-10) / p_max).log10());
    let top_db = cfg.top_db;
    log_mel.mapv_inplace(|x| ((x + top_db) / top_db).clamp(0.0, 1.0));

    let physics_features = extract_physics_features_from_power_spec(&power_spec, cfg);

    TapFeatures {
        mel_spec: log_mel,
        physics_features,
    }
}

/// Compute temporal derivative (Delta) using symmetric weighted regression.
///
/// Applies a centered finite-difference weighted regression along the time axis (axis 1)
/// with half-width `width` (N). The formula for each time frame t is:
///
/// Delta[f, t] = sum(n=1..N: n * (S[f, clamp(t+n)] - S[f, clamp(t-n)])) / (2 * sum(n=1..N: n^2))
///
/// For N=2 (default), denominator = 2*(1^2 + 2^2) = 10.0, matching librosa/HTK conventions.
/// Edge frames use replicated boundary clamping to ensure stable finite outputs.
///
/// # Arguments
///
/// * `spec` - Input spectrogram of shape (F, T)
/// * `width` - Half-width N for the regression window (default 2)
///
/// # Returns
///
/// Delta spectrogram of shape (F, T) with all-zero output for T <= 1 or width == 0
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::compute_delta;
/// use ndarray::Array2;
///
/// let spec = Array2::from_shape_vec((3, 5), vec![
///     1.0, 2.0, 3.0, 4.0, 5.0,
///     0.5, 1.5, 2.5, 3.5, 4.5,
///     0.0, 1.0, 2.0, 3.0, 4.0,
/// ]).unwrap();
///
/// let delta = compute_delta(&spec, 2);
/// assert_eq!(delta.shape(), &[3, 5]);
/// assert!(delta.iter().all(|&v| v.is_finite()));
/// ```
pub fn compute_delta(spec: &Array2<f32>, width: usize) -> Array2<f32> {
    let (n_freq, n_time) = spec.dim();

    if n_time <= 1 || width == 0 {
        return Array2::zeros((n_freq, n_time));
    }

    let n = width;
    let denom = 2.0 * (1..=n).map(|i| (i * i) as f32).sum::<f32>();

    let mut delta = Array2::zeros((n_freq, n_time));

    for f in 0..n_freq {
        for t in 0..n_time {
            let mut numerator = 0.0;
            for k in 1..=n {
                let t_plus = (t + k).min(n_time - 1);
                let t_minus = t.saturating_sub(k);
                numerator += (k as f32) * (spec[[f, t_plus]] - spec[[f, t_minus]]);
            }
            delta[[f, t]] = numerator / denom;
        }
    }

    delta
}

/// Build 3-channel dynamic acoustic spectrogram: [Log-Mel, Delta, Delta-Delta].
///
/// Constructs a 3-channel representation suitable for MobileNetV4 RGB-pretrained stem:
/// - Channel 0: Static Log-Mel spectrogram (input)
/// - Channel 1: First temporal derivative (Delta)
/// - Channel 2: Second temporal derivative (Delta-Delta)
///
/// All channels have identical shape (F, T) and finite values. For silent/constant
/// spectrograms, Delta and Delta-Delta channels are identically zero.
///
/// # Arguments
///
/// * `log_mel` - Input Log-Mel spectrogram of shape (F, T) in [0.0, 1.0]
///
/// # Returns
///
/// Array of 3 spectrograms [ch0, ch1, ch2], each of shape (F, T)
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::build_3ch_spectrogram;
/// use ndarray::Array2;
///
/// let log_mel = Array2::from_shape_fn((128, 128), |(f, t)| {
///     (f as f32 * 0.01 + t as f32 * 0.001).clamp(0.0, 1.0)
/// });
///
/// let channels = build_3ch_spectrogram(&log_mel);
/// assert_eq!(channels.len(), 3);
/// assert_eq!(channels[0].shape(), &[128, 128]);
/// assert!(channels[1].iter().all(|&v| v.is_finite()));
/// assert!(channels[2].iter().all(|&v| v.is_finite()));
/// ```
pub fn build_3ch_spectrogram(log_mel: &Array2<f32>) -> [Array2<f32>; 3] {
    let ch0 = log_mel.clone();
    let ch1 = compute_delta(log_mel, 2);
    let ch2 = compute_delta(&ch1, 2);
    [ch0, ch1, ch2]
}

/// Normalize 3-channel spectrogram using per-channel Z-score statistics.
///
/// Applies channel-wise normalization: `(val - mean[c]) / std[c].max(STD_FLOOR)`
/// and returns a contiguous channel-first `[C, F, T]` layout suitable for Burn tensors.
///
/// # Arguments
///
/// * `channels` - Array of 3 spectrograms [ch0, ch1, ch2], each of shape (F, T)
/// * `stats` - Per-channel Z-score statistics (mean and std for 3 channels)
///
/// # Returns
///
/// Flattened `Vec<f32>` in channel-first order with length 3 * F * T
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::{normalize_3ch_spectrogram, ChannelNormStats};
/// use ndarray::Array2;
///
/// let ch0 = Array2::from_elem((128, 128), 0.5);
/// let ch1 = Array2::from_elem((128, 128), 0.0);
/// let ch2 = Array2::from_elem((128, 128), -0.5);
/// let channels = [ch0, ch1, ch2];
///
/// let stats = ChannelNormStats {
///     mean: [0.5, 0.0, -0.5],
///     std: [0.2, 0.15, 0.3],
/// };
///
/// let normalized = normalize_3ch_spectrogram(&channels, &stats);
/// assert_eq!(normalized.len(), 3 * 128 * 128);
/// assert!(normalized.iter().all(|&v| v.is_finite()));
/// ```
pub fn normalize_3ch_spectrogram(
    channels: &[Array2<f32>; 3],
    stats: &ChannelNormStats,
) -> Vec<f32> {
    let (n_freq, n_time) = channels[0].dim();
    let total_len = 3 * n_freq * n_time;
    let mut normalized = Vec::with_capacity(total_len);

    for (c, channel) in channels.iter().enumerate() {
        let mean = stats.mean[c];
        let std = stats.std[c].max(ChannelNormStats::STD_FLOOR);

        for &val in channel.iter() {
            let normed = (val - mean) / std;
            normalized.push(normed);
        }
    }

    normalized
}

/// Per-channel Z-score normalization statistics for 3-channel acoustic spectrograms.
///
/// Computed strictly on the Train split and applied identically to Val, Test, and
/// Phase 4 mobile inference to ensure distribution parity. Standard deviations are
/// floored at STD_FLOOR (1e-6) to prevent division by zero on degenerate inputs.
///
/// # Examples
///
/// ```
/// use durian_sonic::dsp::ChannelNormStats;
///
/// let stats = ChannelNormStats::identity();
/// assert_eq!(stats.mean, [0.0, 0.0, 0.0]);
/// assert_eq!(stats.std, [1.0, 1.0, 1.0]);
/// assert!(stats.validate().is_ok());
///
/// let stats_invalid = ChannelNormStats {
///     mean: [0.0, 0.0, f32::NAN],
///     std: [1.0, 1.0, 1.0],
/// };
/// assert!(stats_invalid.validate().is_err());
/// ```
#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct ChannelNormStats {
    pub mean: [f32; 3],
    pub std: [f32; 3],
}

impl ChannelNormStats {
    /// Standard deviation floor to prevent division by zero
    pub const STD_FLOOR: f32 = 1e-6;

    /// Identity normalization (no-op transform)
    ///
    /// Returns stats that leave input unchanged: mean=0, std=1 for all channels.
    ///
    /// # Examples
    ///
    /// ```
    /// use durian_sonic::dsp::ChannelNormStats;
    ///
    /// let identity = ChannelNormStats::identity();
    /// assert_eq!(identity.mean, [0.0, 0.0, 0.0]);
    /// assert_eq!(identity.std, [1.0, 1.0, 1.0]);
    /// ```
    pub fn identity() -> Self {
        Self {
            mean: [0.0, 0.0, 0.0],
            std: [1.0, 1.0, 1.0],
        }
    }

    /// Validate that all statistics are finite and std values are >= STD_FLOOR.
    ///
    /// Returns an error if any mean or std value is NaN or Infinity, or if any
    /// std value is below STD_FLOOR (1e-6).
    ///
    /// # Examples
    ///
    /// ```
    /// use durian_sonic::dsp::ChannelNormStats;
    ///
    /// let valid_stats = ChannelNormStats {
    ///     mean: [0.5, -0.1, 0.2],
    ///     std: [0.3, 0.25, 0.4],
    /// };
    /// assert!(valid_stats.validate().is_ok());
    ///
    /// let invalid_std = ChannelNormStats {
    ///     mean: [0.0, 0.0, 0.0],
    ///     std: [1.0, 1e-7, 1.0],
    /// };
    /// assert!(invalid_std.validate().is_err());
    /// ```
    pub fn validate(&self) -> Result<()> {
        for (i, &m) in self.mean.iter().enumerate() {
            if !m.is_finite() {
                return Err(anyhow!("ChannelNormStats mean[{}] is not finite: {}", i, m));
            }
        }

        for (i, &s) in self.std.iter().enumerate() {
            if !s.is_finite() {
                return Err(anyhow!("ChannelNormStats std[{}] is not finite: {}", i, s));
            }
            if s < Self::STD_FLOOR {
                return Err(anyhow!(
                    "ChannelNormStats std[{}] is below STD_FLOOR ({}): {}",
                    i,
                    Self::STD_FLOOR,
                    s
                ));
            }
        }

        Ok(())
    }
}


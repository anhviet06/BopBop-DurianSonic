//! Deterministic synthetic signals used as the C-baseline (no randomness crate, no data files).
//! Test support only; the app never calls this.
use std::f64::consts::PI;

pub struct Sig {
    pub name: &'static str,
    pub sample_rate: u32,
    pub pcm: Vec<f32>,
}

pub fn lcg(state: &mut u32) -> f64 {
    *state = state.wrapping_mul(1_664_525).wrapping_add(1_013_904_223);
    ((*state >> 8) as f64 / (1u32 << 24) as f64) * 2.0 - 1.0
}

/// Sum of damped sinusoids (fundamental + 2.3x partial) at `onsets` (seconds) plus white noise.
pub fn build(sr: u32, dur_s: f64, onsets: &[(f64, f64)], freq: f64, tau: f64, noise: f64, seed: u32) -> Vec<f32> {
    let n = (dur_s * sr as f64).round() as usize;
    let mut st = seed;
    let mut out = vec![0.0f32; n];
    for (i, o) in out.iter_mut().enumerate() {
        let t = i as f64 / sr as f64;
        let mut v = noise * lcg(&mut st);
        for &(t0, amp) in onsets {
            if t >= t0 {
                let d = t - t0;
                let env = amp * (-d / tau).exp();
                v += env * ((2.0 * PI * freq * d).sin() + 0.4 * (2.0 * PI * freq * 2.3 * d).sin());
            }
        }
        *o = v as f32;
    }
    out
}

/// White noise of the given peak amplitude.
pub fn white_noise(n: usize, amp: f64, seed: u32) -> Vec<f32> {
    let mut st = seed;
    (0..n).map(|_| (amp * lcg(&mut st)) as f32).collect()
}

pub fn all() -> Vec<Sig> {
    let taps14: Vec<(f64, f64)> = (0..14).map(|k| (0.3 + 0.5 * k as f64, 0.3 + 0.05 * k as f64)).collect();
    let mut noise_only = vec![0.0f32; 3 * 22_050];
    let mut st = 99u32;
    for x in noise_only.iter_mut() {
        *x = (0.01 * lcg(&mut st)) as f32;
    }
    vec![
        Sig { name: "taps5_22k", sample_rate: 22_050, pcm: build(22_050, 6.0, &[(0.5, 0.8), (1.7, 0.9), (2.9, 0.7), (4.1, 1.0), (5.2, 0.85)], 800.0, 0.08, 0.002, 1) },
        Sig { name: "taps3_44k", sample_rate: 44_100, pcm: build(44_100, 4.0, &[(0.4, 0.9), (1.6, 0.8), (2.8, 1.0)], 1200.0, 0.05, 0.003, 2) },
        Sig { name: "taps14_48k", sample_rate: 48_000, pcm: build(48_000, 8.0, &taps14, 650.0, 0.06, 0.002, 3) },
        Sig { name: "silence_22k", sample_rate: 22_050, pcm: vec![0.0; 3 * 22_050] },
        Sig { name: "short_22k", sample_rate: 22_050, pcm: build(22_050, 0.3, &[(0.05, 0.9)], 900.0, 0.05, 0.001, 4) },
        Sig { name: "noise_only_22k", sample_rate: 22_050, pcm: noise_only },
    ]
}

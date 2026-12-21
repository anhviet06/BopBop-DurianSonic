//! App-facing behaviour: bad audio returns errors, never panics.
use durian_sonic_core::{testsig, CoreError, DetectionMode, TapExtractor, MAX_TAPS_PER_RECORDING};

fn sig(name: &str) -> testsig::Sig {
    testsig::all().into_iter().find(|s| s.name == name).unwrap()
}

#[test]
fn empty_audio() {
    assert_eq!(TapExtractor::new().extract(&[], 22_050, DetectionMode::Strict).unwrap_err(), CoreError::EmptyAudio);
}

#[test]
fn bad_sample_rate() {
    let e = TapExtractor::new().extract(&[0.1; 100], 0, DetectionMode::Strict).unwrap_err();
    assert_eq!(e, CoreError::InvalidSampleRate(0));
}

#[test]
fn nan_and_inf() {
    let mut v = vec![0.0f32; 30_000];
    v[10] = f32::NAN;
    assert_eq!(TapExtractor::new().extract(&v, 22_050, DetectionMode::Strict).unwrap_err(), CoreError::InvalidSamples);
    v[10] = f32::INFINITY;
    assert_eq!(TapExtractor::new().extract(&v, 22_050, DetectionMode::Strict).unwrap_err(), CoreError::InvalidSamples);
}

#[test]
fn too_short() {
    let s = sig("short_22k");
    let e = TapExtractor::new().extract(&s.pcm, s.sample_rate, DetectionMode::Strict).unwrap_err();
    assert!(matches!(e, CoreError::TooShort { .. }), "{e:?}");
    // a handful of samples must not panic either
    for n in [1usize, 2, 3, 255, 256, 257] {
        let r = TapExtractor::new().extract(&vec![0.5; n], 22_050, DetectionMode::Strict);
        assert!(matches!(r, Err(CoreError::TooShort { .. })), "n={n}: {r:?}");
    }
}

#[test]
fn silence_is_no_tap_but_compat_falls_back() {
    let s = sig("silence_22k");
    let ex = TapExtractor::new();
    assert_eq!(ex.extract(&s.pcm, s.sample_rate, DetectionMode::Strict).unwrap_err(), CoreError::NoTapsDetected);
    let c = ex.extract(&s.pcm, s.sample_rate, DetectionMode::OriginalCompat).unwrap();
    assert!(c.used_fallback);
    assert_eq!(c.taps.len(), 1);
}

#[test]
fn valid_taps_and_cap_of_12() {
    let ex = TapExtractor::new();
    let a = sig("taps5_22k");
    let r = ex.extract(&a.pcm, a.sample_rate, DetectionMode::Strict).unwrap();
    assert_eq!(r.taps.len(), 5);
    let b = sig("taps14_48k");
    let r = ex.extract(&b.pcm, b.sample_rate, DetectionMode::Strict).unwrap();
    assert!(r.onsets_found > MAX_TAPS_PER_RECORDING, "onsets {}", r.onsets_found);
    assert_eq!(r.taps.len(), MAX_TAPS_PER_RECORDING);
    assert!(r.taps.windows(2).all(|w| w[0].center_sample < w[1].center_sample), "chronological order");
}

#[test]
fn steady_white_noise_is_not_a_tap_at_any_level() {
    let ex = TapExtractor::new();
    for amp in [0.0005f64, 0.001, 0.01, 0.05, 0.2, 0.5, 0.95] {
        for seed in [1u32, 7, 99] {
            let pcm = testsig::white_noise(5 * 22_050, amp, seed);
            let r = ex.extract(&pcm, 22_050, DetectionMode::Strict);
            assert_eq!(r.err(), Some(CoreError::NoTapsDetected), "amp {amp} seed {seed}");
        }
    }
    // the original (compat) detector still counts noise as taps: that is the behaviour the gate removes
    let noise = sig("noise_only_22k");
    assert!(ex.extract(&noise.pcm, noise.sample_rate, DetectionMode::OriginalCompat).unwrap().taps.len() > 0);
    assert_eq!(ex.extract(&noise.pcm, noise.sample_rate, DetectionMode::Strict).err(), Some(CoreError::NoTapsDetected));
}

fn with_noise(noise_amp: f64, onsets: &[(f64, f64)], freq: f64, tau: f64) -> Vec<f32> {
    testsig::build(22_050, 6.0, onsets, freq, tau, noise_amp, 5)
}

#[test]
fn taps_survive_loud_noise_and_bright_taps_are_kept() {
    let ex = TapExtractor::new();
    let onsets = [(0.5, 0.9), (1.7, 0.9), (2.9, 0.9), (4.1, 0.9), (5.0, 0.9)];
    // market-like background noise (0.08 peak) under clear taps
    let r = ex.extract(&with_noise(0.08, &onsets, 800.0, 0.08), 22_050, DetectionMode::Strict).unwrap();
    assert_eq!(r.taps.len(), 5, "taps under noise");
    // very bright/sharp taps (4 kHz, 6 ms decay) must NOT be dropped for being "đanh"
    let r = ex.extract(&with_noise(0.002, &onsets, 4000.0, 0.006), 22_050, DetectionMode::Strict).unwrap();
    assert_eq!(r.taps.len(), 5, "bright taps");
    // low dull thuds
    let r = ex.extract(&with_noise(0.002, &onsets, 250.0, 0.15), 22_050, DetectionMode::Strict).unwrap();
    assert_eq!(r.taps.len(), 5, "dull taps");
    // quiet but clean taps
    let quiet = [(0.5, 0.03), (1.7, 0.03), (2.9, 0.03), (4.1, 0.03), (5.0, 0.03)];
    let r = ex.extract(&with_noise(0.0005, &quiet, 800.0, 0.08), 22_050, DetectionMode::Strict).unwrap();
    assert_eq!(r.taps.len(), 5, "quiet taps");
}

#[test]
fn live_counter_agrees_with_final_extraction() {
    let ex = TapExtractor::new();
    let gate = durian_sonic_core::StrictGate::default();
    for (name, want) in [("taps5_22k", 5usize), ("taps3_44k", 3), ("taps14_48k", 12), ("silence_22k", 0), ("noise_only_22k", 0), ("short_22k", 0)] {
        let s = sig(name);
        let c = ex.count_taps(&s.pcm, s.sample_rate, &gate).unwrap();
        assert_eq!(c.count, want, "{name}");
        if let Ok(e) = ex.extract_gated(&s.pcm, s.sample_rate, DetectionMode::Strict, &gate) {
            assert_eq!(e.taps.len(), c.count, "{name}: counter vs extraction");
            assert_eq!(e.taps.last().unwrap().center_sample, c.last_center_22k, "{name}: last center");
        }
    }
}

#[test]
fn counter_never_panics_on_odd_input() {
    let ex = TapExtractor::new();
    let gate = durian_sonic_core::StrictGate::default();
    assert!(ex.count_taps(&[], 22_050, &gate).is_err());
    assert!(ex.count_taps(&[0.1; 10], 0, &gate).is_err());
    assert_eq!(ex.count_taps(&[0.1; 10], 48_000, &gate).unwrap().count, 0);
}

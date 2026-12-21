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
fn noise_only_report() {
    // Informational: records what strict mode does with steady low noise (see report, risk R4).
    let s = sig("noise_only_22k");
    let r = TapExtractor::new().extract(&s.pcm, s.sample_rate, DetectionMode::Strict);
    println!("noise_only strict -> {:?}", r.as_ref().map(|e| e.taps.len()).map_err(|e| e.to_string()));
}

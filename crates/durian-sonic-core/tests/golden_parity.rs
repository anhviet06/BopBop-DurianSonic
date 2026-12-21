//! Core vs golden files produced by the ORIGINAL code (tests/gen_core_golden.rs in the root crate).
use durian_sonic_core::{testsig, DetectionMode, TapExtractor};
use serde::Deserialize;

const TOL: f32 = 1e-5;

#[derive(Deserialize)]
struct Golden {
    name: String,
    n_resampled: usize,
    onsets_found: usize,
    n_taps: usize,
    physics: Vec<[f32; 4]>,
}

#[test]
fn core_matches_original_golden_within_1e5() {
    let ex = TapExtractor::new();
    let mut worst_mel = 0.0f32;
    let mut worst_phys = 0.0f32;
    for sig in testsig::all() {
        let dir = concat!(env!("CARGO_MANIFEST_DIR"), "/tests/golden");
        let g: Golden = serde_json::from_str(&std::fs::read_to_string(format!("{dir}/{}.json", sig.name)).unwrap()).unwrap();
        let bin = std::fs::read(format!("{dir}/{}.mel.bin", sig.name)).unwrap();
        assert_eq!(g.name, sig.name);
        let samples = ex.prepare(&sig.pcm, sig.sample_rate).unwrap();
        assert_eq!(samples.len(), g.n_resampled, "{}: resampled length", sig.name);
        let out = ex.extract_from_target_rate(&samples, DetectionMode::OriginalCompat).unwrap();
        assert_eq!(out.onsets_found, g.onsets_found, "{}: onsets", sig.name);
        assert_eq!(out.taps.len(), g.n_taps, "{}: tap count", sig.name);
        assert_eq!(bin.len(), g.n_taps * 16384 * 4);
        for (k, tap) in out.taps.iter().enumerate() {
            for (i, v) in tap.log_mel.iter().enumerate() {
                let o = (k * 16384 + i) * 4;
                let gv = f32::from_le_bytes([bin[o], bin[o + 1], bin[o + 2], bin[o + 3]]);
                worst_mel = worst_mel.max((v - gv).abs());
            }
            for j in 0..4 {
                worst_phys = worst_phys.max((tap.physics[j] - g.physics[k][j]).abs());
            }
        }
        println!("{}: taps={} fallback={}", sig.name, out.taps.len(), out.used_fallback);
    }
    println!("max |mel diff| = {worst_mel:e}, max |physics diff| = {worst_phys:e}");
    assert!(worst_mel <= TOL, "mel diff {worst_mel}");
    assert!(worst_phys <= TOL, "physics diff {worst_phys}");
}

//! Generates androidTest assets (all named TEST_ONLY_*, git-ignored, never packaged in the main APK):
//!  - a RANDOM-INIT model (.mpk) + pipeline-style meta json  -> proves plumbing only, NOT a real model
//!  - synthetic PCM signals and the PC (core) results for them
//! Run:  cargo test --offline --test gen_android_testdata -- --ignored --nocapture
use burn::tensor::Device;
use durian_sonic::model::{DurianMobileNetV4 as OrigModel, ModelBundleMetadata, PoolingMode};
use durian_sonic_core::{testsig, Analyzer, DetectionMode};
use std::path::Path;

#[test]
#[ignore]
fn generate_android_testdata() {
    let dir = Path::new("android/app/src/androidTest/assets");
    std::fs::create_dir_all(dir).unwrap();
    let device = Device::flex();
    let orig = OrigModel::new(PoolingMode::FreqPreserve { freq_bands: 4 }, 128, 3, 0.3, &device);
    let mpk = orig.save_mpk(dir.join("TEST_ONLY_random_init.mpk")).unwrap();
    let meta = ModelBundleMetadata {
        schema_version: 2,
        architecture: "MobileNetV4-Conv-Small".into(),
        input_channels: 3, input_height: 128, input_width: 128, num_classes: 3,
        pooling_mode: "freq_preserve".into(), freq_bands: Some(4), head_proj_dim: 128, physics_features_dim: 4,
        num_parameters: orig.num_params_count(),
        artifact_size_bytes: std::fs::metadata(&mpk).unwrap().len(),
        channel_norm_mean: [0.5, 0.01, 0.0], channel_norm_std: [0.02, 0.005, 0.002],
        init_mode: "TEST_ONLY_random_init".into(), pretrained_source: None, trained_platform: "TEST_ONLY".into(),
        split_seed: 42, train_fruit_ids: vec![], val_fruit_ids: vec![], test_fruit_ids: vec![], excluded_fruit_ids: vec![],
    };
    let meta_json = serde_json::to_string_pretty(&meta).unwrap();
    std::fs::write(dir.join("TEST_ONLY_random_init.meta.json"), &meta_json).unwrap();
    let analyzer = Analyzer::load(&mpk, &meta_json).unwrap();

    for sig in testsig::all().into_iter().filter(|s| s.name.starts_with("taps")) {
        let mut pcm = Vec::with_capacity(sig.pcm.len() * 4);
        for v in &sig.pcm { pcm.extend_from_slice(&v.to_le_bytes()); }
        std::fs::write(dir.join(format!("TEST_ONLY_sig_{}.pcm", sig.name)), pcm).unwrap();

        let ex = analyzer.extractor().extract(&sig.pcm, sig.sample_rate, DetectionMode::Strict).unwrap();
        let mut mel = Vec::new();
        for t in &ex.taps { for v in &t.log_mel { mel.extend_from_slice(&v.to_le_bytes()); } }
        std::fs::write(dir.join(format!("TEST_ONLY_exp_{}.mel", sig.name)), mel).unwrap();
        let a = analyzer.classify(&ex).unwrap();
        let json = serde_json::json!({
            "name": sig.name, "sample_rate": sig.sample_rate, "n_taps": ex.taps.len(), "onsets_found": ex.onsets_found,
            "centers": ex.taps.iter().map(|t| t.center_sample).collect::<Vec<_>>(),
            "physics": ex.taps.iter().map(|t| t.physics.to_vec()).collect::<Vec<_>>(),
            "tap_probs": a.tap_probs, "recording_probs": a.recording_probs,
        });
        std::fs::write(dir.join(format!("TEST_ONLY_exp_{}.json", sig.name)), json.to_string()).unwrap();
        println!("{}: taps={} rec={:?}", sig.name, ex.taps.len(), a.recording_probs);
    }
}

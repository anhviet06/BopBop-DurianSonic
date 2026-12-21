//! REAL model (android/app/src/main/assets/model/, git-ignored) on SYNTHETIC signals: original code vs core.
//! Skipped (passes with a message) when the files are absent. NOT a measurement of accuracy: no real audio is used.
//! Run:  cargo test --offline --test real_model_pc -- --nocapture
//! Also writes expected values for the emulator comparison (androidTest assets, git-ignored).
use burn::tensor::Device;
use durian_sonic::dataset::RipenessLabel;
use durian_sonic::dsp::ChannelNormStats as OrigStats;
use durian_sonic::model::{DurianMobileNetV4 as OrigModel, ModelBundleMetadata, PoolingMode};
use durian_sonic::training::{aggregate_recording_probabilities, collate_tap_batch_3ch, TapSample};
use durian_sonic_core::{testsig, Analyzer, DetectionMode};
use std::path::Path;

#[test]
fn real_model_original_vs_core_on_synthetic_signals() {
    let mpk = Path::new("android/app/src/main/assets/model/durian_android.mpk");
    let meta_path = Path::new("android/app/src/main/assets/model/durian_android.meta.json");
    if !mpk.exists() || !meta_path.exists() {
        println!("SKIPPED: real model files not found");
        return;
    }
    let meta_json = std::fs::read_to_string(meta_path).unwrap();
    let meta: ModelBundleMetadata = serde_json::from_str(&meta_json).unwrap();
    let device = Device::flex();

    // original code path
    let orig = OrigModel::new(PoolingMode::FreqPreserve { freq_bands: 4 }, 128, 3, 0.3, &device)
        .load_mpk(mpk, &device)
        .expect("original code must load the real .mpk");
    println!("original loaded real model: params = {}", orig.num_params_count());
    let ostats = OrigStats { mean: meta.channel_norm_mean, std: meta.channel_norm_std };

    // core path
    let t0 = std::time::Instant::now();
    let analyzer = Analyzer::load(mpk, &meta_json).expect("core must load the real model + real meta (num_parameters = 0)");
    println!("core loaded real model in {:?}, params = {}", t0.elapsed(), analyzer.num_params());

    let out_dir = Path::new("android/app/src/androidTest/assets");
    std::fs::create_dir_all(out_dir).unwrap();
    let mut worst = 0.0f32;
    for sig in testsig::all().into_iter().filter(|s| s.name.starts_with("taps")) {
        let ex = analyzer.extractor().extract(&sig.pcm, sig.sample_rate, DetectionMode::Strict).unwrap();
        let got = analyzer.classify(&ex).unwrap();
        let samples: Vec<TapSample> = ex.taps.iter().enumerate().map(|(i, t)| TapSample {
            fruit_id: 1, sample_num: 1, tap_index: i, mel_data: t.log_mel.clone(), physics_feats: t.physics, label: RipenessLabel::Ripe,
        }).collect();
        let batch = collate_tap_batch_3ch(&samples, &ostats, &device);
        let p = orig.forward_proba(batch.mel_specs, batch.phys_feats).into_data().to_vec::<f32>().unwrap();
        let want: Vec<[f32; 3]> = p.chunks_exact(3).map(|c| [c[0], c[1], c[2]]).collect();
        let want_rec = aggregate_recording_probabilities(&want);
        for (g, w) in got.tap_probs.iter().zip(&want) { for c in 0..3 { worst = worst.max((g[c] - w[c]).abs()); } }
        for c in 0..3 { worst = worst.max((got.recording_probs[c] - want_rec[c]).abs()); }
        println!("{}: taps={} original_rec={:?} core_rec={:?}", sig.name, ex.taps.len(), want_rec, got.recording_probs);
        let json = serde_json::json!({
            "name": sig.name, "sample_rate": sig.sample_rate, "n_taps": ex.taps.len(),
            "tap_probs": got.tap_probs, "recording_probs": got.recording_probs, "original_recording_probs": want_rec,
        });
        std::fs::write(out_dir.join(format!("TEST_ONLY_real_exp_{}.json", sig.name)), json.to_string()).unwrap();
    }
    println!("max |prob diff| original vs core (real model) = {worst:e}");
    assert!(worst <= 1e-5);
}

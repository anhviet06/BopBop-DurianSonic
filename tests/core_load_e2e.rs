//! End-to-end: Analyzer::load with a meta.json built exactly like training/pipeline.rs writes it.
//! Weights are a RANDOM-INIT original model saved to a temp dir (test only, never shipped).
use burn::tensor::Device;
use durian_sonic::dataset::RipenessLabel;
use durian_sonic::dsp::ChannelNormStats as OrigStats;
use durian_sonic::model::{DurianMobileNetV4 as OrigModel, ModelBundleMetadata, PoolingMode as OrigPool};
use durian_sonic::training::{aggregate_recording_probabilities, collate_tap_batch_3ch, TapSample};
use durian_sonic_core::{testsig, Analyzer, CoreError, DetectionMode};
use std::path::PathBuf;

const MEAN: [f32; 3] = [0.5, 0.01, 0.0];
const STD: [f32; 3] = [0.3, 0.08, 0.04];

/// Same field values as training/pipeline.rs (src/training/pipeline.rs:537-560) with a real param count.
fn pipeline_meta(num_parameters: usize) -> ModelBundleMetadata {
    ModelBundleMetadata {
        schema_version: 2,
        architecture: "MobileNetV4-Conv-Small".to_string(),
        input_channels: 3,
        input_height: 128,
        input_width: 128,
        num_classes: 3,
        pooling_mode: "freq_preserve".to_string(),
        freq_bands: Some(4),
        head_proj_dim: 128,
        physics_features_dim: 4,
        num_parameters,
        artifact_size_bytes: 11_043_852,
        channel_norm_mean: MEAN,
        channel_norm_std: STD,
        init_mode: "imagenet_pretrained".to_string(),
        pretrained_source: Some("pretrained/mobilenetv4_conv_small.burnpack".to_string()),
        trained_platform: "Android".to_string(),
        split_seed: 42,
        train_fruit_ids: vec![1, 2, 3],
        val_fruit_ids: vec![4],
        test_fruit_ids: vec![5],
        excluded_fruit_ids: vec![],
    }
}

fn setup() -> (tempfile::TempDir, PathBuf, OrigModel, usize, Device) {
    let device = Device::flex();
    let orig = OrigModel::new(OrigPool::FreqPreserve { freq_bands: 4 }, 128, 3, 0.3, &device);
    let n = orig.num_params_count();
    let dir = tempfile::tempdir().unwrap();
    let mpk = orig.save_mpk(dir.path().join("durian_android.mpk")).unwrap();
    (dir, mpk, orig, n, device)
}

#[test]
fn load_pipeline_meta_and_match_original() {
    let (_dir, mpk, orig, n, device) = setup();
    let json = serde_json::to_string_pretty(&pipeline_meta(n)).unwrap();
    let analyzer = Analyzer::load(&mpk, &json).expect("meta written by pipeline.rs must be accepted");

    let sig = testsig::all().into_iter().find(|s| s.name == "taps5_22k").unwrap();
    let got = analyzer.analyze(&sig.pcm, sig.sample_rate, DetectionMode::Strict).unwrap();
    assert_eq!(got.valid_taps, 5);

    let ex = analyzer.extractor().extract(&sig.pcm, sig.sample_rate, DetectionMode::Strict).unwrap();
    let samples: Vec<TapSample> = ex.taps.iter().enumerate().map(|(i, t)| TapSample {
        fruit_id: 1, sample_num: 1, tap_index: i, mel_data: t.log_mel.clone(), physics_feats: t.physics, label: RipenessLabel::Ripe,
    }).collect();
    let batch = collate_tap_batch_3ch(&samples, &OrigStats { mean: MEAN, std: STD }, &device);
    let p = orig.forward_proba(batch.mel_specs, batch.phys_feats).into_data().to_vec::<f32>().unwrap();
    let want: Vec<[f32; 3]> = p.chunks_exact(3).map(|c| [c[0], c[1], c[2]]).collect();
    let want_rec = aggregate_recording_probabilities(&want);
    for c in 0..3 {
        assert!((got.recording_probs[c] - want_rec[c]).abs() <= 1e-5, "class {c}: {} vs {}", got.recording_probs[c], want_rec[c]);
    }
    for (g, w) in got.tap_probs.iter().zip(&want) {
        for c in 0..3 {
            assert!((g[c] - w[c]).abs() <= 1e-5);
        }
    }
}

#[test]
fn unknown_schema_version_rejected() {
    let (_dir, mpk, _o, n, _d) = setup();
    for v in [0u32, 1, 3, 99] {
        let mut m = pipeline_meta(n);
        m.schema_version = v;
        let e = Analyzer::load(&mpk, &serde_json::to_string(&m).unwrap()).err().unwrap();
        assert!(matches!(e, CoreError::MetaInvalid(ref s) if s.contains("schema_version")), "v{v}: {e:?}");
    }
}

#[test]
fn parameter_count_mismatch_rejected() {
    let (_dir, mpk, _o, n, _d) = setup();
    let e = Analyzer::load(&mpk, &serde_json::to_string(&pipeline_meta(n + 1)).unwrap()).err().unwrap();
    assert!(matches!(e, CoreError::MetaInvalid(ref s) if s.contains("parameter count")), "{e:?}");
}

#[test]
fn missing_mpk_is_model_load_error() {
    let (dir, _mpk, _o, n, _d) = setup();
    let missing = dir.path().join("does_not_exist.mpk");
    let e = Analyzer::load(&missing, &serde_json::to_string(&pipeline_meta(n)).unwrap()).err().unwrap();
    assert!(matches!(e, CoreError::ModelLoad(_)), "{e:?}");
}

#[test]
fn corrupt_mpk_is_model_load_error() {
    let (dir, _mpk, _o, n, _d) = setup();
    let bad = dir.path().join("bad.mpk");
    std::fs::write(&bad, b"not a burnpack").unwrap();
    let e = Analyzer::load(&bad, &serde_json::to_string(&pipeline_meta(n)).unwrap()).err().unwrap();
    assert!(matches!(e, CoreError::ModelLoad(_)), "{e:?}");
}

#[test]
fn zero_num_parameters_means_not_recorded_and_is_accepted() {
    let (_dir, mpk, _o, n, _d) = setup();
    assert_eq!(n, durian_sonic_core::analyzer::EXPECTED_NUM_PARAMS);
    // the real meta.json written by the training run has num_parameters = 0
    let json = serde_json::to_string(&pipeline_meta(0)).unwrap();
    Analyzer::load(&mpk, &json).expect("num_parameters = 0 must be accepted when the model has the expected size");
}

#[test]
fn nonzero_num_parameters_must_still_match() {
    let (_dir, mpk, _o, n, _d) = setup();
    assert!(Analyzer::load(&mpk, &serde_json::to_string(&pipeline_meta(n)).unwrap()).is_ok());
    for wrong in [1usize, n - 1, n + 1, 2_000_000] {
        let e = Analyzer::load(&mpk, &serde_json::to_string(&pipeline_meta(wrong)).unwrap()).err().unwrap();
        assert!(matches!(e, CoreError::MetaInvalid(ref s) if s.contains("parameter count")), "{wrong}: {e:?}");
    }
}

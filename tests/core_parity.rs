//! Model-level parity: ORIGINAL model/collate/aggregation vs durian-sonic-core on the same inputs.
//! No trained weights exist yet, so a random-init ORIGINAL model is saved to a temp .mpk and loaded by the
//! core. This proves architecture + tensor-name + math parity only; it says nothing about accuracy.
use burn::tensor::Device;
use durian_sonic::dsp::ChannelNormStats as OrigStats;
use durian_sonic::model::{DurianMobileNetV4 as OrigModel, PoolingMode as OrigPool};
use durian_sonic::training::{aggregate_recording_probabilities, collate_tap_batch_3ch, TapSample};
use durian_sonic::dataset::RipenessLabel;
use durian_sonic_core::dsp::ChannelNormStats;
use durian_sonic_core::model::DurianMobileNetV4 as CoreModel;
use durian_sonic_core::{testsig, Analyzer, DetectionMode, TapExtractor};

#[test]
fn model_aggregation_and_params_match_original() {
    let device = Device::flex();
    let orig = OrigModel::new(OrigPool::FreqPreserve { freq_bands: 4 }, 128, 3, 0.3, &device);
    let n_params = orig.num_params_count();
    println!("original num_params = {n_params}");
    assert!((2_500_000..=3_200_000).contains(&n_params), "params {n_params} outside 2.5M-3.2M");

    let dir = tempfile::tempdir().unwrap();
    let path = orig.save_mpk(dir.path().join("rand_init.mpk")).unwrap();
    println!("mpk size = {} bytes", std::fs::metadata(&path).unwrap().len());

    let core_model = CoreModel::new(durian_sonic_core::model::PoolingMode::FreqPreserve { freq_bands: 4 }, 128, 3, 0.0, &device)
        .load_mpk(&path)
        .unwrap();
    assert_eq!(core_model.num_params_count(), n_params);

    let stats = ChannelNormStats { mean: [0.5, 0.01, 0.0], std: [0.3, 0.08, 0.04] };
    let ostats = OrigStats { mean: stats.mean, std: stats.std };
    let analyzer = Analyzer::from_parts(core_model, stats);
    let ex = TapExtractor::new();

    let mut worst_tap = 0.0f32;
    let mut worst_rec = 0.0f32;
    for sig in testsig::all().into_iter().filter(|s| s.name.starts_with("taps")) {
        let extraction = ex.extract(&sig.pcm, sig.sample_rate, DetectionMode::Strict).unwrap();
        let got = analyzer.classify(&extraction).unwrap();

        let samples: Vec<TapSample> = extraction
            .taps
            .iter()
            .enumerate()
            .map(|(i, t)| TapSample { fruit_id: 1, sample_num: 1, tap_index: i, mel_data: t.log_mel.clone(), physics_feats: t.physics, label: RipenessLabel::Ripe })
            .collect();
        let batch = collate_tap_batch_3ch(&samples, &ostats, &device);
        let p = orig.forward_proba(batch.mel_specs, batch.phys_feats).into_data().to_vec::<f32>().unwrap();
        let want: Vec<[f32; 3]> = p.chunks_exact(3).map(|c| [c[0], c[1], c[2]]).collect();
        let want_rec = aggregate_recording_probabilities(&want);

        for (g, w) in got.tap_probs.iter().zip(&want) {
            for c in 0..3 {
                worst_tap = worst_tap.max((g[c] - w[c]).abs());
            }
        }
        for c in 0..3 {
            worst_rec = worst_rec.max((got.recording_probs[c] - want_rec[c]).abs());
        }
        println!("{}: taps={} rec={:?}", sig.name, got.valid_taps, got.recording_probs);
    }
    println!("max |tap prob diff| = {worst_tap:e}, max |recording prob diff| = {worst_rec:e}");
    assert!(worst_tap <= 1e-5 && worst_rec <= 1e-5);
}

#[test]
fn placeholder_meta_is_rejected() {
    let json = r#"{"schema_version":2,"architecture":"mobilenetv4_conv_small","input_channels":3,"input_height":128,"input_width":128,
      "num_classes":3,"pooling_mode":"freq_preserve","freq_bands":4,"head_proj_dim":128,"physics_features_dim":4,"num_parameters":1,
      "channel_norm_mean":[0.0,0.0,0.0],"channel_norm_std":[1.0,1.0,1.0]}"#;
    let e = durian_sonic_core::meta::BundleMeta::from_json(json).unwrap_err();
    assert!(e.to_string().contains("placeholder"), "{e}");
    let ok = json.replace("[0.0,0.0,0.0]", "[0.4,0.0,0.0]");
    assert!(durian_sonic_core::meta::BundleMeta::from_json(&ok).is_ok());
}

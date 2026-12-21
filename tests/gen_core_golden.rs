//! Generates the C-baseline golden files from the ORIGINAL code path.
//! Run explicitly:  cargo test --offline --test gen_core_golden -- --ignored --nocapture
use durian_sonic::config::DspConfig;
use durian_sonic::dataset::RipenessLabel;
use durian_sonic::dsp::{build_mel_filterbank, detect_onset_centers, resample_mono, ImpulseConfig};
use durian_sonic::training::extract_tap_samples_from_waveform;
use durian_sonic_core::testsig;
use std::fmt::Write as _;

#[test]
#[ignore]
fn generate_golden() {
    let dir = std::path::Path::new("crates/durian-sonic-core/tests/golden");
    std::fs::create_dir_all(dir).unwrap();
    let dsp = DspConfig::default();
    let basis = build_mel_filterbank(dsp.sample_rate, dsp.n_fft, dsp.n_mels, dsp.fmin, dsp.fmax);
    let icfg = ImpulseConfig::from(&dsp);
    for sig in testsig::all() {
        let samples = resample_mono(&sig.pcm, sig.sample_rate, dsp.sample_rate).unwrap();
        let onsets = detect_onset_centers(&samples, &icfg).len();
        let taps = extract_tap_samples_from_waveform(&samples, 1, 1, RipenessLabel::Ripe, &dsp, &basis, false);
        let mut bin: Vec<u8> = Vec::new();
        let mut json = String::new();
        write!(json, "{{\n  \"name\": \"{}\",\n  \"sample_rate\": {},\n  \"n_input\": {},\n  \"n_resampled\": {},\n  \"onsets_found\": {},\n  \"n_taps\": {},\n  \"physics\": [", sig.name, sig.sample_rate, sig.pcm.len(), samples.len(), onsets, taps.len()).unwrap();
        for (i, t) in taps.iter().enumerate() {
            assert_eq!(t.mel_data.len(), 16384);
            for v in &t.mel_data {
                bin.extend_from_slice(&v.to_le_bytes());
            }
            let p = t.physics_feats;
            write!(json, "{}[{:?}, {:?}, {:?}, {:?}]", if i > 0 { ", " } else { "" }, p[0], p[1], p[2], p[3]).unwrap();
        }
        json.push_str("]\n}\n");
        std::fs::write(dir.join(format!("{}.json", sig.name)), json).unwrap();
        std::fs::write(dir.join(format!("{}.mel.bin", sig.name)), bin).unwrap();
        println!("{}: resampled={} onsets={} taps={}", sig.name, samples.len(), onsets, taps.len());
    }
}

//! Task B: run the ORIGINAL split function on the Android CSV and print counts per split.
//! Run:  cargo test --offline --test split_report -- --ignored --nocapture
use durian_sonic::dataset::{stratified_group_split_by_fruit, AudioMetadataRecord};
use std::collections::BTreeSet;

fn load(path: &str) -> Vec<AudioMetadataRecord> {
    let mut rdr = csv::ReaderBuilder::new().from_path(path).unwrap();
    rdr.deserialize::<AudioMetadataRecord>().map(|r| r.unwrap()).collect()
}

fn describe(name: &str, recs: &[AudioMetadataRecord]) {
    let fruits: BTreeSet<u32> = recs.iter().map(|r| r.fruit_id).collect();
    let c = |l: &str| recs.iter().filter(|r| r.ripeness == l).count();
    println!("  {name:5} records={:5} fruit_ids={:5}  Unripe={:4} Ripe={:4} Overripe={:4}", recs.len(), fruits.len(), c("Unripe"), c("Ripe"), c("Overripe"));
}

#[test]
#[ignore]
fn split_counts() {
    for (platform, path) in [("android", "data/metadata_android.csv"), ("iphone", "data/metadata_iphone.csv")] {
        let recs = load(path);
        let s = stratified_group_split_by_fruit(&recs, 0.70, 0.15, 42).unwrap();
        println!("{platform}: total records={} (config 70/15/15, seed 42)", recs.len());
        describe("train", &s.train);
        describe("val", &s.val);
        describe("test", &s.test);
        println!("  sum={}  test==528? {}", s.train.len() + s.val.len() + s.test.len(), s.test.len() == 528);
        // overlap check on fruit_id and on physical tag
        let ids = |v: &[AudioMetadataRecord]| v.iter().map(|r| r.fruit_id).collect::<BTreeSet<_>>();
        println!("  fruit_id overlap train&val={} train&test={} val&test={}", ids(&s.train).intersection(&ids(&s.val)).count(), ids(&s.train).intersection(&ids(&s.test)).count(), ids(&s.val).intersection(&ids(&s.test)).count());
    }
}

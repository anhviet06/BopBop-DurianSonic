//! Model bundle metadata (`.meta.json`) -> normalisation statistics.
//! Only metadata written by `training/pipeline.rs` is accepted. `save_bundle` writes placeholders
//! (mean = 0, std = 1); those are rejected because inference would be silently wrong.
use crate::dsp::ChannelNormStats;
use crate::error::CoreError;
use serde::Deserialize;

/// Only `.meta.json` schema version known to this core.
pub const SUPPORTED_SCHEMA_VERSION: u32 = 2;
/// Both spellings that exist in the original code base.
pub const ACCEPTED_ARCHITECTURES: [&str; 2] = ["MobileNetV4-Conv-Small", "mobilenetv4_conv_small"];

#[derive(Debug, Clone, Deserialize)]
pub struct BundleMeta {
    pub schema_version: u32,
    pub architecture: String,
    pub input_channels: usize,
    pub input_height: usize,
    pub input_width: usize,
    pub num_classes: usize,
    pub pooling_mode: String,
    pub freq_bands: Option<usize>,
    pub head_proj_dim: usize,
    pub physics_features_dim: usize,
    pub num_parameters: usize,
    pub channel_norm_mean: [f32; 3],
    pub channel_norm_std: [f32; 3],
}

impl BundleMeta {
    pub fn from_json(json: &str) -> Result<Self, CoreError> {
        let meta: BundleMeta = serde_json::from_str(json)
            .map_err(|e| CoreError::MetaInvalid(format!("cannot parse meta.json: {e}")))?;
        meta.validate()?;
        Ok(meta)
    }

    pub fn validate(&self) -> Result<(), CoreError> {
        let bad = |m: &str| Err(CoreError::MetaInvalid(m.to_string()));
        if self.schema_version != SUPPORTED_SCHEMA_VERSION {
            return Err(CoreError::MetaInvalid(format!(
                "unsupported schema_version {} (supported: {SUPPORTED_SCHEMA_VERSION})",
                self.schema_version
            )));
        }
        // training/pipeline.rs writes "MobileNetV4-Conv-Small"; save_bundle writes "mobilenetv4_conv_small".
        if !ACCEPTED_ARCHITECTURES.contains(&self.architecture.as_str()) {
            return Err(CoreError::MetaInvalid(format!(
                "architecture '{}' is not one of {ACCEPTED_ARCHITECTURES:?}",
                self.architecture
            )));
        }
        if self.input_channels != 3 || self.input_height != 128 || self.input_width != 128 {
            return bad("input shape is not 3x128x128");
        }
        if self.num_classes != 3 || self.physics_features_dim != 4 {
            return bad("num_classes must be 3 and physics_features_dim must be 4");
        }
        if self.pooling_mode != "freq_preserve" || self.freq_bands != Some(4) {
            return bad("pooling must be freq_preserve with 4 bands");
        }
        if self.head_proj_dim != 128 {
            return bad("head_proj_dim must be 128");
        }
        if self.channel_norm_mean == [0.0; 3] && self.channel_norm_std == [1.0; 3] {
            return bad("channel_norm is the placeholder mean=0/std=1 written by save_bundle; use the .meta.json written by the training pipeline");
        }
        self.norm_stats().validate().map_err(|e| CoreError::MetaInvalid(e.to_string()))
    }

    pub fn norm_stats(&self) -> ChannelNormStats {
        ChannelNormStats { mean: self.channel_norm_mean, std: self.channel_norm_std }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn json(arch: &str, schema: u32) -> String {
        format!(r#"{{"schema_version":{schema},"architecture":"{arch}","input_channels":3,"input_height":128,"input_width":128,
          "num_classes":3,"pooling_mode":"freq_preserve","freq_bands":4,"head_proj_dim":128,"physics_features_dim":4,"num_parameters":1,
          "channel_norm_mean":[0.4,0.0,0.0],"channel_norm_std":[0.3,0.1,0.1]}}"#)
    }

    #[test]
    fn both_architecture_spellings_ok() {
        assert!(BundleMeta::from_json(&json("MobileNetV4-Conv-Small", 2)).is_ok());
        assert!(BundleMeta::from_json(&json("mobilenetv4_conv_small", 2)).is_ok());
    }

    #[test]
    fn other_architecture_or_schema_rejected() {
        assert!(BundleMeta::from_json(&json("resnet", 2)).is_err());
        let e = BundleMeta::from_json(&json("MobileNetV4-Conv-Small", 3)).unwrap_err();
        assert!(e.to_string().contains("schema_version"));
    }
}

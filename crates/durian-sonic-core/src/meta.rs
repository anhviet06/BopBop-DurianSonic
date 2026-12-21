//! Model bundle metadata (`.meta.json`) -> normalisation statistics.
//! Only metadata written by `training/pipeline.rs` is accepted. `save_bundle` writes placeholders
//! (mean = 0, std = 1); those are rejected because inference would be silently wrong.
use crate::dsp::ChannelNormStats;
use crate::error::CoreError;
use serde::Deserialize;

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
        if self.architecture != "mobilenetv4_conv_small" {
            return bad("architecture is not mobilenetv4_conv_small");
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

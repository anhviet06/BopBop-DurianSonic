//! Inference-only copy of `durian-sonic/src/model.rs` (MobileNetV4-Conv-Small + AcousticFusionHead).
//! Module/field names are identical so `.mpk` files saved by the original load here.
//! Training, pretrained-package and safetensors code are removed.
use burn::{
    nn::{
        conv::{Conv2d, Conv2dConfig},
        pool::{AdaptiveAvgPool2d, AdaptiveAvgPool2dConfig},
        BatchNorm, BatchNormConfig, Dropout, DropoutConfig, LayerNorm, LayerNormConfig, Linear,
        LinearConfig, PaddingConfig2d, Relu,
    },
    prelude::*,
    store::{BurnpackStore, ModuleSnapshot},
    tensor::{activation::softmax, Device, Tensor},
};
use serde::{Deserialize, Serialize};
use std::path::Path;


/// Pooling mode for MobileNetV4Backbone output.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub enum PoolingMode {
    /// Frequency-preserving pooling: AdaptiveAvgPool2d([freq_bands, 1])
    /// Preserves frequency structure while pooling time dimension.
    FreqPreserve { freq_bands: usize },
    /// Global average pooling: AdaptiveAvgPool2d([1, 1])
    /// Collapses both frequency and time dimensions.
    GlobalAvg,
}

/// Convolutional block: Conv2d -> BatchNorm -> ReLU.
///
/// # Arguments
/// - `in_ch`: Input channels
/// - `out_ch`: Output channels
/// - `kernel_size`: Convolution kernel size
/// - `stride`: Convolution stride
/// - `padding`: Padding size
#[derive(Module, Debug)]
pub struct ConvBnAct {
    pub conv: Conv2d,
    pub norm: BatchNorm,
    pub activation: Relu,
}

impl ConvBnAct {
    pub fn new(
        in_ch: usize,
        out_ch: usize,
        kernel_size: usize,
        stride: usize,
        padding: usize,
        device: &Device,
    ) -> Self {
        let conv = Conv2dConfig::new([in_ch, out_ch], [kernel_size, kernel_size])
            .with_stride([stride, stride])
            .with_padding(PaddingConfig2d::Explicit(
                padding, padding, padding, padding,
            ))
            .with_bias(false)
            .init(device);
        let norm = BatchNormConfig::new(out_ch).init(device);
        let activation = Relu::new();

        Self {
            conv,
            norm,
            activation,
        }
    }

    pub fn forward(&self, x: Tensor<4>) -> Tensor<4> {
        let x = self.conv.forward(x);
        let x = self.norm.forward(x);
        self.activation.forward(x)
    }
}

/// Fused Inverted Bottleneck (FusedIB) block from MobileNetV4.
///
/// Structure: standard 3x3 Conv (stride, groups=1) -> BN -> ReLU -> 1x1 PW -> BN
/// Residual skip when stride=1 and in_ch == out_ch.
#[derive(Module, Debug)]
pub struct FusedInvertedBottleneck {
    pub dw_conv: Conv2d,
    pub dw_norm: BatchNorm,
    pub dw_act: Relu,
    pub pw_conv: Conv2d,
    pub pw_norm: BatchNorm,
    pub use_residual: bool,
}

impl FusedInvertedBottleneck {
    pub fn new(
        in_ch: usize,
        out_ch: usize,
        expand_ratio: usize,
        stride: usize,
        device: &Device,
    ) -> Self {
        let expanded_ch = in_ch * expand_ratio;

        // Fused 3x3 expansion convolution (standard groups=1 per MobileNetV4 FusedIB)
        let dw_conv = Conv2dConfig::new([in_ch, expanded_ch], [3, 3])
            .with_stride([stride, stride])
            .with_padding(PaddingConfig2d::Explicit(1, 1, 1, 1))
            .with_bias(false)
            .init(device);
        let dw_norm = BatchNormConfig::new(expanded_ch).init(device);
        let dw_act = Relu::new();

        // 1x1 pointwise projection (linear)
        let pw_conv = Conv2dConfig::new([expanded_ch, out_ch], [1, 1])
            .with_bias(false)
            .init(device);
        let pw_norm = BatchNormConfig::new(out_ch).init(device);

        let use_residual = stride == 1 && in_ch == out_ch;

        Self {
            dw_conv,
            dw_norm,
            dw_act,
            pw_conv,
            pw_norm,
            use_residual,
        }
    }

    pub fn forward(&self, x: Tensor<4>) -> Tensor<4> {
        let identity = x.clone();

        // Fused 3x3 expansion
        let mut out = self.dw_conv.forward(x);
        out = self.dw_norm.forward(out);
        out = self.dw_act.forward(out);

        // Pointwise (linear, no activation)
        out = self.pw_conv.forward(out);
        out = self.pw_norm.forward(out);

        if self.use_residual {
            out = out + identity;
        }

        out
    }
}

/// Universal Inverted Bottleneck (UIB) block from MobileNetV4.
///
/// Used in Stage 2 and Stage 3 of MNv4-Conv-S.
///
/// Structure (ExtraDW / IB / ConvNeXt variants):
/// - Optional k_start x k_start DW start (linear)
/// - 1x1 PW expand -> BN -> ReLU
/// - Optional k_mid x k_mid DW mid (with stride) -> BN -> ReLU
/// - 1x1 PW project -> BN (linear)
/// - Residual skip when stride=1 and in_ch == out_ch
#[derive(Module, Debug)]
pub struct UniversalInvertedBottleneck {
    pub dw_start: Option<Conv2d>,
    pub dw_start_norm: Option<BatchNorm>,
    pub pw_exp: Conv2d,
    pub pw_exp_norm: BatchNorm,
    pub pw_exp_act: Relu,
    pub dw_mid: Option<Conv2d>,
    pub dw_mid_norm: Option<BatchNorm>,
    pub dw_mid_act: Relu,
    pub pw_proj: Conv2d,
    pub pw_proj_norm: BatchNorm,
    pub use_residual: bool,
}

impl UniversalInvertedBottleneck {
    /// Construct a UIB block with explicit depthwise kernel sizes (`0` disables that DW layer).
    pub fn with_kernels(
        in_ch: usize,
        out_ch: usize,
        expand_ratio: usize,
        stride: usize,
        start_dw_kernel: usize,
        mid_dw_kernel: usize,
        device: &Device,
    ) -> Self {
        let expanded_ch = in_ch * expand_ratio;

        // Optional DW start (linear, no activation)
        let (dw_start, dw_start_norm) = if start_dw_kernel > 0 {
            let pad = start_dw_kernel / 2;
            let conv = Conv2dConfig::new([in_ch, in_ch], [start_dw_kernel, start_dw_kernel])
                .with_stride([1, 1])
                .with_padding(PaddingConfig2d::Explicit(pad, pad, pad, pad))
                .with_groups(in_ch)
                .with_bias(false)
                .init(device);
            let norm = BatchNormConfig::new(in_ch).init(device);
            (Some(conv), Some(norm))
        } else {
            (None, None)
        };

        // 1x1 PW expand with ReLU
        let pw_exp = Conv2dConfig::new([in_ch, expanded_ch], [1, 1])
            .with_bias(false)
            .init(device);
        let pw_exp_norm = BatchNormConfig::new(expanded_ch).init(device);
        let pw_exp_act = Relu::new();

        // Optional DW mid with stride and ReLU
        let (dw_mid, dw_mid_norm) = if mid_dw_kernel > 0 {
            let pad = mid_dw_kernel / 2;
            let conv =
                Conv2dConfig::new([expanded_ch, expanded_ch], [mid_dw_kernel, mid_dw_kernel])
                    .with_stride([stride, stride])
                    .with_padding(PaddingConfig2d::Explicit(pad, pad, pad, pad))
                    .with_groups(expanded_ch)
                    .with_bias(false)
                    .init(device);
            let norm = BatchNormConfig::new(expanded_ch).init(device);
            (Some(conv), Some(norm))
        } else {
            (None, None)
        };
        let dw_mid_act = Relu::new();

        // 1x1 PW project (linear, no activation)
        let pw_proj = Conv2dConfig::new([expanded_ch, out_ch], [1, 1])
            .with_bias(false)
            .init(device);
        let pw_proj_norm = BatchNormConfig::new(out_ch).init(device);

        let use_residual = stride == 1 && in_ch == out_ch;

        Self {
            dw_start,
            dw_start_norm,
            pw_exp,
            pw_exp_norm,
            pw_exp_act,
            dw_mid,
            dw_mid_norm,
            dw_mid_act,
            pw_proj,
            pw_proj_norm,
            use_residual,
        }
    }

    /// Construct a UIB block using 3x3 depthwise kernels when enabled.
    pub fn new(
        in_ch: usize,
        out_ch: usize,
        expand_ratio: usize,
        stride: usize,
        use_extra_dw: bool,
        use_mid_dw: bool,
        device: &Device,
    ) -> Self {
        Self::with_kernels(
            in_ch,
            out_ch,
            expand_ratio,
            stride,
            if use_extra_dw { 3 } else { 0 },
            if use_mid_dw { 3 } else { 0 },
            device,
        )
    }

    pub fn forward(&self, x: Tensor<4>) -> Tensor<4> {
        let identity = x.clone();
        let mut out = x;

        // Optional DW start (linear)
        if let (Some(conv), Some(norm)) = (&self.dw_start, &self.dw_start_norm) {
            out = conv.forward(out);
            out = norm.forward(out);
        }

        // PW expand + ReLU
        out = self.pw_exp.forward(out);
        out = self.pw_exp_norm.forward(out);
        out = self.pw_exp_act.forward(out);

        // Optional DW mid + ReLU
        if let (Some(conv), Some(norm)) = (&self.dw_mid, &self.dw_mid_norm) {
            out = conv.forward(out);
            out = norm.forward(out);
            out = self.dw_mid_act.forward(out);
        }

        // PW project (linear)
        out = self.pw_proj.forward(out);
        out = self.pw_proj_norm.forward(out);

        if self.use_residual {
            out = out + identity;
        }

        out
    }
}

/// Default Hugging Face source repository for pretrained MobileNetV4-Conv-Small weights.
pub const DEFAULT_PRETRAINED_SOURCE_REPO: &str = "timm/mobilenetv4_conv_small.e2400_r224_in1k";

/// Expected number of mapped tensors (46 Conv+BN pairs x 5 tensors each) in MobileNetV4Backbone.
pub const EXPECTED_BACKBONE_TENSORS: usize = 230;


/// MobileNetV4-Conv-Small backbone (Qin et al., 2024, arXiv:2404.10518).
///
/// Exact match to `timm/mobilenetv4_conv_small.e2400_r224_in1k` (Table 10) excluding
/// the 1000-class ImageNet linear classifier.
///
/// # Architecture (MNv4-Conv-S, Table 10)
///
/// - conv_stem: 3->32 s=2 (3x3 ConvBnAct)
/// - stage0: 3x3 s=2 (32->32) + 1x1 s=1 (32->32) ConvBnAct pair
/// - stage1: 3x3 s=2 (32->96) + 1x1 s=1 (96->64) ConvBnAct pair
/// - stage2: 6 UIB blocks (64->96, s=2 on block0, ExtraDW / 4x IB / ConvNeXt)
/// - stage3: 6 UIB blocks (96->128, s=2 on block0, 2x ExtraDW / 4x IB)
/// - stage4: 1x1 ConvBnAct (128->960)
/// - pooling: AdaptiveAvgPool2d([freq_bands, 1]) or [1, 1]
/// - conv_head: 1x1 ConvBnAct (960->1280)
///
/// # Parameters
/// 2,493,024 trainable parameters (230 tensors including BatchNorm running statistics)
#[derive(Module, Debug)]
pub struct MobileNetV4Backbone {
    pub conv_stem: ConvBnAct,
    // Stage 0: FusedIB pair (timm blocks.0.0 + blocks.0.1)
    pub stage0_block0: ConvBnAct,
    pub stage0_block1: ConvBnAct,
    // Stage 1: FusedIB pair (timm blocks.1.0 + blocks.1.1)
    pub stage1_block0: ConvBnAct,
    pub stage1_block1: ConvBnAct,
    // Stage 2: UIB blocks (6 blocks, timm blocks.2.0..5)
    pub stage2_block0: UniversalInvertedBottleneck,
    pub stage2_block1: UniversalInvertedBottleneck,
    pub stage2_block2: UniversalInvertedBottleneck,
    pub stage2_block3: UniversalInvertedBottleneck,
    pub stage2_block4: UniversalInvertedBottleneck,
    pub stage2_block5: UniversalInvertedBottleneck,
    // Stage 3: UIB blocks (6 blocks, timm blocks.3.0..5)
    pub stage3_block0: UniversalInvertedBottleneck,
    pub stage3_block1: UniversalInvertedBottleneck,
    pub stage3_block2: UniversalInvertedBottleneck,
    pub stage3_block3: UniversalInvertedBottleneck,
    pub stage3_block4: UniversalInvertedBottleneck,
    pub stage3_block5: UniversalInvertedBottleneck,
    // Stage 4: 1x1 conv (timm blocks.4.0)
    pub stage4_conv: ConvBnAct,
    pub pooling: AdaptiveAvgPool2d,
    pub conv_head: ConvBnAct,
    #[module(skip)]
    pub pooling_mode: PoolingMode,
}

impl MobileNetV4Backbone {
    /// Create MobileNetV4-Conv-Small backbone matching `timm/mobilenetv4_conv_small.e2400_r224_in1k`.
    ///
    /// Reference: Qin et al., 2024, "MobileNetV4: Universal Models for the Mobile Ecosystem",
    /// arXiv:2404.10518, Table 10.
    pub fn new(pooling_mode: PoolingMode, device: &Device) -> Self {
        // Stem: 3->32, k=3, s=2
        let conv_stem = ConvBnAct::new(3, 32, 3, 2, 1, device);

        // Stage 0: 32->32 k=3 s=2 followed by 32->32 k=1 s=1
        let stage0_block0 = ConvBnAct::new(32, 32, 3, 2, 1, device);
        let stage0_block1 = ConvBnAct::new(32, 32, 1, 1, 0, device);

        // Stage 1: 32->96 k=3 s=2 followed by 96->64 k=1 s=1
        let stage1_block0 = ConvBnAct::new(32, 96, 3, 2, 1, device);
        let stage1_block1 = ConvBnAct::new(96, 64, 1, 1, 0, device);

        // Stage 2: 6 UIB blocks (64 -> 96, stride=2 at block0)
        let stage2_block0 = UniversalInvertedBottleneck::with_kernels(64, 96, 3, 2, 5, 5, device);
        let stage2_block1 = UniversalInvertedBottleneck::with_kernels(96, 96, 2, 1, 0, 3, device);
        let stage2_block2 = UniversalInvertedBottleneck::with_kernels(96, 96, 2, 1, 0, 3, device);
        let stage2_block3 = UniversalInvertedBottleneck::with_kernels(96, 96, 2, 1, 0, 3, device);
        let stage2_block4 = UniversalInvertedBottleneck::with_kernels(96, 96, 2, 1, 0, 3, device);
        let stage2_block5 = UniversalInvertedBottleneck::with_kernels(96, 96, 4, 1, 3, 0, device);

        // Stage 3: 6 UIB blocks (96 -> 128, stride=2 at block0)
        let stage3_block0 = UniversalInvertedBottleneck::with_kernels(96, 128, 6, 2, 3, 3, device);
        let stage3_block1 = UniversalInvertedBottleneck::with_kernels(128, 128, 4, 1, 5, 5, device);
        let stage3_block2 = UniversalInvertedBottleneck::with_kernels(128, 128, 4, 1, 0, 5, device);
        let stage3_block3 = UniversalInvertedBottleneck::with_kernels(128, 128, 3, 1, 0, 5, device);
        let stage3_block4 = UniversalInvertedBottleneck::with_kernels(128, 128, 4, 1, 0, 3, device);
        let stage3_block5 = UniversalInvertedBottleneck::with_kernels(128, 128, 4, 1, 0, 3, device);

        // Stage 4: 1x1 128->960
        let stage4_conv = ConvBnAct::new(128, 960, 1, 1, 0, device);

        // Configurable spatial pooling
        let pooling = match &pooling_mode {
            PoolingMode::FreqPreserve { freq_bands } => {
                AdaptiveAvgPool2dConfig::new([*freq_bands, 1]).init()
            }
            PoolingMode::GlobalAvg => AdaptiveAvgPool2dConfig::new([1, 1]).init(),
        };

        // Pretrained tail projection: 1x1 960->1280 + BN + ReLU
        let conv_head = ConvBnAct::new(960, 1280, 1, 1, 0, device);

        Self {
            conv_stem,
            stage0_block0,
            stage0_block1,
            stage1_block0,
            stage1_block1,
            stage2_block0,
            stage2_block1,
            stage2_block2,
            stage2_block3,
            stage2_block4,
            stage2_block5,
            stage3_block0,
            stage3_block1,
            stage3_block2,
            stage3_block3,
            stage3_block4,
            stage3_block5,
            stage4_conv,
            pooling,
            conv_head,
            pooling_mode,
        }
    }

    /// Forward pass: [B, 3, H, W] -> [B, 1280, freq_bands, 1] or [B, 1280, 1, 1]
    pub fn forward(&self, x: Tensor<4>) -> Tensor<4> {
        let mut x = self.conv_stem.forward(x);

        // Stage 0
        x = self.stage0_block0.forward(x);
        x = self.stage0_block1.forward(x);

        // Stage 1
        x = self.stage1_block0.forward(x);
        x = self.stage1_block1.forward(x);

        // Stage 2
        x = self.stage2_block0.forward(x);
        x = self.stage2_block1.forward(x);
        x = self.stage2_block2.forward(x);
        x = self.stage2_block3.forward(x);
        x = self.stage2_block4.forward(x);
        x = self.stage2_block5.forward(x);

        // Stage 3
        x = self.stage3_block0.forward(x);
        x = self.stage3_block1.forward(x);
        x = self.stage3_block2.forward(x);
        x = self.stage3_block3.forward(x);
        x = self.stage3_block4.forward(x);
        x = self.stage3_block5.forward(x);

        // Stage 4
        x = self.stage4_conv.forward(x);

        // Pooling
        x = self.pooling.forward(x);

        // Head projection
        self.conv_head.forward(x)
    }

    /// Count exact parameters in backbone via Burn's `Module::num_params`.
    pub fn num_params_count(&self) -> usize {
        self.num_params()
    }
}

/// Acoustic Fusion Head for DurianMobileNetV4.
///
/// Combines MobileNetV4 backbone features with 4D physics features.
///
/// # Architecture
/// - Spectrogram branch: 1x1 channel_proj 1280 -> head_proj_dim + BN + ReLU
/// - Physics branch: Linear(4 -> 32) + LayerNorm(32) + ReLU
/// - Late fusion: Concat -> Dropout -> Linear -> ReLU -> Dropout -> Linear
#[derive(Module, Debug)]
pub struct AcousticFusionHead {
    pub channel_proj: Conv2d,
    pub channel_proj_norm: BatchNorm,
    pub channel_proj_act: Relu,
    pub phys_linear: Linear,
    pub phys_norm: LayerNorm,
    pub phys_act: Relu,
    pub dropout1: Dropout,
    pub fc1: Linear,
    pub fc1_act: Relu,
    pub dropout2: Dropout,
    pub fc_out: Linear,
    pub head_proj_dim: usize,
    pub freq_bands: usize,
}

impl AcousticFusionHead {
    pub fn new(
        head_proj_dim: usize,
        freq_bands: usize,
        num_classes: usize,
        dropout: f64,
        device: &Device,
    ) -> Self {
        // 1x1 channel projection
        let channel_proj = Conv2dConfig::new([1280, head_proj_dim], [1, 1])
            .with_bias(false)
            .init(device);
        let channel_proj_norm = BatchNormConfig::new(head_proj_dim).init(device);
        let channel_proj_act = Relu::new();

        // Physics branch
        let phys_linear = LinearConfig::new(4, 32).init(device);
        let phys_norm = LayerNormConfig::new(32).init(device);
        let phys_act = Relu::new();

        // Fusion head
        let fused_dim = head_proj_dim * freq_bands + 32;
        let dropout1 = DropoutConfig::new(dropout).init();
        let fc1 = LinearConfig::new(fused_dim, 128).init(device);
        let fc1_act = Relu::new();
        let dropout2 = DropoutConfig::new(dropout * 0.5).init();
        let fc_out = LinearConfig::new(128, num_classes).init(device);

        Self {
            channel_proj,
            channel_proj_norm,
            channel_proj_act,
            phys_linear,
            phys_norm,
            phys_act,
            dropout1,
            fc1,
            fc1_act,
            dropout2,
            fc_out,
            head_proj_dim,
            freq_bands,
        }
    }

    pub fn forward(&self, backbone_feats: Tensor<4>, phys_feats: Tensor<2>) -> Tensor<2> {
        // Spectrogram branch: [B, 1280, F, 1] -> [B, head_proj_dim, F, 1]
        let mut spec_feats = self.channel_proj.forward(backbone_feats);
        spec_feats = self.channel_proj_norm.forward(spec_feats);
        spec_feats = self.channel_proj_act.forward(spec_feats);

        // Flatten: [B, head_proj_dim, F, 1] -> [B, head_proj_dim * F]
        let [batch_size, _, _, _] = spec_feats.dims();
        let spec_emb = spec_feats.reshape([batch_size, self.head_proj_dim * self.freq_bands]);

        // Physics branch: [B, 4] -> [B, 32]
        let mut phys_emb = self.phys_linear.forward(phys_feats);
        phys_emb = self.phys_norm.forward(phys_emb);
        phys_emb = self.phys_act.forward(phys_emb);

        // Late fusion
        let fused = Tensor::cat(vec![spec_emb, phys_emb], 1);

        // Classification head
        let mut x = self.dropout1.forward(fused);
        x = self.fc1.forward(x);
        x = self.fc1_act.forward(x);
        x = self.dropout2.forward(x);
        self.fc_out.forward(x)
    }
}

#[derive(Module, Debug)]
pub struct DurianMobileNetV4 {
    pub backbone: MobileNetV4Backbone,
    pub head: AcousticFusionHead,
}

impl DurianMobileNetV4 {
    /// Random-initialised model with the architecture used by the original (freq_preserve, 4 bands, head 128).
    pub fn new(pooling_mode: PoolingMode, head_proj_dim: usize, num_classes: usize, dropout: f64, device: &Device) -> Self {
        let freq_bands = match &pooling_mode {
            PoolingMode::FreqPreserve { freq_bands } => *freq_bands,
            PoolingMode::GlobalAvg => 1,
        };
        let backbone = MobileNetV4Backbone::new(pooling_mode, device);
        let head = AcousticFusionHead::new(head_proj_dim, freq_bands, num_classes, dropout, device);
        Self { backbone, head }
    }

    pub fn forward(&self, mel_spec: Tensor<4>, phys_feats: Tensor<2>) -> Tensor<2> {
        let backbone_feats = self.backbone.forward(mel_spec);
        self.head.forward(backbone_feats, phys_feats)
    }

    pub fn forward_proba(&self, mel_spec: Tensor<4>, phys_feats: Tensor<2>) -> Tensor<2> {
        softmax(self.forward(mel_spec, phys_feats), 1)
    }

    pub fn num_params_count(&self) -> usize {
        self.num_params()
    }

    pub fn load_mpk<P: AsRef<Path>>(mut self, input_path: P) -> anyhow::Result<Self> {
        let path = input_path.as_ref();
        if !path.exists() {
            anyhow::bail!("Model file not found: {}", path.display());
        }
        let mut store = BurnpackStore::from_file(path);
        self.load_from(&mut store)
            .map_err(|e| anyhow::anyhow!("Failed to load model from {}: {:?}", path.display(), e))?;
        Ok(self)
    }
}

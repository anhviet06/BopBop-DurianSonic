//! DurianSonic inference core (no training, no GPU, no file decoding).
//!
//! `Analyzer::analyze(pcm, sample_rate, DetectionMode::Strict)` is the app entry point.
pub mod aggregate;
pub mod analyzer;
pub mod dsp;
pub mod error;
pub mod meta;
pub mod model;
pub mod taps;
pub mod testsig;

pub use analyzer::{Analysis, Analyzer, CLASS_NAMES};
pub use error::CoreError;
pub use taps::{DetectionMode, StrictGate, TapCount, TapExtractor, MAX_TAPS_PER_RECORDING};

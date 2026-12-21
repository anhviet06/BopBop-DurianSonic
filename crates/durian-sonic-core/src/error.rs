//! Errors returned by the core. None of these may panic the host app.
use thiserror::Error;

#[derive(Debug, Error, Clone, PartialEq)]
pub enum CoreError {
    #[error("audio is empty")]
    EmptyAudio,
    #[error("invalid sample rate: {0} Hz")]
    InvalidSampleRate(u32),
    #[error("audio contains NaN or infinite samples")]
    InvalidSamples,
    #[error("audio too short: {got_ms} ms, need at least {need_ms} ms")]
    TooShort { got_ms: u32, need_ms: u32 },
    #[error("no tap detected in the recording")]
    NoTapsDetected,
    #[error("resampling failed: {0}")]
    Resample(String),
    #[error("model file error: {0}")]
    ModelLoad(String),
    #[error("model metadata rejected: {0}")]
    MetaInvalid(String),
    #[error("inference failed: {0}")]
    Inference(String),
}

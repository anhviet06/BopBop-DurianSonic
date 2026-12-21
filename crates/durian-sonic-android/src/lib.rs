//! JNI bridge for `com.bopbop.core.NativeCore`.
//!
//! Contract: every native function either returns a value or throws `com.bopbop.core.CoreException`
//! whose message is `"<CODE>|<text>"`. Rust panics are caught and reported as code `PANIC`;
//! nothing unwinds across the JNI boundary.
use durian_sonic_core::{Analyzer, CoreError, DetectionMode, StrictGate, TapExtractor};
use jni::objects::{JClass, JFloatArray, JString};
use jni::sys::{jfloat, jfloatArray, jint, jintArray, jlong, jstring};
use jni::JNIEnv;
use std::any::Any;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::Path;
use std::sync::Mutex;
use std::time::Instant;

const EXCEPTION_CLASS: &str = "com/bopbop/core/CoreException";

type Failure = (String, String);

fn code_of(e: &CoreError) -> &'static str {
    match e {
        CoreError::EmptyAudio => "EMPTY_AUDIO",
        CoreError::InvalidSampleRate(_) => "INVALID_SAMPLE_RATE",
        CoreError::InvalidSamples => "INVALID_SAMPLES",
        CoreError::TooShort { .. } => "TOO_SHORT",
        CoreError::NoTapsDetected => "NO_TAPS",
        CoreError::Resample(_) => "RESAMPLE",
        CoreError::ModelLoad(_) => "MODEL_LOAD",
        CoreError::MetaInvalid(_) => "META_INVALID",
        CoreError::Inference(_) => "INFERENCE",
    }
}

fn fail(e: CoreError) -> Failure {
    (code_of(&e).to_string(), e.to_string())
}

fn bad_arg(msg: &str) -> Failure {
    ("BAD_ARGUMENT".to_string(), msg.to_string())
}

fn panic_text(p: Box<dyn Any + Send>) -> String {
    if let Some(s) = p.downcast_ref::<&str>() {
        (*s).to_string()
    } else if let Some(s) = p.downcast_ref::<String>() {
        s.clone()
    } else {
        "unknown panic".to_string()
    }
}

/// Run `f`, turning errors and panics into a thrown CoreException and returning `default`.
fn guard<T>(env: &mut JNIEnv, default: T, f: impl FnOnce(&mut JNIEnv) -> Result<T, Failure>) -> T {
    let outcome = catch_unwind(AssertUnwindSafe(|| f(env)));
    let (code, msg) = match outcome {
        Ok(Ok(v)) => return v,
        Ok(Err(f)) => f,
        Err(p) => ("PANIC".to_string(), panic_text(p)),
    };
    if !env.exception_check().unwrap_or(false) {
        let _ = env.throw_new(EXCEPTION_CLASS, format!("{code}|{msg}"));
    }
    default
}

fn mode_of(mode: jint) -> Result<DetectionMode, Failure> {
    match mode {
        0 => Ok(DetectionMode::Strict),
        1 => Ok(DetectionMode::OriginalCompat),
        _ => Err(bad_arg("mode must be 0 (Strict) or 1 (OriginalCompat)")),
    }
}

fn read_floats(env: &mut JNIEnv, arr: &JFloatArray) -> Result<Vec<f32>, Failure> {
    let len = env.get_array_length(arr).map_err(|e| bad_arg(&format!("array length: {e}")))? as usize;
    let mut buf = vec![0.0f32; len];
    env.get_float_array_region(arr, 0, &mut buf).map_err(|e| bad_arg(&format!("array read: {e}")))?;
    Ok(buf)
}

fn analyzer<'a>(handle: jlong) -> Result<&'a Mutex<Analyzer>, Failure> {
    if handle == 0 {
        return Err(bad_arg("null analyzer handle"));
    }
    // SAFETY: the handle was produced by nativeLoad (Box::into_raw) and Kotlin guarantees it is not used after nativeFree.
    Ok(unsafe { &*(handle as *const Mutex<Analyzer>) })
}

#[no_mangle]
pub extern "system" fn Java_com_bopbop_core_NativeCore_nativeVersion<'l>(mut env: JNIEnv<'l>, _c: JClass<'l>) -> jstring {
    guard(&mut env, std::ptr::null_mut(), |env| {
        let s = format!("durian-sonic-android {}", env!("CARGO_PKG_VERSION"));
        env.new_string(s).map(|s| s.into_raw()).map_err(|e| bad_arg(&e.to_string()))
    })
}

#[no_mangle]
pub extern "system" fn Java_com_bopbop_core_NativeCore_nativeLoad<'l>(
    mut env: JNIEnv<'l>,
    _c: JClass<'l>,
    mpk_path: JString<'l>,
    meta_json: JString<'l>,
) -> jlong {
    guard(&mut env, 0, |env| {
        let path: String = env.get_string(&mpk_path).map_err(|e| bad_arg(&e.to_string()))?.into();
        let meta: String = env.get_string(&meta_json).map_err(|e| bad_arg(&e.to_string()))?.into();
        let a = Analyzer::load(Path::new(&path), &meta).map_err(fail)?;
        Ok(Box::into_raw(Box::new(Mutex::new(a))) as jlong)
    })
}

#[no_mangle]
pub extern "system" fn Java_com_bopbop_core_NativeCore_nativeFree<'l>(mut env: JNIEnv<'l>, _c: JClass<'l>, handle: jlong) {
    guard(&mut env, (), |_| {
        if handle != 0 {
            // SAFETY: see `analyzer`; called once by Kotlin.
            drop(unsafe { Box::from_raw(handle as *mut Mutex<Analyzer>) });
        }
        Ok(())
    })
}

/// Returns JSON: valid_taps, onsets_found, tap_probs, tap_entropy, recording_probs, recording_entropy,
/// predicted_class, used_fallback, rust_elapsed_us. `gate_*` are the Strict noise-gate values from thresholds.json.
#[no_mangle]
pub extern "system" fn Java_com_bopbop_core_NativeCore_nativeAnalyze<'l>(
    mut env: JNIEnv<'l>,
    _c: JClass<'l>,
    handle: jlong,
    pcm: JFloatArray<'l>,
    sample_rate: jint,
    mode: jint,
    gate_ratio: jfloat,
    gate_min_peak: jfloat,
) -> jstring {
    guard(&mut env, std::ptr::null_mut(), |env| {
        let a = analyzer(handle)?;
        let samples = read_floats(env, &pcm)?;
        let mode = mode_of(mode)?;
        let gate = StrictGate { min_peak_to_floor: gate_ratio, min_peak_rms: gate_min_peak };
        let sr = u32::try_from(sample_rate).map_err(|_| fail(CoreError::InvalidSampleRate(0)))?;
        let t0 = Instant::now();
        let r = {
            let guard = a.lock().map_err(|_| ("INTERNAL".to_string(), "analyzer lock poisoned".to_string()))?;
            guard.analyze_gated(&samples, sr, mode, &gate).map_err(fail)?
        };
        let json = serde_json::json!({
            "valid_taps": r.valid_taps,
            "onsets_found": r.onsets_found,
            "tap_probs": r.tap_probs,
            "tap_entropy": r.tap_entropy,
            "recording_probs": r.recording_probs,
            "recording_entropy": r.recording_entropy,
            "predicted_class": r.predicted_class,
            "used_fallback": r.used_fallback,
            "rust_elapsed_us": t0.elapsed().as_micros() as u64,
        });
        env.new_string(json.to_string()).map(|s| s.into_raw()).map_err(|e| bad_arg(&e.to_string()))
    })
}

/// Live counter (no model): returns `[count, last_center_22k, samples_22k, elapsed_us]`.
#[no_mangle]
pub extern "system" fn Java_com_bopbop_core_NativeCore_nativeCountTaps<'l>(
    mut env: JNIEnv<'l>,
    _c: JClass<'l>,
    pcm: JFloatArray<'l>,
    sample_rate: jint,
    gate_ratio: jfloat,
    gate_min_peak: jfloat,
) -> jintArray {
    guard(&mut env, std::ptr::null_mut(), |env| {
        let samples = read_floats(env, &pcm)?;
        let gate = StrictGate { min_peak_to_floor: gate_ratio, min_peak_rms: gate_min_peak };
        let sr = u32::try_from(sample_rate).map_err(|_| fail(CoreError::InvalidSampleRate(0)))?;
        let t0 = Instant::now();
        let c = TapExtractor::new().count_taps(&samples, sr, &gate).map_err(fail)?;
        let out = [c.count as i32, c.last_center_22k as i32, c.samples_22k as i32, t0.elapsed().as_micros().min(i32::MAX as u128) as i32];
        let arr = env.new_int_array(4).map_err(|e| bad_arg(&e.to_string()))?;
        env.set_int_array_region(&arr, 0, &out).map_err(|e| bad_arg(&e.to_string()))?;
        Ok(arr.into_raw())
    })
}

/// DSP only (no model, no handle). Layout of the returned float array:
/// `[n_taps, used_fallback, onsets_found]` then per tap `[center_sample, p0..p3, log_mel(128*128)]`.
#[no_mangle]
pub extern "system" fn Java_com_bopbop_core_NativeCore_nativeExtractTaps<'l>(
    mut env: JNIEnv<'l>,
    _c: JClass<'l>,
    pcm: JFloatArray<'l>,
    sample_rate: jint,
    mode: jint,
) -> jfloatArray {
    guard(&mut env, std::ptr::null_mut(), |env| {
        let samples = read_floats(env, &pcm)?;
        let mode = mode_of(mode)?;
        let sr = u32::try_from(sample_rate).map_err(|_| fail(CoreError::InvalidSampleRate(0)))?;
        let ex = durian_sonic_core::TapExtractor::new().extract(&samples, sr, mode).map_err(fail)?;
        let mut out: Vec<f32> = Vec::with_capacity(3 + ex.taps.len() * (5 + 16384));
        out.extend_from_slice(&[ex.taps.len() as f32, if ex.used_fallback { 1.0 } else { 0.0 }, ex.onsets_found as f32]);
        for t in &ex.taps {
            out.push(t.center_sample as f32);
            out.extend_from_slice(&t.physics);
            out.extend_from_slice(&t.log_mel);
        }
        let arr = env.new_float_array(out.len() as i32).map_err(|e| bad_arg(&e.to_string()))?;
        env.set_float_array_region(&arr, 0, &out).map_err(|e| bad_arg(&e.to_string()))?;
        Ok(arr.into_raw())
    })
}

/// Test hook (feature `test-hooks`, debug builds only): always panics, to prove a Rust panic reaches Kotlin as
/// CoreException("PANIC|..."). The symbol does not exist in release libraries.
#[cfg(feature = "test-hooks")]
#[no_mangle]
pub extern "system" fn Java_com_bopbop_core_DebugHooks_nativeDebugPanic<'l>(mut env: JNIEnv<'l>, _c: JClass<'l>) {
    guard(&mut env, (), |_| -> Result<(), Failure> { panic!("intentional test panic") })
}

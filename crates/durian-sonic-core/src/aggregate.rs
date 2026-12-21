//! Entropy-weighted multi-tap voting. Same math as `durian-sonic/src/training/aggregation.rs`
//! (`aggregate_recording_probabilities`), plus a NaN-safe entropy helper.

const LN3: f32 = 1.0986123;
const LOG_FLOOR: f32 = 1e-12;
const ALPHA_SUM_THRESHOLD: f32 = 1e-6;

/// Shannon entropy H = -sum p ln(max(p, 1e-12)), in nats (max ln 3 for 3 classes).
pub fn entropy(probs: &[f32; 3]) -> f32 {
    probs.iter().map(|&p| -p * p.max(LOG_FLOOR).ln()).sum()
}

/// alpha_k = clamp(1 - H/ln3, 0, 1); P = sum(alpha*P_k)/sum(alpha); mean fallback if sum(alpha) <= 1e-6.
/// Returns uniform [1/3;3] for an empty input (callers must reject empty input before).
pub fn aggregate(tap_probs: &[[f32; 3]]) -> [f32; 3] {
    if tap_probs.is_empty() {
        return [1.0 / 3.0; 3];
    }
    let mut weighted_sum = [0.0f32; 3];
    let mut alpha_sum = 0.0f32;
    for probs in tap_probs {
        let alpha = (1.0 - entropy(probs) / LN3).clamp(0.0, 1.0);
        alpha_sum += alpha;
        for c in 0..3 {
            weighted_sum[c] += alpha * probs[c];
        }
    }
    if alpha_sum <= ALPHA_SUM_THRESHOLD {
        let mut uniform = [0.0f32; 3];
        for c in 0..3 {
            uniform[c] = tap_probs.iter().map(|p| p[c]).sum::<f32>() / tap_probs.len() as f32;
        }
        return uniform;
    }
    let mut result = [0.0f32; 3];
    for c in 0..3 {
        result[c] = weighted_sum[c] / alpha_sum;
    }
    result
}

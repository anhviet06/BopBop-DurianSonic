package com.bopbop.app

import android.content.Context
import org.json.JSONObject

/**
 * Every provisional threshold of the app, read from assets/thresholds.json (marked TẠM there).
 * Nothing here is calibrated yet (waits for T1.5 and real recordings).
 */
data class Thresholds(
    val gatePeakToFloor: Float,
    val gateMinPeakRms: Float,
    val minValidTaps: Int,
    val uncertainBelow: Float,
    val highConfidenceAtLeast: Float,
    val targetTaps: Int,
    val tailSeconds: Float,
    val maxWaitSeconds: Float,
    val maxRecordSeconds: Float,
    val countEverySeconds: Float,
    val noisyFloorRms: Float,
    val noisyForSeconds: Float,
    val clippedFraction: Float,
) {
    companion object {
        fun parse(json: String): Thresholds {
            val o = JSONObject(json)
            val g = o.getJSONObject("noise_gate")
            val r = o.getJSONObject("result")
            val l = o.getJSONObject("listening")
            fun JSONObject.f(k: String) = getDouble(k).toFloat()
            return Thresholds(
                g.f("min_peak_to_floor"), g.f("min_peak_rms"),
                r.getInt("min_valid_taps"), r.f("uncertain_if_top_probability_below"), r.f("high_confidence_if_top_probability_at_least"),
                l.getInt("target_taps"), l.f("tail_seconds"), l.f("max_wait_seconds"), l.f("max_record_seconds"),
                l.f("count_every_seconds"), l.f("noisy_floor_rms"), l.f("noisy_for_seconds"), l.f("clipped_fraction"),
            )
        }

        fun load(context: Context): Thresholds =
            parse(context.assets.open("thresholds.json").use { String(it.readBytes(), Charsets.UTF_8) })
    }
}

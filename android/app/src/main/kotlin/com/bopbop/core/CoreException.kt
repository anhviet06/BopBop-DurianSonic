package com.bopbop.core

/**
 * Thrown by the native core. Message format from Rust is "CODE|text"; [code] and [detail] split it.
 * Codes: EMPTY_AUDIO, INVALID_SAMPLE_RATE, INVALID_SAMPLES, TOO_SHORT, NO_TAPS, RESAMPLE, MODEL_LOAD,
 * META_INVALID, INFERENCE, BAD_ARGUMENT, INTERNAL, PANIC.
 */
class CoreException(message: String) : RuntimeException(message) {
    val code: String = message.substringBefore('|', "UNKNOWN")
    val detail: String = if (message.contains('|')) message.substringAfter('|') else message
}

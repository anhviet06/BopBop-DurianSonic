package com.bopbop.core

import java.util.concurrent.Future

/** DEBUG BUILDS ONLY (this file lives in src/debug). The native symbol exists only when the .so is built with `--features test-hooks`. */
object DebugHooks {
    init {
        System.loadLibrary("durian_sonic_android")
    }

    external fun nativeDebugPanic()
}

/** Provokes a Rust panic on the engine thread; the Future fails with CoreException("PANIC|..."). */
fun CoreEngine.debugPanic(): Future<Unit> = submit { DebugHooks.nativeDebugPanic() }

package com.nnk218.il2cppdumper.util

import android.util.Log
import com.nnk218.il2cppdumper.BuildConfig

/**
 * Debug-only logging, stripped in release builds via R8/BuildConfig.
 * Use [d] for verbose diagnostics; keep [e] for user-facing errors.
 */
object L {
    fun d(tag: String, msg: String) {
        if (BuildConfig.DEBUG) Log.d(tag, msg)
    }
}

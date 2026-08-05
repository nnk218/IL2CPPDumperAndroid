package com.nnk218.il2cppdumper.bubble

import android.content.Context

internal object WindowPrefs {
    private const val FILE = "floating_window"
    private const val KEY_BUBBLE_X = "bubble_x"
    private const val KEY_BUBBLE_Y = "bubble_y"

    private fun p(ctx: Context) = ctx.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    var bubbleX: Int
        get() = p(appContext).getInt(KEY_BUBBLE_X, -1)
        set(v) { p(appContext).edit().putInt(KEY_BUBBLE_X, v).apply() }

    var bubbleY: Int
        get() = p(appContext).getInt(KEY_BUBBLE_Y, -1)
        set(v) { p(appContext).edit().putInt(KEY_BUBBLE_Y, v).apply() }

    private lateinit var appContext: Context
    fun init(ctx: Context) { appContext = ctx.applicationContext }
}

package com.nnk218.il2cppdumper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.nnk218.il2cppdumper.bubble.BubbleService
import com.nnk218.il2cppdumper.bubble.WindowPrefs
import com.nnk218.il2cppdumper.ui.AppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        instance = this
        WindowPrefs.init(this)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance === this) instance = null
    }

    fun minimizeToBubble() {
        BubbleService.start(this)
        moveTaskToBack(true)
    }

    companion object {
        @Volatile
        var instance: MainActivity? = null
    }
}

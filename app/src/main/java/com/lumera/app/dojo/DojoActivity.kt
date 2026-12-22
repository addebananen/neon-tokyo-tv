package com.lumera.app.dojo

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/** Bass Dojo, the OS's bass practice app (its lessons come in the next commit). */
class DojoActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!com.lumera.app.os.NeonOs.active) { finish(); return }
        com.lumera.app.jam.Jam.init(this)
        setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFF050B18)), contentAlignment = Alignment.Center) {
                BasicText("Bass Dojo")
            }
        }
    }
}

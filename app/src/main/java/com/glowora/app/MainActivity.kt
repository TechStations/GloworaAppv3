package com.glowora.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = Db(applicationContext)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Color(0xFFB5476B), onPrimary = Color.White,
                secondaryContainer = Color(0xFFFFD9E4), background = Color(0xFFFFF8F9), surface = Color(0xFFFFF8F9)
            )) { Root(db) }
        }
    }
}

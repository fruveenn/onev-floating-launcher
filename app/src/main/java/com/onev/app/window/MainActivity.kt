package com.onev.app.window

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.onev.app.window.core.EngineRepository
import com.onev.app.window.data.DisplayMetricsReader
import com.onev.app.window.ui.AppRoot

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        EngineRepository.setDisplay(DisplayMetricsReader.read(this))
        setContent {
            AppRoot()
        }
    }

    override fun onResume() {
        super.onResume()
        EngineRepository.setDisplay(DisplayMetricsReader.read(this))
        // Installed apps may have changed while OneV was in the background.
        com.onev.app.window.data.AppCatalog.refresh()
    }
}

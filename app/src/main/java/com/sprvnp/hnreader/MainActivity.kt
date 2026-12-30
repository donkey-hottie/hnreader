package com.sprvnp.hnreader

import android.app.Application
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import com.sprvnp.hnreader.data.Store
import com.sprvnp.hnreader.ui.ReaderApp
import com.sprvnp.hnreader.ui.isDark

class App : Application() {
    val store by lazy { Store(this) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = (application as App).store
        setContent {
            val dark = isDark(store)
            LaunchedEffect(dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(style, style)
            }
            ReaderApp(store)
        }
    }

    override fun onStart() {
        super.onStart()
        (application as App).store.visits++
    }
}

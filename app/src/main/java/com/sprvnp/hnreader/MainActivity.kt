package com.sprvnp.hnreader

import android.app.Application
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import com.sprvnp.hnreader.data.Feed
import com.sprvnp.hnreader.data.FeedState
import com.sprvnp.hnreader.data.Store
import com.sprvnp.hnreader.ui.ReaderApp
import com.sprvnp.hnreader.ui.isDark

class App : Application() {
    lateinit var store: Store
        private set

    override fun onCreate() {
        super.onCreate()
        store = Store(this)
        store.feed(Feed.TOP).start()
    }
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
        holdUntilReady(store.feed(Feed.TOP))
    }

    private fun holdUntilReady(feed: FeedState) {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (feed.looking) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
    }

    override fun onStart() {
        super.onStart()
        (application as App).store.visits++
    }
}

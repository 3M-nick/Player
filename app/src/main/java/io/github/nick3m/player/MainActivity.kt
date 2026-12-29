package io.github.nick3m.player

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import io.github.nick3m.player.ui.Root
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Root(app) }
    }

    override fun onStart() {
        super.onStart()
        app.player.connect()
        lifecycleScope.launch { app.library.ensureLoaded() }
    }

    override fun onStop() {
        app.player.disconnect()
        super.onStop()
    }
}

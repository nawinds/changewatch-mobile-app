package ru.nawinds.changewatch

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

import androidx.compose.runtime.mutableStateOf

class MainActivity : ComponentActivity() {
    private val pushIntent = mutableStateOf<Intent?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pushIntent.value = intent
        setContent {
            AndroidWatchApp(pushIntent.value) {
                pushIntent.value = null
                intent.removeExtra("installationId")
                intent.removeExtra("monitorId")
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pushIntent.value = intent
    }
}

package com.example

import android.os.Bundle
import android.content.Intent
import androidx.compose.runtime.mutableLongStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.ui.CallBridgeScreen
import com.example.ui.theme.CallBridgeTheme

class MainActivity : ComponentActivity() {
    private val callbackEntry = mutableLongStateOf(0L)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_OPEN_CALLBACK) callbackEntry.longValue = android.os.SystemClock.elapsedRealtime()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.action == ACTION_OPEN_CALLBACK) callbackEntry.longValue = android.os.SystemClock.elapsedRealtime()
        enableEdgeToEdge()
        setContent {
            CallBridgeTheme {
                CallBridgeScreen(callbackEntry = callbackEntry.longValue)
            }
        }
    }
    companion object {
        const val ACTION_OPEN_CALLBACK = "com.example.callbridge.OPEN_CALLBACK"
    }
}

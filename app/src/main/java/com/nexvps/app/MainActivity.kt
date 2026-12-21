package com.nexvps.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.nexvps.app.ui.navigation.NexVpsApp
import com.nexvps.app.ui.theme.NexVpsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NexVpsTheme {
                NexVpsApp()
            }
        }
    }
}

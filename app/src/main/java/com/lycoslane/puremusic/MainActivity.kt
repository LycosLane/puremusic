package com.lycoslane.puremusic

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.lycoslane.puremusic.core.preferences.LocaleHelper
import com.lycoslane.puremusic.ui.PureMusicApp
import com.lycoslane.puremusic.ui.theme.PureMusicTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.applyLocale(newBase, LocaleHelper.LANG_ENGLISH))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PureMusicTheme {
                PureMusicApp()
            }
        }
    }
}

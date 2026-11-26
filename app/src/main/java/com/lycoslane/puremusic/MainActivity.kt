package com.lycoslane.puremusic

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.lycoslane.puremusic.core.preferences.AppPreferences
import com.lycoslane.puremusic.core.preferences.LocaleHelper
import com.lycoslane.puremusic.core.preferences.ThemeMode
import com.lycoslane.puremusic.ui.PureMusicApp
import com.lycoslane.puremusic.ui.theme.PureMusicTheme
import com.lycoslane.puremusic.ui.viewmodel.PureMusicViewModel

class MainActivity : ComponentActivity() {

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun attachBaseContext(newBase: Context) {
        val prefs = AppPreferences(newBase)
        super.attachBaseContext(LocaleHelper.applyLocale(newBase, prefs.settings.value.languageCode))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val app = application as PureMusicApplication
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return PureMusicViewModel(app.repository, app.preferences, app.playerController) as T
            }
        }
        val viewModel = ViewModelProvider(this, factory)[PureMusicViewModel::class.java]

        setContent {
            val settings by viewModel.settings.collectAsState()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            val accent = if (darkTheme) settings.darkAccent else settings.lightAccent

            PureMusicTheme(darkTheme = darkTheme, accent = accent) {
                PureMusicApp(
                    viewModel = viewModel,
                    onLanguageChanged = { recreate() }
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        (application as? PureMusicApplication)?.playerController?.persistCurrentState()
    }
}

package ru.nawinds.changewatch

import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

@Composable
internal actual fun rememberAppearanceStorage(): AppearanceStorage {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        val preferences = context.getSharedPreferences("changewatch_appearance", Context.MODE_PRIVATE)
        object : AppearanceStorage {
            override fun read(): String? = preferences.getString(themePreferenceKey, null)

            override fun write(value: String) {
                preferences.edit().putString(themePreferenceKey, value).apply()
            }
        }
    }
}

@Composable
internal actual fun PlatformSystemBars(dark: Boolean) {
    val window = LocalActivity.current?.window ?: return
    val view = LocalView.current
    SideEffect {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}

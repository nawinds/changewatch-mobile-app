package ru.nawinds.changewatch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSUserDefaults

@Composable
internal actual fun rememberAppearanceStorage(): AppearanceStorage = remember {
    val preferences = NSUserDefaults.standardUserDefaults
    object : AppearanceStorage {
        override fun read(): String? = preferences.stringForKey(themePreferenceKey)

        override fun write(value: String) {
            preferences.setObject(value, forKey = themePreferenceKey)
        }
    }
}

@Composable
internal actual fun PlatformSystemBars(dark: Boolean) {
    // SwiftUI applies the stored preference to the enclosing window.
}

package ru.nawinds.changewatch

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import ru.nawinds.changewatch.resources.Res
import ru.nawinds.changewatch.resources.theme_dark
import ru.nawinds.changewatch.resources.theme_light
import ru.nawinds.changewatch.resources.theme_system

internal enum class ThemeMode(val title: StringResource) {
    SYSTEM(Res.string.theme_system),
    LIGHT(Res.string.theme_light),
    DARK(Res.string.theme_dark),
}

internal interface AppearanceStorage {
    fun read(): String?
    fun write(value: String)
}

internal const val themePreferenceKey = "changewatch.theme"

@Composable
internal expect fun rememberAppearanceStorage(): AppearanceStorage

@Composable
internal expect fun PlatformSystemBars(dark: Boolean)

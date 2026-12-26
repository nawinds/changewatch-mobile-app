package ru.nawinds.changewatch

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.ComposeUIViewController
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import platform.UIKit.UIViewController

fun MainViewController(storage: SessionStorage): UIViewController = ComposeUIViewController {
    WatchApp(storage)
}

@Composable
internal actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // iOS uses the back button in the shared toolbar.
}

internal actual fun platformHttpClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin) {
    configure()
    engine {
        configureSession {
            waitsForConnectivity = false
        }
    }
}

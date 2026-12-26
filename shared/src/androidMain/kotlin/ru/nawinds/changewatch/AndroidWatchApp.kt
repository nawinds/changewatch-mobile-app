package ru.nawinds.changewatch

import android.content.Context
import android.content.Intent
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Composable
fun AndroidWatchApp(pushIntent: Intent? = null, consumePush: () -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    val storage = remember(context) { AndroidSessionStorage(context) }
    WatchApp(storage, newPushInstallationId = { UUID.randomUUID().toString() }) { model ->
        AndroidPushEffects(model, pushIntent, consumePush)
    }
}

@Composable
internal actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled, onBack)
}

internal class AndroidSessionStorage(private val context: Context) : SessionStorage {
    private val preferences = context.getSharedPreferences("changewatch_session", Context.MODE_PRIVATE)

    override fun read(): String? {
        val iv = preferences.getString("iv", null) ?: return null
        val encrypted = preferences.getString("session", null) ?: return null
        val secret = keyStore().getKey(alias, null) as? SecretKey ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)).decodeToString()
    }

    override fun write(value: String?): Boolean = runCatching {
        if (value == null) {
            val session = readPushSession()
            preferences.edit().clear().commit().also { cleared ->
                if (cleared) AndroidPush.sessionCleared(context, session)
            }
        } else {
            val secret = (keyStore().getKey(alias, null) as? SecretKey) ?: generateKey()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secret)
            val encrypted = cipher.doFinal(value.encodeToByteArray())
            preferences.edit()
                .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                .putString("session", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                .commit()
        }
    }.getOrDefault(false)

    internal fun readPushSession(): Session? = runCatching {
        read()?.let(::decodeSession)
    }.getOrNull()

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun generateKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build())
        generateKey()
    }

    private companion object {
        const val alias = "changewatch_session"
    }
}

internal actual fun platformHttpClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp) {
    configure()
    engine {
        config { retryOnConnectionFailure(false) }
    }
}

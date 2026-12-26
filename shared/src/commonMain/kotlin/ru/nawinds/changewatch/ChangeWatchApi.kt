package ru.nawinds.changewatch

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.accept
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.compose.resources.StringResource
import ru.nawinds.changewatch.resources.*

@Serializable
internal data class Account(val id: String, val name: String)

@Serializable
internal data class Credentials(val account: Account, val token: String, val expiresAt: String? = null)

internal const val apiEndpoint = "https://changewatch-api.nawinds.dev/api/v1"

@Serializable
internal data class Session(
    val credentials: Credentials,
    // Preserve the server binding in storage so tokens from old custom servers are never reused.
    val endpoint: String = apiEndpoint,
    val pushInstallationId: String? = null,
    val login: String? = null,
) {
    val canEnablePassword: Boolean get() = login == null && credentials.expiresAt == null
}

@Serializable
internal data class Source(
    val id: String,
    val spreadsheetId: String,
    val sheetId: Long,
    val intervalSeconds: Int,
    val nextCheckAt: String,
    val lastCheckedAt: String? = null,
    val lastError: String? = null,
)

@Serializable
internal enum class Rule(val title: StringResource) {
    ANY_CHANGE(Res.string.rule_any_change),
    VALUE_APPEARED(Res.string.rule_value_appeared),
    INCREASED(Res.string.rule_increased),
    DECREASED(Res.string.rule_decreased),
}

@Serializable
internal data class MonitorInput(
    val sourceId: String,
    val name: String,
    val rowKey: String,
    val rowValue: String,
    val columns: List<String>,
    val rule: Rule,
)

@Serializable
internal data class Monitor(
    val id: String,
    val sourceId: String,
    val name: String,
    val rowKey: String,
    val rowValue: String,
    val columns: List<String>,
    val rule: Rule,
    val active: Boolean,
    val initialized: Boolean,
    val values: Map<String, String?>,
    val lastError: String? = null,
) {
    val status: StringResource
        get() = when {
            !active -> Res.string.status_paused
            lastError != null -> Res.string.status_failed
            !initialized -> Res.string.status_pending
            else -> Res.string.status_active
        }
}

@Serializable
internal enum class ChangeType(val title: StringResource) {
    VALUE_APPEARED(Res.string.change_appeared),
    VALUE_REMOVED(Res.string.change_removed),
    VALUE_CHANGED(Res.string.change_changed),
}

@Serializable
internal data class Change(
    val id: String,
    val column: String,
    val oldValue: String?,
    val newValue: String?,
    val type: ChangeType,
    val matchesRule: Boolean,
    val detectedAt: String,
)

@Serializable
private data class Problem(val detail: String? = null)

internal class ApiFailure(val status: Int, val detail: String?) : Exception()
internal class InvalidResponse : Exception()

internal val apiJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal fun decodeSession(value: String, now: Instant = Clock.System.now()): Session? {
    val session = apiJson.decodeFromString<Session>(value)
    if (session.endpoint != apiEndpoint) return null
    val expiry = session.credentials.expiresAt ?: return session
    return session.takeIf { Instant.parseOrNull(expiry)?.let { it > now } == true }
}

internal expect fun platformHttpClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient
internal const val pageSize = 50

internal class ChangeWatchApi {
    private val http = platformHttpClient {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 8_000
            requestTimeoutMillis = 25_000
            socketTimeoutMillis = 30_000
        }
    }

    fun close() = http.close()

    suspend fun register(name: String, login: String, password: String): Credentials =
        decode(call("/accounts", HttpMethod.Post, body = passwordBody(login, password, name)))

    suspend fun login(login: String, password: String): Credentials =
        decode(call("/auth/login", HttpMethod.Post, body = passwordBody(login, password)))

    suspend fun enablePassword(session: Session, login: String, password: String) {
        send(session, "/me/password", HttpMethod.Put, passwordBody(login, password))
    }

    private fun passwordBody(login: String, password: String, name: String? = null) = buildJsonObject {
        name?.let { put("name", it) }
        put("login", login)
        put("password", password)
    }

    suspend fun monitors(session: Session, offset: Int): List<Monitor> =
        read(session, "/monitors?limit=$pageSize&offset=$offset")

    suspend fun monitor(session: Session, id: String): Monitor =
        read(session, "/monitors/$id")

    suspend fun source(session: Session, id: String): Source =
        read(session, "/sources/$id")

    suspend fun changes(session: Session, id: String, offset: Int, matched: Boolean): List<Change> =
        read(session, "/monitors/$id/changes?limit=$pageSize&offset=$offset&matchedOnly=$matched")

    suspend fun createSource(session: Session, link: SheetLink): Source =
        decode(send(session, "/sources", HttpMethod.Post, buildJsonObject {
            put("spreadsheetId", link.id)
            put("sheetId", link.gid)
        }))

    suspend fun createMonitor(session: Session, input: MonitorInput): Monitor =
        decode(send(session, "/monitors", HttpMethod.Post, apiJson.encodeToJsonElement(MonitorInput.serializer(), input)))

    suspend fun setActive(session: Session, id: String, active: Boolean): Monitor =
        decode(send(session, "/monitors/$id", HttpMethod.Patch, buildJsonObject { put("active", active) }))

    suspend fun delete(session: Session, id: String) {
        send(session, "/monitors/$id", HttpMethod.Delete)
    }

    suspend fun syncPushInstallation(session: Session, fid: String?) {
        val path = "/push/installations/${requireNotNull(session.pushInstallationId)}"
        if (fid == null) {
            send(session, path, HttpMethod.Delete)
        } else {
            send(session, path, HttpMethod.Put, buildJsonObject { put("firebaseInstallationId", fid) })
        }
    }

    private suspend inline fun <reified T> read(session: Session, path: String): T =
        decode(send(session, path, HttpMethod.Get))

    private suspend fun send(session: Session, path: String, method: HttpMethod, body: JsonElement? = null): String =
        call(path, method, session.credentials.token, body)

    private suspend fun call(
        path: String,
        verb: HttpMethod = HttpMethod.Get,
        token: String? = null,
        body: JsonElement? = null,
    ): String {
        val response = http.request(apiEndpoint + path) {
            method = verb
            accept(ContentType.Application.Json)
            if (token != null) bearerAuth(token)
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body.toString())
            }
        }
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) {
            val detail = runCatching { apiJson.decodeFromString<Problem>(text).detail }.getOrNull()
            throw ApiFailure(response.status.value, detail)
        }
        return text
    }

    private inline fun <reified T> decode(text: String): T = try {
        apiJson.decodeFromString<T>(text)
    } catch (_: SerializationException) {
        throw InvalidResponse()
    }
}

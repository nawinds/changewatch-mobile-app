package ru.nawinds.changewatch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import ru.nawinds.changewatch.resources.*

internal enum class Screen { LOGIN, MONITORS, CREATE, DETAIL, HISTORY, ACCOUNT, ENABLE_PASSWORD }

interface SessionStorage {
    fun read(): String?
    fun write(value: String?): Boolean
}

internal class WatchModel(
    private val storage: SessionStorage,
    private val newPushInstallationId: () -> String? = { null },
) : ViewModel() {
    private val api = ChangeWatchApi()
    var session by mutableStateOf(restoreSession())
        private set
    var registering by mutableStateOf(false)
    var draft by mutableStateOf(MonitorDraft())
    var screen by mutableStateOf(if (session == null) Screen.LOGIN else Screen.MONITORS)
        private set
    var fields by mutableStateOf<Map<Field, StringResource>>(emptyMap())
        private set
    var busy by mutableStateOf<UiMessage?>(null)
        private set
    var error by mutableStateOf<UiMessage?>(null)
        private set
    var notice by mutableStateOf<UiMessage?>(null)
        private set
    var retry by mutableStateOf<(() -> Unit)?>(null)
        private set

    var monitors by mutableStateOf<List<Monitor>?>(null)
        private set
    var monitor by mutableStateOf<Monitor?>(null)
        private set
    var source by mutableStateOf<Source?>(null)
        private set
    var changes by mutableStateOf<List<Change>?>(null)
        private set
    var moreMonitors by mutableStateOf(false)
        private set
    var moreChanges by mutableStateOf(false)
        private set
    var matched by mutableStateOf(false)
        private set

    private var selectedId: String? = null
    private var monitorOffset = 0
    private var changeOffset = 0
    private var createResponseLost = false

    init {
        if (session != null) refreshMonitors()
    }

    private fun restoreSession(): Session? = runCatching {
        storage.read()?.let(::decodeSession)
            ?.let { restored ->
                val installationId = if (restored.pushInstallationId == null) newPushInstallationId() else null
                if (installationId == null) restored else {
                    val updated = restored.copy(pushInstallationId = installationId)
                    if (storage.write(apiJson.encodeToString(Session.serializer(), updated))) updated else restored
                }
            }
    }.getOrNull()

    fun clearField(field: Field) {
        fields = fields - field
    }

    fun switchLoginMode() {
        if (busy != null) return
        registering = !registering
        fields = emptyMap()
        clearMessages()
    }

    fun signIn(name: String, login: String, password: String) {
        if (busy != null) return
        val create = registering
        val normalizedLogin = login.trim().lowercase()
        fields = passwordFormErrors(login, password, name.takeIf { create })
        if (fields.isNotEmpty()) return
        run(if (create) UiMessage(Res.string.message_creating_account) else UiMessage(Res.string.message_signing_in), mutation = create) {
            val credentials = if (create) api.register(name.trim(), normalizedLogin, password)
                else api.login(normalizedLogin, password)
            val newSession = Session(
                credentials = credentials, login = normalizedLogin, pushInstallationId = newPushInstallationId(),
            )
            val saved = saveSession(newSession)
            screen = Screen.MONITORS
            notice = when {
                !saved -> UiMessage(Res.string.message_session_not_saved)
                create -> UiMessage(Res.string.message_account_created)
                else -> null
            }
            loadMonitorPage(reset = true)
        }
    }

    fun openEnablePassword() {
        if (busy != null || session?.canEnablePassword != true) return
        fields = emptyMap()
        clearMessages()
        screen = Screen.ENABLE_PASSWORD
    }

    fun enablePassword(login: String, password: String) {
        val active = session?.takeIf(Session::canEnablePassword) ?: return
        if (busy != null) return
        val normalizedLogin = login.trim().lowercase()
        fields = passwordFormErrors(login, password)
        if (fields.isNotEmpty()) return
        run(UiMessage(Res.string.message_enabling_password)) {
            val alreadyConfigured = try {
                api.enablePassword(active, normalizedLogin, password)
                false
            } catch (failure: ApiFailure) {
                if (failure.status != 409) throw failure
                // The previous request may have succeeded before its response was lost.
                true
            }
            val credentials = try {
                api.login(normalizedLogin, password)
            } catch (failure: ApiFailure) {
                if (failure.status != 401) throw failure
                error = if (alreadyConfigured) UiMessage(Res.string.message_login_conflict)
                    else UiMessage(Res.string.message_password_enabled_login_failed)
                return@run
            }
            if (credentials.account.id != active.credentials.account.id) {
                error = UiMessage(Res.string.message_different_account)
                return@run
            }
            val saved = saveSession(active.copy(credentials = credentials, login = normalizedLogin))
            screen = Screen.ACCOUNT
            notice = if (saved) UiMessage(Res.string.message_password_enabled)
                else UiMessage(Res.string.message_password_enabled_session_not_saved)
        }
    }

    private fun saveSession(value: Session): Boolean {
        val saved = storage.write(apiJson.encodeToString(Session.serializer(), value))
        session = value
        return saved
    }

    fun signOut() {
        if (busy != null) return
        if (!storage.write(null)) {
            error = UiMessage(Res.string.message_sign_out_failed)
            return
        }
        resetSession()
    }

    private fun resetSession() {
        session = null
        monitors = null
        monitor = null
        source = null
        changes = null
        moreMonitors = false
        moreChanges = false
        draft = MonitorDraft()
        selectedId = null
        createResponseLost = false
        fields = emptyMap()
        registering = false
        screen = Screen.LOGIN
        clearMessages()
    }

    fun openList() {
        if (busy != null) return
        screen = Screen.MONITORS
        refreshMonitors()
    }

    fun refreshMonitors(reset: Boolean = true) {
        run(UiMessage(Res.string.message_loading_monitors), retryAction = { refreshMonitors(reset) }) {
            loadMonitorPage(reset)
        }
    }

    private suspend fun loadMonitorPage(reset: Boolean) {
        val offset = if (reset) 0 else monitorOffset
        val page = api.monitors(requireNotNull(session), offset)
        monitorOffset = offset + page.size
        moreMonitors = page.size == pageSize && monitorOffset <= 1_000_000
        monitors = (if (reset) page else monitors.orEmpty() + page).distinctBy(Monitor::id)
    }

    fun openAccount() {
        if (busy != null) return
        clearMessages()
        screen = Screen.ACCOUNT
    }

    fun openCreate() {
        if (busy != null) return
        clearMessages()
        fields = emptyMap()
        screen = Screen.CREATE
        if (createResponseLost) error = unknownCreate
    }

    fun createMonitor(confirmed: Boolean = false) {
        if (busy != null || (createResponseLost && !confirmed)) return
        fields = draft.errors()
        val link = sheetLink(draft.link)
        if (fields.isNotEmpty() || link == null) return
        run(UiMessage(Res.string.message_creating_monitor), mutation = true) {
            val activeSession = requireNotNull(session)
            val createdSource = api.createSource(activeSession, link)
            val created = try {
                api.createMonitor(activeSession, draft.request(createdSource.id))
            } catch (failure: Exception) {
                if (failure !is CancellationException && (failure !is ApiFailure || failure.status >= 500)) {
                    createResponseLost = true
                }
                throw failure
            }
            draft = MonitorDraft()
            createResponseLost = false
            selectedId = created.id
            monitor = created
            source = createdSource
            screen = Screen.DETAIL
            notice = UiMessage(Res.string.message_monitor_created)
            loadDetail()
        }
    }

    val needsCreateConfirmation: Boolean get() = createResponseLost

    fun openMonitor(id: String) {
        if (busy != null) return
        selectedId = id
        monitor = null
        source = null
        screen = Screen.DETAIL
        refreshDetail()
    }

    fun refreshDetail() {
        run(UiMessage(Res.string.message_refreshing_monitor), retryAction = ::refreshDetail) { loadDetail() }
    }

    private suspend fun loadDetail() {
        val activeSession = requireNotNull(session)
        val item = api.monitor(activeSession, requireNotNull(selectedId))
        monitor = item
        source = api.source(activeSession, item.sourceId)
    }

    fun setActive(active: Boolean) {
        val id = selectedId ?: return
        run(if (active) UiMessage(Res.string.message_resuming_monitor) else UiMessage(Res.string.message_pausing_monitor), mutation = true) {
            monitor = api.setActive(requireNotNull(session), id, active)
            notice = if (active) UiMessage(Res.string.message_monitor_resumed) else UiMessage(Res.string.message_monitor_paused)
            loadDetail()
        }
    }

    fun deleteMonitor() {
        val id = selectedId ?: return
        run(UiMessage(Res.string.message_deleting_monitor), mutation = true) {
            api.delete(requireNotNull(session), id)
            selectedId = null
            monitor = null
            source = null
            monitors = monitors?.filterNot { it.id == id }
            screen = Screen.MONITORS
            notice = UiMessage(Res.string.message_monitor_deleted)
            loadMonitorPage(reset = true)
        }
    }

    fun openPushHistory(monitorId: String) {
        if (session == null || busy != null) return
        selectedId = monitorId
        monitor = null
        source = null
        openHistory(onlyMatched = true)
    }

    fun openHistory(onlyMatched: Boolean = false) {
        if (busy != null) return
        matched = onlyMatched
        changes = null
        moreChanges = false
        screen = Screen.HISTORY
        refreshHistory()
    }

    fun filterHistory(onlyMatched: Boolean) {
        if (busy != null || matched == onlyMatched) return
        matched = onlyMatched
        changes = null
        moreChanges = false
        refreshHistory()
    }

    fun refreshHistory(reset: Boolean = true) {
        val id = selectedId ?: return
        run(UiMessage(Res.string.message_loading_history), retryAction = { refreshHistory(reset) }) {
            val offset = if (reset) 0 else changeOffset
            if (monitor == null) loadDetail()
            val page = api.changes(requireNotNull(session), id, offset, matched)
            changeOffset = offset + page.size
            moreChanges = page.size == pageSize && changeOffset <= 1_000_000
            changes = (if (reset) page else changes.orEmpty() + page).distinctBy(Change::id)
        }
    }

    fun back() {
        if (busy != null) return
        when (screen) {
            Screen.HISTORY -> {
                screen = Screen.DETAIL
                refreshDetail()
            }
            Screen.ENABLE_PASSWORD -> openAccount()
            Screen.DETAIL, Screen.CREATE, Screen.ACCOUNT -> openList()
            Screen.LOGIN, Screen.MONITORS -> Unit
        }
    }

    private fun clearMessages() {
        error = null
        notice = null
        retry = null
    }

    private fun run(
        label: UiMessage,
        mutation: Boolean = false,
        retryAction: (() -> Unit)? = null,
        block: suspend () -> Unit,
    ) {
        if (busy != null) return
        clearMessages()
        busy = label
        viewModelScope.launch {
            try {
                block()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (failure is ApiFailure && failure.status == 401 && session != null) {
                    val cleared = storage.write(null)
                    resetSession()
                    error = if (cleared) UiMessage(Res.string.message_session_expired)
                    else UiMessage(Res.string.message_session_expired_clear_failed)
                } else {
                    val confirmed = notice != null
                    error = when {
                        screen == Screen.CREATE && createResponseLost -> unknownCreate
                        confirmed -> UiMessage(Res.string.message_action_saved_refresh_failed)
                        else -> messageFor(failure, mutation)
                    }
                    retry = when {
                        confirmed && screen == Screen.DETAIL -> ::refreshDetail
                        confirmed && screen == Screen.MONITORS -> { { refreshMonitors() } }
                        else -> retryAction
                    }
                }
            } finally {
                busy = null
            }
        }
    }

    private fun messageFor(failure: Exception, mutation: Boolean): UiMessage {
        if (failure is ApiFailure) {
            if (screen == Screen.LOGIN || screen == Screen.ENABLE_PASSWORD) {
                when (failure.status) {
                    400 -> return UiMessage(Res.string.message_check_login)
                    401 -> return UiMessage(Res.string.message_invalid_credentials)
                    409 -> return UiMessage(Res.string.message_login_taken)
                    429, 503 -> return UiMessage(Res.string.message_login_busy)
                }
            }
            val detail = failure.detail?.take(250)?.trim()?.takeIf(String::isNotEmpty)
            return when (failure.status) {
                400 -> UiMessage(Res.string.message_bad_request).withDetail(detail)
                401 -> UiMessage(Res.string.message_sign_in_again)
                403 -> UiMessage(Res.string.message_forbidden)
                404 -> if (screen == Screen.LOGIN || screen == Screen.ENABLE_PASSWORD) UiMessage(Res.string.message_sign_in_unavailable)
                    else UiMessage(Res.string.message_missing_record)
                409 -> UiMessage(Res.string.message_conflict).withDetail(detail)
                502 -> UiMessage(Res.string.message_upstream_unavailable).withDetail(detail)
                else -> if (mutation) UiMessage(Res.string.message_mutation_unconfirmed)
                    else UiMessage(Res.string.message_server_unavailable)
            }
        }
        val explanation = when (failure) {
            is HttpRequestTimeoutException, is ConnectTimeoutException -> UiMessage(Res.string.message_timeout)
            is InvalidResponse -> UiMessage(Res.string.message_invalid_response)
            else -> UiMessage(Res.string.message_offline)
        }
        return if (mutation) UiMessage(Res.string.message_check_mutation_result, explanation) else explanation
    }

    override fun onCleared() {
        api.close()
    }

    private companion object {
        val unknownCreate = UiMessage(Res.string.message_create_unconfirmed)
    }
}

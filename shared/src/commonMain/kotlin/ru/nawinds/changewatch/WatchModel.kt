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
    var fields by mutableStateOf<Map<Field, String>>(emptyMap())
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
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
        run(if (create) "Создаём аккаунт…" else "Входим…", mutation = create) {
            val credentials = if (create) api.register(name.trim(), normalizedLogin, password)
                else api.login(normalizedLogin, password)
            val newSession = Session(
                credentials = credentials, login = normalizedLogin, pushInstallationId = newPushInstallationId(),
            )
            val saved = saveSession(newSession)
            screen = Screen.MONITORS
            notice = when {
                !saved -> "Вход выполнен, но устройство не смогло сохранить сессию. При следующем запуске войдите снова."
                create -> "Аккаунт создан."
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
        run("Подключаем вход по паролю…") {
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
                error = if (alreadyConfigured) "Этот логин уже занят или вход по паролю уже подключён. Проверьте логин и пароль."
                    else "Пароль подключён, но войти не удалось. Попробуйте ещё раз."
                return@run
            }
            if (credentials.account.id != active.credentials.account.id) {
                error = "Этот логин принадлежит другому аккаунту."
                return@run
            }
            val saved = saveSession(active.copy(credentials = credentials, login = normalizedLogin))
            screen = Screen.ACCOUNT
            notice = if (saved) "Вход по логину и паролю подключён."
                else "Пароль подключён, но сессия не сохранилась на устройстве. После перезапуска войдите с паролем."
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
            error = "Не удалось удалить данные входа с устройства. Повторите выход."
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
        run("Загружаем мониторы…", retryAction = { refreshMonitors(reset) }) {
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
        run("Создаём монитор…", mutation = true) {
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
            notice = "Монитор создан."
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
        run("Обновляем монитор…", retryAction = ::refreshDetail) { loadDetail() }
    }

    private suspend fun loadDetail() {
        val activeSession = requireNotNull(session)
        val item = api.monitor(activeSession, requireNotNull(selectedId))
        monitor = item
        source = api.source(activeSession, item.sourceId)
    }

    fun setActive(active: Boolean) {
        val id = selectedId ?: return
        run(if (active) "Возобновляем наблюдение…" else "Ставим на паузу…", mutation = true) {
            monitor = api.setActive(requireNotNull(session), id, active)
            notice = if (active) "Наблюдение возобновлено." else "Монитор на паузе."
            loadDetail()
        }
    }

    fun deleteMonitor() {
        val id = selectedId ?: return
        run("Удаляем монитор…", mutation = true) {
            api.delete(requireNotNull(session), id)
            selectedId = null
            monitor = null
            source = null
            monitors = monitors?.filterNot { it.id == id }
            screen = Screen.MONITORS
            notice = "Монитор и его история удалены."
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
        run("Загружаем историю…", retryAction = { refreshHistory(reset) }) {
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
        label: String,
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
                    error = if (cleared) "Сессия истекла. Войдите снова."
                    else "Сессия истекла. Не удалось удалить старые данные входа с устройства."
                } else {
                    val confirmed = notice != null
                    error = when {
                        screen == Screen.CREATE && createResponseLost -> unknownCreate
                        confirmed -> "Действие сохранено. Не удалось обновить экран. Нажмите «Обновить»."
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

    private fun messageFor(failure: Exception, mutation: Boolean): String {
        if (failure is ApiFailure) {
            if (screen == Screen.LOGIN || screen == Screen.ENABLE_PASSWORD) {
                when (failure.status) {
                    400 -> return "Проверьте логин и пароль."
                    401 -> return "Неверный логин или пароль."
                    409 -> return "Этот логин уже занят."
                    429, 503 -> return "Сервис входа загружен. Попробуйте чуть позже."
                }
            }
            val detail = failure.detail?.take(250)?.trim()?.takeIf(String::isNotEmpty)
            return when (failure.status) {
                400 -> "Сервер отклонил данные. Проверьте поля и попробуйте снова." + detail.orEmptyWithSpace()
                401 -> "Войдите снова."
                403 -> "У этого аккаунта нет доступа."
                404 -> if (screen == Screen.LOGIN || screen == Screen.ENABLE_PASSWORD) "Сервис входа временно недоступен. Попробуйте позже."
                    else "Запись недоступна. Вернитесь к списку и обновите его."
                409 -> "Действие сейчас недоступно. Обновите данные и попробуйте позже." + detail.orEmptyWithSpace()
                502 -> "Внешний сервис недоступен. Проверьте, что таблица открыта по ссылке, и повторите позже." + detail.orEmptyWithSpace()
                else -> if (mutation) "Сервер не подтвердил действие. Проверьте результат перед повтором."
                    else "Сервер временно недоступен. Повторите загрузку позже."
            }
        }
        val explanation = when (failure) {
            is HttpRequestTimeoutException, is ConnectTimeoutException -> "Сервер не ответил вовремя."
            is InvalidResponse -> "Сервер вернул неожиданный ответ. Попробуйте позже."
            else -> "Нет связи с сервером. Проверьте подключение к интернету."
        }
        return if (mutation) "$explanation Проверьте результат перед повтором." else explanation
    }

    override fun onCleared() {
        api.close()
    }

    private companion object {
        const val unknownCreate = "Сервер не подтвердил создание. Проверьте список мониторов перед следующей попыткой."
    }
}

private fun String?.orEmptyWithSpace(): String = if (this == null) "" else " $this"

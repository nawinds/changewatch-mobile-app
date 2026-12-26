package ru.nawinds.changewatch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.datetime.TimeZone

@Composable
internal fun WatchApp(
    storage: SessionStorage,
    newPushInstallationId: () -> String? = { null },
    platformEffects: @Composable BoxScope.(WatchModel) -> Unit = {},
) {
    val model: WatchModel = viewModel { WatchModel(storage, newPushInstallationId) }
    PlatformBackHandler(
        enabled = model.screen in setOf(Screen.CREATE, Screen.DETAIL, Screen.HISTORY, Screen.ACCOUNT, Screen.ENABLE_PASSWORD),
        onBack = model::back,
    )
    WatchTheme {
        Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    AppBar(model)
                    AnimatedVisibility(model.busy != null) {
                        Column {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                model.busy.orEmpty(),
                                Modifier.padding(horizontal = 24.dp, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    key(model.screen) {
                        if (model.screen == Screen.LOGIN) LoginScreen(model) else SignedInScreen(model)
                    }
                }
                platformEffects(model)
            }
        }
    }
}

@Composable
internal expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

@Composable
private fun AppBar(model: WatchModel) {
    val root = model.screen == Screen.LOGIN || model.screen == Screen.MONITORS
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (root) {
                BrandMark()
                Text("ChangeWatch", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (model.screen == Screen.MONITORS) {
                    ToolbarButton(Glyph.Account, "Аккаунт", model.busy == null, model::openAccount)
                }
            } else {
                TextButton(
                    onClick = model::back,
                    enabled = model.busy == null,
                    contentPadding = PaddingValues(end = 14.dp),
                ) {
                    WatchGlyph(Glyph.Back, LocalContentColor.current)
                    Spacer(Modifier.width(7.dp))
                    Text("Назад")
                }
            }
        }
        GroupDivider()
    }
}

@Composable
private fun ToolbarButton(glyph: Glyph, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(48.dp).semantics { contentDescription = label },
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
    ) {
        WatchGlyph(glyph, LocalContentColor.current)
    }
}

@Composable
private fun LoginScreen(model: WatchModel) {
    val registering = model.registering
    ScreenBody(model, maxWidth = 480.dp) {
        item {
            Heading(
                if (registering) "Создать аккаунт" else "Вход",
                if (registering) "Следите за изменениями в Google Таблицах." else null,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
        item {
            key(registering) {
                PasswordForm(
                    model,
                    label = if (registering) "Создать аккаунт" else "Войти",
                    showName = registering,
                    showRequirements = registering,
                    onSubmit = model::signIn,
                )
            }
        }
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TextButton(model::switchLoginMode, enabled = model.busy == null) {
                    Text(if (registering) "Уже есть аккаунт" else "Создать аккаунт")
                }
            }
        }
    }
}

@Composable
private fun EnablePasswordScreen(model: WatchModel) {
    ScreenBody(model, maxWidth = 480.dp) {
        item { Heading("Подключить пароль", "Используйте логин и пароль для входа в этот аккаунт на другом устройстве.") }
        item {
            PasswordForm(
                model, label = "Подключить пароль", showRequirements = true,
                onSubmit = { _, login, password -> model.enablePassword(login, password) },
            )
        }
    }
}

@Composable
private fun PasswordForm(
    model: WatchModel,
    label: String,
    showRequirements: Boolean,
    showName: Boolean = false,
    onSubmit: (name: String, login: String, password: String) -> Unit,
) {
    val focus = LocalFocusManager.current
    val enabled = model.busy == null
    var name by remember { mutableStateOf("") }
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    val submit = {
        focus.clearFocus()
        onSubmit(name, login, password)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (showName) {
            Input(name, "Имя", model.fields[Field.ACCOUNT_NAME], enabled) {
                name = it
                model.clearField(Field.ACCOUNT_NAME)
            }
        }
        Input(
            login, "Логин", model.fields[Field.LOGIN], enabled,
            keyboard = KeyboardType.Ascii,
            leading = Glyph.Account,
            autoCorrect = false,
        ) {
            login = it
            model.clearField(Field.LOGIN)
        }
        Input(
            password, "Пароль", model.fields[Field.PASSWORD], enabled,
            keyboard = KeyboardType.Password,
            secret = !showPassword,
            description = if (showRequirements) "От 15 до 128 символов." else null,
            leading = Glyph.Key,
            onDone = submit,
            trailing = {
                TextButton({ showPassword = !showPassword }, enabled = enabled) {
                    Text(if (showPassword) "Скрыть" else "Показать")
                }
            },
        ) {
            password = it
            model.clearField(Field.PASSWORD)
        }
        Action(label, enabled, submit)
    }
}

@Composable
private fun SignedInScreen(model: WatchModel) {
    when (model.screen) {
        Screen.MONITORS -> MonitorList(model)
        Screen.CREATE -> CreateScreen(model)
        Screen.DETAIL -> DetailScreen(model)
        Screen.HISTORY -> HistoryScreen(model)
        Screen.ACCOUNT -> AccountScreen(model)
        Screen.ENABLE_PASSWORD -> EnablePasswordScreen(model)
        Screen.LOGIN -> Unit
    }
}

@Composable
private fun MonitorList(model: WatchModel) {
    val enabled = model.busy == null
    val empty = model.monitors?.isEmpty() == true
    ScreenBody(model, itemSpacing = 0.dp) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Heading("Мои мониторы", modifier = Modifier.weight(1f))
                ToolbarButton(Glyph.Refresh, "Обновить список", enabled) { model.refreshMonitors() }
            }
        }
        if (empty) {
            item {
                GroupDivider()
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    WatchGlyph(Glyph.Table, MaterialTheme.colorScheme.primary)
                    Text("Мониторов пока нет", style = MaterialTheme.typography.titleLarge)
                    Muted("Добавьте публичную таблицу и выберите, какие ячейки отслеживать.")
                }
            }
        }
        item {
            Box(Modifier.padding(bottom = 20.dp)) {
                Action(
                    "Добавить монитор", enabled, model::openCreate,
                    glyph = Glyph.Add, modifier = Modifier,
                )
            }
        }
        items(model.monitors.orEmpty(), key = Monitor::id) { monitor ->
            GroupDivider()
            Row(
                Modifier.fillMaxWidth()
                    .clickable(enabled = enabled, onClick = { model.openMonitor(monitor.id) })
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlyphTile(Glyph.Table)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(monitor.name, style = MaterialTheme.typography.titleLarge, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                    Text(monitor.rowValue, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    MonitorStatus(monitor)
                }
                WatchGlyph(Glyph.Forward, MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (model.monitors?.isNotEmpty() == true) {
            item { GroupDivider() }
        }
        if (model.moreMonitors) {
            item { MoreButton(enabled) { model.refreshMonitors(reset = false) } }
        }
    }
}

@Composable
private fun CreateScreen(model: WatchModel) {
    val enabled = model.busy == null
    val draft = model.draft
    val focus = LocalFocusManager.current
    var confirm by remember { mutableStateOf(false) }
    val invalidSection = when {
        Field.LINK in model.fields || Field.NAME in model.fields -> 0
        Field.ROW_KEY in model.fields || Field.ROW_VALUE in model.fields -> 1
        Field.COLUMNS in model.fields -> 2
        else -> null
    }
    val listState = rememberLazyListState()
    LaunchedEffect(invalidSection) {
        if (invalidSection != null) {
            val banners = listOf(model.error, model.notice).count { it != null }
            val recovery = if (model.needsCreateConfirmation) 1 else 0
            listState.animateScrollToItem(1 + banners + recovery + invalidSection)
        }
    }
    ScreenBody(model, listState) {
        item { Heading("Новый монитор") }
        if (model.needsCreateConfirmation) {
            item {
                OutlinedButton(model::openList, Modifier.fillMaxWidth(), enabled = enabled) {
                    Text("Проверить список мониторов")
                }
            }
        }
        item {
            Section {
                SectionTitle("Таблица", Glyph.Table)
                DraftInput(model, draft.name, "Название монитора", Field.NAME) { copy(name = it) }
                DraftInput(model, draft.link, "Ссылка на Google Таблицу", Field.LINK,
                    keyboard = KeyboardType.Uri, description = "Откройте доступ по ссылке и скопируйте адрес нужной вкладки.") { copy(link = it) }
            }
        }
        item {
            Section {
                SectionTitle("Строка", Glyph.Row)
                DraftInput(model, draft.rowKey, "Ключевой столбец", Field.ROW_KEY,
                    description = "Заголовок из первой строки, например «Студент».") { copy(rowKey = it) }
                DraftInput(model, draft.rowValue, "Значение в ключевом столбце", Field.ROW_VALUE,
                    description = "Значение, по которому находится одна строка.") { copy(rowValue = it) }
            }
        }
        item {
            Section {
                SectionTitle("Условия наблюдения", Glyph.Rule)
                DraftInput(model, draft.columns, "Заголовки столбцов", Field.COLUMNS, multiline = true,
                    description = "Каждый заголовок на отдельной строке.") { copy(columns = it) }
                Text("Правило изменения", style = MaterialTheme.typography.titleMedium)
                Column(Modifier.selectableGroup()) {
                    Rule.entries.forEach { rule ->
                        val selected = draft.rule == rule
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(
                                    selected, enabled = enabled, role = Role.RadioButton,
                                    onClick = { model.draft = draft.copy(rule = rule) },
                                )
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected, onClick = null, enabled = enabled)
                            Text(rule.title, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        item {
            Action("Создать монитор", enabled, {
                focus.clearFocus()
                if (model.needsCreateConfirmation) confirm = true else model.createMonitor()
            }, Glyph.Add)
        }
    }
    if (confirm) {
        ConfirmDialog(
            "Повторить создание?",
            "Проверьте список мониторов. Если предыдущая попытка уже сохранила монитор, повтор может создать ещё один.",
            "Создать монитор", { confirm = false },
        ) { confirm = false; model.createMonitor(confirmed = true) }
    }
}

@Composable
private fun DetailScreen(model: WatchModel) {
    val monitor = model.monitor
    val source = model.source
    val enabled = model.busy == null
    val uriHandler = LocalUriHandler.current
    var confirmDelete by remember { mutableStateOf(false) }
    var linkError by remember { mutableStateOf(false) }
    val zone = TimeZone.currentSystemDefault()

    ScreenBody(model) {
        item {
            if (monitor == null) Heading("Монитор")
            else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Heading(monitor.name)
                MonitorStatus(monitor)
                IconLabel(Glyph.Row, "${monitor.rowKey} · ${monitor.rowValue}")
            }
        }
        if (monitor != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Последние значения", Glyph.Table, Modifier.weight(1f))
                        ToolbarButton(Glyph.Refresh, "Обновить монитор", enabled, model::refreshDetail)
                    }
                    val checkError = monitor.lastError ?: source?.lastError
                    if (checkError != null) InlineError(checkError)
                    if (monitor.initialized) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                monitor.columns.forEachIndexed { index, column ->
                                    if (index > 0) GroupDivider()
                                    ValueRow(column, monitor.values[column] ?: "Нет значения")
                                }
                            }
                        }
                    } else {
                        Muted("Значения появятся после первой успешной проверки.")
                    }

                    WatchActionRow("История изменений", Glyph.Clock, enabled, { model.openHistory() })
                }
            }
            item {
                Section {
                    SectionTitle("Наблюдение", Glyph.Rule)
                    InfoRow("Правило", monitor.rule.title)
                    if (source != null) {
                        InfoRow("Интервал проверок", displayInterval(source.intervalSeconds))
                        InfoRow("Последняя проверка", source.lastCheckedAt?.let { displayTime(it, zone) } ?: "Ещё не было")
                        if (monitor.active) {
                            InfoRow("Следующая не раньше", displayTime(source.nextCheckAt, zone))
                        }
                        WatchActionRow("Открыть таблицу", Glyph.Link, enabled, {
                            linkError = runCatching {
                                uriHandler.openUri("https://docs.google.com/spreadsheets/d/${source.spreadsheetId}/edit#gid=${source.sheetId}")
                            }.isFailure
                        })
                        if (linkError) InlineError("Не удалось открыть таблицу.")
                    }
                }
            }
            item {
                Section {
                    WatchActionRow(
                        if (monitor.active) "Поставить на паузу" else "Возобновить наблюдение",
                        if (monitor.active) Glyph.Pause else Glyph.Play,
                        enabled,
                        { model.setActive(!monitor.active) },
                    )
                    WatchActionRow(
                        "Удалить монитор", Glyph.Trash, enabled, { confirmDelete = true }, destructive = true,
                    )
                }
            }
        }
    }
    if (confirmDelete && monitor != null) {
        ConfirmDialog(
            "Удалить монитор?", "«${monitor.name}» и его история будут удалены с сервера.",
            "Удалить", { confirmDelete = false },
        ) { confirmDelete = false; model.deleteMonitor() }
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(value, Modifier.weight(1.15f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
    }
}

@Composable
private fun HistoryScreen(model: WatchModel) {
    val enabled = model.busy == null
    val zone = TimeZone.currentSystemDefault()
    ScreenBody(model, itemSpacing = 14.dp) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Heading("История изменений", model.monitor?.name, Modifier.weight(1f))
                ToolbarButton(Glyph.Refresh, "Обновить историю", enabled) { model.refreshHistory() }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(model.matched, enabled = enabled, role = Role.Switch, onValueChange = model::filterHistory)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WatchGlyph(Glyph.Filter, MaterialTheme.colorScheme.primary)
                Text("Только по правилу", Modifier.weight(1f))
                Switch(model.matched, onCheckedChange = null, enabled = enabled)
            }
        }
        if (model.changes?.isEmpty() == true) {
            item {
                Section {
                    SectionTitle(if (model.matched) "Нет совпадений" else "Изменений пока нет", Glyph.Clock)
                    Muted(if (model.matched) "Снимите фильтр, чтобы увидеть все изменения."
                    else "Изменения появятся здесь после проверки таблицы.")
                }
            }
        }
        items(model.changes.orEmpty(), key = Change::id) { change ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconLabel(Glyph.Calendar, displayTime(change.detectedAt, zone))
                    Text(change.column, style = MaterialTheme.typography.titleLarge)
                    Muted(change.type.title)
                    GroupDivider()
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        HistoryValue("Было", change.oldValue, Modifier.weight(1f))
                        WatchGlyph(Glyph.Forward, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.align(Alignment.CenterVertically))
                        HistoryValue("Стало", change.newValue, Modifier.weight(1f), current = true)
                    }
                    if (change.matchesRule) Status("По правилу", positive = true)
                }
            }
        }
        if (model.moreChanges) {
            item { MoreButton(enabled) { model.refreshHistory(reset = false) } }
        }
    }
}

@Composable
private fun AccountScreen(model: WatchModel) {
    val session = model.session ?: return
    val enabled = model.busy == null
    var confirm by remember { mutableStateOf(false) }
    ScreenBody(model) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Heading("Аккаунт")
                IconLabel(Glyph.Account, session.credentials.account.name)
                session.login?.let { IconLabel(Glyph.Key, it) }
            }
        }
        if (session.canEnablePassword) {
            item {
                Section {
                    SectionTitle("Вход в аккаунт", Glyph.Key)
                    Muted("Подключите пароль, чтобы сохранить доступ к своим мониторам после выхода.")
                    WatchActionRow("Подключить пароль", Glyph.Forward, enabled, model::openEnablePassword)
                }
            }
        }
        item {
            Section {
                DonationAction(session, enabled)
                WatchActionRow("Выйти из аккаунта", Glyph.Exit, enabled, { confirm = true })
            }
        }
    }
    if (confirm) {
        ConfirmDialog(
            "Выйти из аккаунта?",
            if (session.canEnablePassword) "Чтобы снова войти в этот аккаунт, сначала подключите пароль."
            else "Чтобы вернуться, введите свой логин и пароль.",
            "Выйти", { confirm = false },
        ) { confirm = false; model.signOut() }
    }
}

@Composable
private fun ScreenBody(
    model: WatchModel,
    state: LazyListState = rememberLazyListState(),
    maxWidth: Dp = 680.dp,
    itemSpacing: Dp = 20.dp,
    content: LazyListScope.() -> Unit,
) {
    LaunchedEffect(model.error, model.notice) {
        if (model.error != null || model.notice != null) state.animateScrollToItem(0)
    }
    LazyColumn(
        state = state,
        modifier = Modifier.widthIn(max = maxWidth).fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(itemSpacing),
    ) {
        model.error?.let { error ->
            item {
                InlineError(error, if (model.busy == null) model.retry else null)
            }
        }
        model.notice?.let { notice ->
            item {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WatchGlyph(Glyph.Check, LocalContentColor.current)
                        Text(notice)
                    }
                }
            }
        }
        content()
    }
}

@Composable
private fun Heading(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
        subtitle?.let { Muted(it) }
    }
}

@Composable
private fun Section(body: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GroupDivider()
        Column(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = body,
        )
    }
}

@Composable
private fun SectionTitle(title: String, glyph: Glyph, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        WatchGlyph(glyph, MaterialTheme.colorScheme.primary)
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun IconLabel(glyph: Glyph, label: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        WatchGlyph(glyph, color, Modifier.size(17.dp))
        Text(label, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun HistoryValue(label: String, value: String?, modifier: Modifier, current: Boolean = false) {
    val palette = MaterialTheme.colorScheme
    Column(modifier.padding(vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = palette.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(
            value ?: "Нет значения",
            color = if (current) palette.primary else palette.onSurfaceVariant,
            style = if (current) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun MonitorStatus(monitor: Monitor) {
    Status(monitor.status, positive = monitor.active && monitor.initialized && monitor.lastError == null,
        error = monitor.active && monitor.lastError != null)
}

@Composable
private fun Status(text: String, positive: Boolean = false, error: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val foreground = when {
        error -> scheme.error
        positive -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).background(foreground, CircleShape))
        Text(text, color = foreground, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun MoreButton(enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick, enabled = enabled) {
        Text("Показать ещё")
    }
}

@Composable
private fun InlineError(text: String, retry: (() -> Unit)? = null) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Text(text)
            if (retry != null) TextButton(retry) { Text("Повторить загрузку") }
        }
    }
}

@Composable
private fun DraftInput(
    model: WatchModel,
    value: String,
    label: String,
    field: Field,
    keyboard: KeyboardType = KeyboardType.Text,
    description: String? = null,
    multiline: Boolean = false,
    update: MonitorDraft.(String) -> MonitorDraft,
) {
    Input(value, label, model.fields[field], model.busy == null, keyboard, description, multiline) {
        model.draft = model.draft.update(it)
        model.clearField(field)
    }
}

@Composable
private fun Input(
    value: String,
    label: String,
    error: String?,
    enabled: Boolean,
    keyboard: KeyboardType = KeyboardType.Text,
    description: String? = null,
    multiline: Boolean = false,
    secret: Boolean = false,
    onDone: (() -> Unit)? = null,
    leading: Glyph? = null,
    trailing: (@Composable () -> Unit)? = null,
    autoCorrect: Boolean = true,
    onChange: (String) -> Unit,
) {
    val support = error ?: description
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        leadingIcon = leading?.let { icon -> { WatchGlyph(icon, LocalContentColor.current) } },
        trailingIcon = trailing,
        isError = error != null,
        supportingText = support?.let { message -> { Text(message) } },
        singleLine = !multiline,
        minLines = if (multiline) 3 else 1,
        maxLines = if (multiline) 6 else 1,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else keyboard,
            autoCorrectEnabled = autoCorrect && !secret && keyboard != KeyboardType.Password,
            imeAction = if (onDone == null) ImeAction.Default else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = onDone?.let { submit -> { submit() } }),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
    )
}

@Composable
private fun Action(
    label: String,
    enabled: Boolean,
    action: () -> Unit,
    glyph: Glyph? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    Button(
        action, modifier.heightIn(min = 50.dp), enabled = enabled,
        shape = MaterialTheme.shapes.medium,
    ) {
        if (glyph != null) {
            WatchGlyph(glyph, LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
        }
        Text(label)
    }
}

@Composable
private fun ConfirmDialog(
    title: String, text: String, label: String, dismiss: () -> Unit, confirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(confirm) { Text(label) } },
        dismissButton = { TextButton(dismiss) { Text("Отмена") } },
    )
}

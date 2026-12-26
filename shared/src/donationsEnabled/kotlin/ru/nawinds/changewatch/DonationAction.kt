package ru.nawinds.changewatch

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Composable
internal fun DonationAction(session: Session, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    WatchActionRow("Поддержать проект", Glyph.Heart, enabled, { open = true })
    if (open) DonationDialog(session.credentials.token) { open = false }
}

@OptIn(ExperimentalUuidApi::class)
@Composable
private fun DonationDialog(token: String, onClose: () -> Unit) {
    val api = remember { DonationApi(token) }
    DisposableEffect(api) { onDispose { api.close() } }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var loading by remember { mutableStateOf(true) }
    var available by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf<DonationAttempt?>(null) }
    var id by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var month by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var cvv by remember { mutableStateOf("") }
    var validate by remember { mutableStateOf(false) }
    var retryLocked by remember { mutableStateOf(false) }
    val kopecks = donationKopecks(amount)
    val expiryMonth = month.toIntOrNull()?.takeIf { it in 1..12 }
    val expiryYear = year.toIntOrNull()?.takeIf { it in 2000..9999 }
    val done = attempt?.status?.let { it != DonationStatus.PENDING } == true

    fun clearCard() {
        number = ""
        month = ""
        year = ""
        cvv = ""
    }

    fun apply(state: DonationState) {
        available = state.available
        val current = state.attempt
        if (current != null) {
            if (id != null && id != current.id) clearCard()
            attempt = current
            id = current.id
            amount = rubles(current.amountKopecks)
            if (current.status != DonationStatus.PENDING) clearCard()
        }
        message = when {
            !state.available -> "Донаты через Z‑Bank сейчас недоступны."
            current?.status == DonationStatus.SUCCEEDED -> "Спасибо за поддержку!"
            current?.status == DonationStatus.DECLINED -> declineMessage(current.errorCode)
            state.errorCode == "CONFLICT" -> "Z‑Bank ожидает исходные данные этой операции. Проверьте сумму и реквизиты."
            current?.status == DonationStatus.PENDING ->
                "Банк пока не подтвердил операцию. Для повторной отправки используйте ту же сумму и карту."
            else -> null
        }
    }

    suspend fun load() {
        loading = true
        try {
            apply(api.current())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            message = "Не удалось открыть оплату через Z‑Bank. Попробуйте ещё раз."
        } finally {
            loading = false
        }
    }

    LaunchedEffect(api) { load() }
    AlertDialog(
        onDismissRequest = { if (!loading) onClose() },
        properties = DialogProperties(dismissOnBackPress = !loading, dismissOnClickOutside = !loading),
        title = { Text("Поддержать проект") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (available && !done) {
                    Text("Оплата картой Z‑Bank", style = MaterialTheme.typography.titleMedium)
                    DonationField(
                        amount, "Сумма, ₽", KeyboardType.Decimal, !loading && id == null,
                        if (validate && kopecks == null) "Введите сумму больше нуля." else null,
                    ) { amount = it.take(18) }
                    val editCard = !loading && !retryLocked
                    DonationField(
                        number, "Номер карты", KeyboardType.Number, editCard,
                        if (validate && number.length != 16) "Введите 16 цифр." else null,
                        transformation = groupCardDigits,
                    ) { number = it.asciiDigits().take(16) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DonationField(
                            month, "Месяц", KeyboardType.Number, editCard,
                            if (validate && expiryMonth == null) "От 1 до 12" else null,
                            modifier = Modifier.weight(1f),
                        ) { month = it.asciiDigits().take(2) }
                        DonationField(
                            year, "Год", KeyboardType.Number, editCard,
                            if (validate && expiryYear == null) "4 цифры" else null,
                            modifier = Modifier.weight(1f),
                        ) { year = it.asciiDigits().take(4) }
                    }
                    DonationField(
                        cvv, "CVV", KeyboardType.NumberPassword, editCard,
                        if (validate && cvv.length != 3) "Введите 3 цифры." else null,
                        transformation = PasswordVisualTransformation(),
                    ) { cvv = it.asciiDigits().take(3) }
                }
                (if (loading) "Связываемся с сервером…" else message)?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (done) {
                    Text("${rubles(requireNotNull(attempt).amountKopecks)} ₽", style = MaterialTheme.typography.titleMedium)
                }
                attempt?.operationId?.let {
                    Text("Операция $it", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            when {
                done -> TextButton({
                    attempt = null
                    id = null
                    amount = ""
                    message = null
                    retryLocked = false
                    validate = false
                }) { Text("Новый донат") }
                available -> Button(
                    enabled = !loading,
                    onClick = {
                        if (loading) return@Button
                        validate = true
                        if (kopecks == null || number.length != 16 || expiryMonth == null ||
                            expiryYear == null || cvv.length != 3
                        ) return@Button
                        focus.clearFocus()
                        val requestId = id ?: Uuid.random().toString().also { id = it }
                        val request = DonationRequest(requestId, number, expiryMonth, expiryYear, cvv, kopecks)
                        loading = true
                        scope.launch {
                            try {
                                val state = api.pay(request)
                                retryLocked = state.attempt?.status == DonationStatus.PENDING &&
                                    state.attempt.id == requestId && state.errorCode != "CONFLICT"
                                apply(state)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                retryLocked = true
                                message = "Результат неизвестен. Повторите эту же операцию, чтобы избежать двойного списания."
                            } finally {
                                loading = false
                            }
                        }
                    },
                ) {
                    Text(when {
                        id != null -> "Повторить отправку"
                        kopecks != null -> "Отправить ${rubles(kopecks)} ₽"
                        else -> "Отправить донат"
                    })
                }
                !loading -> TextButton({ scope.launch { load() } }) { Text("Попробовать снова") }
            }
        },
        dismissButton = { TextButton(onClose, enabled = !loading) { Text("Закрыть") } },
    )
}

@Composable
private fun DonationField(
    value: String,
    label: String,
    keyboard: KeyboardType,
    enabled: Boolean,
    error: String?,
    modifier: Modifier = Modifier,
    transformation: VisualTransformation = VisualTransformation.None,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value, onChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = transformation,
    )
}

private val groupCardDigits = VisualTransformation { source ->
    val grouped = source.text.chunked(4).joinToString(" ")
    val separatorCount = (source.length - 1).coerceAtLeast(0) / 4
    TransformedText(AnnotatedString(grouped), object : OffsetMapping {
        override fun originalToTransformed(offset: Int) = offset + minOf(offset / 4, separatorCount)
        override fun transformedToOriginal(offset: Int) = offset - offset / 5
    })
}

private val donationAmount = Regex("[0-9]{1,13}(?:[.,][0-9]{1,2})?")

private fun donationKopecks(input: String): Long? {
    val text = input.trim().replace(',', '.')
    if (!donationAmount.matches(text)) return null
    val whole = text.substringBefore('.').toLong()
    val cents = text.substringAfter('.', "").padEnd(2, '0').toLong()
    return (whole * 100 + cents).takeIf { it in 1..100_000_000_000_000L }
}

private fun String.asciiDigits() = filter { it in '0'..'9' }

private fun rubles(kopecks: Long): String {
    val whole = kopecks / 100
    val cents = kopecks % 100
    return if (cents == 0L) whole.toString() else "$whole,${cents.toString().padStart(2, '0')}"
}

private fun declineMessage(code: String?): String = when (code) {
    "INSUFFICIENT_FUNDS" -> "На карте недостаточно средств. Донат не списан."
    "INVALID_CARD_DETAILS" -> "Проверьте номер карты, срок действия и CVV. Донат не списан."
    "CARD_UNAVAILABLE" -> "Карта недоступна для оплаты. Донат не списан."
    else -> "Z‑Bank отклонил операцию. Донат не списан."
}

@Serializable
private class DonationRequest(
    val attemptId: String,
    val cardNumber: String,
    val expiryMonth: Int,
    val expiryYear: Int,
    val cvv: String,
    val amountKopecks: Long,
)

@Serializable
private enum class DonationStatus { PENDING, SUCCEEDED, DECLINED }

@Serializable
private data class DonationAttempt(
    val id: String,
    val amountKopecks: Long,
    val status: DonationStatus,
    val operationId: String? = null,
    val errorCode: String? = null,
)

@Serializable
private data class DonationState(
    val available: Boolean,
    val attempt: DonationAttempt? = null,
    val errorCode: String? = null,
)

private class DonationApi(private val token: String) {
    private val endpoint = "$apiEndpoint/donations/z-bank"
    private val http = platformHttpClient {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 6_000
            requestTimeoutMillis = 20_000
        }
    }

    suspend fun current(): DonationState {
        val response = http.get(endpoint) { bearerAuth(token) }
        if (response.status.value == 404) return DonationState(available = false)
        check(response.status.value in setOf(200, 503))
        return apiJson.decodeFromString(response.bodyAsText())
    }

    suspend fun pay(request: DonationRequest): DonationState {
        val response = http.post(endpoint) {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(apiJson.encodeToString(DonationRequest.serializer(), request))
        }
        check(response.status.value in setOf(200, 409, 422, 503))
        return apiJson.decodeFromString(response.bodyAsText())
    }

    fun close() = http.close()
}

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
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ru.nawinds.changewatch.resources.*

@Composable
internal fun DonationAction(session: Session, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    WatchActionRow(stringResource(Res.string.donation_title), Glyph.Heart, enabled, { open = true })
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
    var message by remember { mutableStateOf<StringResource?>(null) }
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
    val decimalAmount = stringResource(Res.string.donation_decimal_separator)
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
            amount = formatRubles(current.amountKopecks, decimalAmount)
            if (current.status != DonationStatus.PENDING) clearCard()
        }
        message = when {
            !state.available -> Res.string.donation_unavailable
            current?.status == DonationStatus.SUCCEEDED -> Res.string.donation_thanks
            current?.status == DonationStatus.DECLINED -> declineMessage(current.errorCode)
            state.errorCode == "CONFLICT" -> Res.string.donation_conflict
            current?.status == DonationStatus.PENDING ->
                Res.string.donation_pending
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
            message = Res.string.donation_opening_failed
        } finally {
            loading = false
        }
    }

    LaunchedEffect(api) { load() }
    AlertDialog(
        onDismissRequest = { if (!loading) onClose() },
        properties = DialogProperties(dismissOnBackPress = !loading, dismissOnClickOutside = !loading),
        title = { Text(stringResource(Res.string.donation_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (available && !done) {
                    Text(stringResource(Res.string.donation_card_payment), style = MaterialTheme.typography.titleMedium)
                    DonationField(
                        amount, stringResource(Res.string.donation_amount), KeyboardType.Decimal, !loading && id == null,
                        if (validate && kopecks == null) stringResource(Res.string.donation_amount_error) else null,
                    ) { amount = it.take(18) }
                    val editCard = !loading && !retryLocked
                    DonationField(
                        number, stringResource(Res.string.donation_card_number), KeyboardType.Number, editCard,
                        if (validate && number.length != 16) stringResource(Res.string.donation_card_number_error) else null,
                        transformation = groupCardDigits,
                    ) { number = it.asciiDigits().take(16) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DonationField(
                            month, stringResource(Res.string.donation_month), KeyboardType.Number, editCard,
                            if (validate && expiryMonth == null) stringResource(Res.string.donation_month_error) else null,
                            modifier = Modifier.weight(1f),
                        ) { month = it.asciiDigits().take(2) }
                        DonationField(
                            year, stringResource(Res.string.donation_year), KeyboardType.Number, editCard,
                            if (validate && expiryYear == null) stringResource(Res.string.donation_year_error) else null,
                            modifier = Modifier.weight(1f),
                        ) { year = it.asciiDigits().take(4) }
                    }
                    DonationField(
                        cvv, stringResource(Res.string.donation_cvv), KeyboardType.NumberPassword, editCard,
                        if (validate && cvv.length != 3) stringResource(Res.string.donation_cvv_error) else null,
                        transformation = PasswordVisualTransformation(),
                    ) { cvv = it.asciiDigits().take(3) }
                }
                (if (loading) Res.string.donation_loading else message)?.let {
                    Text(stringResource(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (done) {
                    Text(stringResource(Res.string.donation_amount_display, rubles(requireNotNull(attempt).amountKopecks)), style = MaterialTheme.typography.titleMedium)
                }
                attempt?.operationId?.let {
                    Text(stringResource(Res.string.donation_operation, it), style = MaterialTheme.typography.bodySmall)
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
                }) { Text(stringResource(Res.string.donation_new)) }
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
                                message = Res.string.donation_unknown_result
                            } finally {
                                loading = false
                            }
                        }
                    },
                ) {
                    Text(when {
                        id != null -> stringResource(Res.string.donation_resend)
                        kopecks != null -> stringResource(Res.string.donation_submit_amount, rubles(kopecks))
                        else -> stringResource(Res.string.donation_submit)
                    })
                }
                !loading -> TextButton({ scope.launch { load() } }) { Text(stringResource(Res.string.donation_try_again)) }
            }
        },
        dismissButton = { TextButton(onClose, enabled = !loading) { Text(stringResource(Res.string.donation_close)) } },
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

@Composable
private fun rubles(kopecks: Long): String =
    formatRubles(kopecks, stringResource(Res.string.donation_decimal_separator))

private fun formatRubles(kopecks: Long, separator: String): String {
    val whole = kopecks / 100
    val cents = kopecks % 100
    return if (cents == 0L) whole.toString() else "$whole$separator${cents.toString().padStart(2, '0')}"
}

private fun declineMessage(code: String?): StringResource = when (code) {
    "INSUFFICIENT_FUNDS" -> Res.string.donation_insufficient_funds
    "INVALID_CARD_DETAILS" -> Res.string.donation_invalid_card
    "CARD_UNAVAILABLE" -> Res.string.donation_card_unavailable
    else -> Res.string.donation_declined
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

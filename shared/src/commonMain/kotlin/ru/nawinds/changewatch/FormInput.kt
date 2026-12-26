package ru.nawinds.changewatch

import io.ktor.http.Url
import org.jetbrains.compose.resources.StringResource
import ru.nawinds.changewatch.resources.*

internal data class SheetLink(val id: String, val gid: Long)

private val sheetPath = Regex("/spreadsheets/d/([A-Za-z0-9_-]{10,200})(?:/[^?#]*)?")
private val digits = Regex("[0-9]+")

internal fun sheetLink(input: String): SheetLink? {
    val text = input.trim()
    if (!text.startsWith("https://") || text.any { it.isWhitespace() || it == '\\' }) return null
    val url = runCatching { Url(text) }.getOrNull() ?: return null
    if (url.host != "docs.google.com" || url.port != 443 || url.user != null || url.password != null) return null
    val id = sheetPath.matchEntire(url.encodedPath)?.groupValues?.get(1) ?: return null
    val gids = (url.parameters.getAll("gid").orEmpty() +
        url.fragment.split('&').filter { it == "gid" || it.startsWith("gid=") }
            .map { it.substringAfter('=', "") }).map {
        if (!digits.matches(it)) return null
        it.toLongOrNull() ?: return null
    }.distinct()
    if (gids.size > 1) return null
    return SheetLink(id, gids.singleOrNull() ?: 0)
}

internal enum class Field { ACCOUNT_NAME, LOGIN, PASSWORD, LINK, NAME, ROW_KEY, ROW_VALUE, COLUMNS }

private val loginPattern = Regex("[A-Za-z0-9._-]{3,32}")

internal fun passwordFormErrors(login: String, password: String, name: String? = null): Map<Field, StringResource> =
    buildMap {
        if (name != null && name.trim().length !in 1..100) {
            put(Field.ACCOUNT_NAME, Res.string.validation_name)
        }
        if (!loginPattern.matches(login.trim())) {
            put(Field.LOGIN, Res.string.validation_login)
        }
        val characters = password.indices.count { index ->
            !password[index].isLowSurrogate() || index == 0 || !password[index - 1].isHighSurrogate()
        }
        if (characters !in 15..128) put(Field.PASSWORD, Res.string.validation_password)
    }

internal data class MonitorDraft(
    val link: String = "",
    val name: String = "",
    val rowKey: String = "",
    val rowValue: String = "",
    val columns: String = "",
    val rule: Rule = Rule.ANY_CHANGE,
) {
    val columnNames: List<String>
        get() = columns.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()

    fun errors(): Map<Field, StringResource> = buildMap {
        if (sheetLink(link) == null) put(Field.LINK, Res.string.validation_sheet_link)
        if (name.trim().length !in 1..200) put(Field.NAME, Res.string.validation_monitor_name)
        if (rowKey.trim().length !in 1..200) put(Field.ROW_KEY, Res.string.validation_row_key)
        if (rowValue.trim().length !in 1..200) put(Field.ROW_VALUE, Res.string.validation_row_value)
        val names = columnNames
        if (names.size !in 1..50 || names.any { it.length > 200 } || names.distinct().size != names.size) {
            put(Field.COLUMNS, Res.string.validation_columns)
        }
    }

    fun request(sourceId: String) = MonitorInput(
        sourceId, name.trim(), rowKey.trim(), rowValue.trim(), columnNames, rule,
    )
}

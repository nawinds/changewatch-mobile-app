package ru.nawinds.changewatch

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private val shortMonths = listOf("янв.", "февр.", "мар.", "апр.", "мая", "июня", "июля", "авг.", "сент.", "окт.", "нояб.", "дек.")

internal fun displayTime(value: String, zone: TimeZone = TimeZone.currentSystemDefault()): String {
    val local = runCatching { Instant.parse(value).toLocalDateTime(zone) }.getOrNull() ?: return "Время неизвестно"
    val hour = local.hour.toString().padStart(2, '0')
    val minute = local.minute.toString().padStart(2, '0')
    return "${local.day} ${shortMonths[local.month.ordinal]} ${local.year}, $hour:$minute"
}

internal fun displayInterval(seconds: Int): String = buildList {
    if (seconds >= 3600) add("${seconds / 3600} ч")
    if (seconds % 3600 >= 60) add("${seconds % 3600 / 60} мин")
    if (seconds % 60 > 0) add("${seconds % 60} с")
}.joinToString(" ").ifEmpty { "—" }

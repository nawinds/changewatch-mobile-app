package ru.nawinds.changewatch

import androidx.compose.runtime.Composable
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import ru.nawinds.changewatch.resources.*

internal fun localWatchTime(value: String, zone: TimeZone) =
    runCatching { Instant.parse(value).toLocalDateTime(zone) }.getOrNull()

@Composable
internal fun displayTime(value: String, zone: TimeZone): String {
    val local = localWatchTime(value, zone) ?: return stringResource(Res.string.time_unknown)
    val months = stringArrayResource(Res.array.short_months)
    val hour = local.hour.toString().padStart(2, '0')
    val minute = local.minute.toString().padStart(2, '0')
    return stringResource(Res.string.local_date_time, local.day, months[local.month.ordinal], local.year, hour, minute)
}

@Composable
internal fun displayInterval(seconds: Int): String {
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    val remainder = seconds % 60
    val parts = listOfNotNull(
        if (hours > 0) stringResource(Res.string.interval_hours, hours) else null,
        if (minutes > 0) stringResource(Res.string.interval_minutes, minutes) else null,
        if (remainder > 0) stringResource(Res.string.interval_seconds, remainder) else null,
    )
    return if (parts.isEmpty()) stringResource(Res.string.interval_empty) else parts.joinToString(" ")
}

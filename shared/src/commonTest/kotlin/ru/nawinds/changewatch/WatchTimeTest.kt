package ru.nawinds.changewatch

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class WatchTimeTest {
    @Test
    fun displaysTheLocalDateAfterCrossingMidnight() {
        assertEquals(
            LocalDateTime.parse("2026-12-26T01:45:12.123"),
            localWatchTime("2026-12-25T22:45:12.123Z", TimeZone.of("Europe/Moscow")),
        )
    }

    @Test
    fun normalizesOffsetsAndAppliesSeasonalTimeChanges() {
        val zone = TimeZone.of("Europe/Berlin")
        assertEquals(LocalDateTime.parse("2026-01-15T12:00:00"), localWatchTime("2026-01-15T11:00:00Z", zone))
        assertEquals(LocalDateTime.parse("2026-07-15T13:00:00"), localWatchTime("2026-07-15T14:00:00+03:00", zone))
    }
}

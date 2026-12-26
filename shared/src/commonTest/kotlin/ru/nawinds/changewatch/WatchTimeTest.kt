package ru.nawinds.changewatch

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class WatchTimeTest {
    @Test
    fun displaysTheLocalDateAfterCrossingMidnight() {
        assertEquals(
            "26 дек. 2026, 01:45",
            displayTime("2026-12-25T22:45:12.123Z", TimeZone.of("Europe/Moscow")),
        )
    }

    @Test
    fun normalizesOffsetsAndAppliesSeasonalTimeChanges() {
        val zone = TimeZone.of("Europe/Berlin")
        assertEquals("15 янв. 2026, 12:00", displayTime("2026-01-15T11:00:00Z", zone))
        assertEquals("15 июля 2026, 13:00", displayTime("2026-07-15T14:00:00+03:00", zone))
    }
}

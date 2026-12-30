package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Test

class ListeningWeekTest {
    @Test fun `time adds up by day and the week ends today`() {
        val days = emptyMap<Long, Long>().listened(100, 500).listened(100, 250).listened(102, 40)
        assertEquals(listOf(0L, 0L, 0L, 0L, 750L, 0L, 40L), days.lastWeek(102))
    }

    @Test fun `old days and days from a clock set ahead are dropped`() {
        val days = mapOf(10L to 5L, 900L to 7L).listened(100, 1)
        assertEquals(mapOf(100L to 1L), days)
    }

    @Test fun `days survive being stored, and broken parts are skipped`() {
        val days = mapOf(1L to 2L, 3L to 4L)
        assertEquals(days, decodeDays(encodeDays(days)))
        assertEquals(mapOf(3L to 4L), decodeDays("x:1;3:4;5;6:-1;:"))
        assertEquals(emptyMap<Long, Long>(), decodeDays(null))
    }

    @Test fun `sizes are short`() {
        assertEquals("< 1 MB", sizeLabel(10))
        assertEquals("45 MB", sizeLabel(44_600_000))
        assertEquals("1,3 GB", sizeLabel(1_300_000_000))
    }
}

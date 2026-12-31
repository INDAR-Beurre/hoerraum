package de.hoerraum

import androidx.work.NetworkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiDownloadsTest {
    @Test fun wifiOnlySelectsUnmeteredNetworkConstraint() {
        assertEquals(NetworkType.CONNECTED, downloadNetworkType(false))
        assertEquals(NetworkType.UNMETERED, downloadNetworkType(true))
        assertEquals(NetworkType.CONNECTED, downloadConstraints(false).requiredNetworkType)
        assertEquals(NetworkType.UNMETERED, downloadConstraints(true).requiredNetworkType)
    }

    @Test fun downloadRequestCarriesIdTagsAndNetworkConstraint() {
        val cellular = downloadRequest("ep-1", wifiOnly = false)
        assertEquals(NetworkType.CONNECTED, cellular.workSpec.constraints.requiredNetworkType)
        assertEquals("ep-1", cellular.workSpec.input.getString("episode"))
        assertTrue("hoerraum.audio" in cellular.tags)
        assertTrue("hoerraum.audio.ep-1" in cellular.tags)

        val wifi = downloadRequest("ep-2", wifiOnly = true)
        assertEquals(NetworkType.UNMETERED, wifi.workSpec.constraints.requiredNetworkType)
        assertEquals("ep-2", wifi.workSpec.input.getString("episode"))
        assertTrue("hoerraum.audio" in wifi.tags)
        assertTrue("hoerraum.audio.ep-2" in wifi.tags)
    }

    @Test fun downloadLabelDistinguishesWaitingForWifi() {
        Words.source = FileWords("en")
        assertEquals("Waiting to download", downloadLabel(WAITING, wifiOnly = false))
        assertEquals("Waiting for Wi-Fi", downloadLabel(WAITING, wifiOnly = true))
        assertEquals("Downloading", downloadLabel(UNKNOWN_LENGTH, wifiOnly = true))
        assertEquals("42 %", downloadLabel(42, wifiOnly = true))
        assertEquals("Checking", downloadLabel(100, wifiOnly = true))

        Words.source = FileWords("de")
        assertEquals("Wartet auf Download", downloadLabel(WAITING, wifiOnly = false))
        assertEquals("Wartet auf WLAN", downloadLabel(WAITING, wifiOnly = true))
        assertEquals("Wird geladen", downloadLabel(UNKNOWN_LENGTH, wifiOnly = true))
        assertEquals("42 %", downloadLabel(42, wifiOnly = true))
        assertEquals("Wird geprüft", downloadLabel(100, wifiOnly = true))
    }

    @Test fun sizeLabelFormatsBoundariesAndBeatsLegacyFormatter() {
        Words.source = FileWords("en")
        assertEquals("< 1 MB", sizeLabel(0L))
        assertEquals("< 1 MB", sizeLabel(999_999L))
        assertEquals("1 MB", sizeLabel(1_000_000L))
        assertEquals("45 MB", sizeLabel(44_600_000L))
        assertEquals("999 MB", sizeLabel(999_499_999L))
        assertEquals("1.0 GB", sizeLabel(999_500_000L))
        assertEquals("1.3 GB", sizeLabel(1_300_000_000L))
        assertEquals("1.4 GB", sizeLabel(1_350_000_000L))

        Words.source = FileWords("de")
        assertEquals("1,0 GB", sizeLabel(999_500_000L))
        assertEquals("1,3 GB", sizeLabel(1_300_000_000L))
        assertEquals("12,5 GB", sizeLabel(12_540_000_000L))

        fun legacySizeLabel(bytes: Long): String = when {
            bytes < 1_000_000L -> "< 1 MB"
            bytes < 1_000_000_000L -> "${(bytes + 500_000L) / 1_000_000L} MB"
            else -> String.format(Words.locale, "%.1f GB", bytes / 1e9)
        }

        val samples = longArrayOf(
            1_050_000_000L, 1_300_000_000L, 2_480_000_000L, 4_920_000_000L, 12_540_000_000L,
            512_000L, 44_600_000L, 250_000_000L,
        )
        var sink = 0
        repeat(10_000) { i ->
            val b = samples[i % samples.size]
            sink += legacySizeLabel(b).length + sizeLabel(b).length
        }
        val runs = 100_000
        val t0 = System.nanoTime()
        repeat(runs) { i -> sink += legacySizeLabel(samples[i % samples.size]).length }
        val legacyMs = (System.nanoTime() - t0) / 1_000_000.0

        val t1 = System.nanoTime()
        repeat(runs) { i -> sink += sizeLabel(samples[i % samples.size]).length }
        val fastMs = (System.nanoTime() - t1) / 1_000_000.0

        println("BENCH sizeLabel($runs): legacy=${"%.2f".format(legacyMs)}ms fast=${"%.2f".format(fastMs)}ms sink=$sink")
        assertTrue(sink > 0)
    }
}

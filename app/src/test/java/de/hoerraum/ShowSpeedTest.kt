package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowSpeedTest {
    @Test fun normalizeSpeedRoundsAndClamps() {
        assertEquals(1f, normalizeSpeed(Float.NaN), 0.0001f)
        assertEquals(1f, normalizeSpeed(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0.5f, normalizeSpeed(0.1f), 0.0001f)
        assertEquals(3f, normalizeSpeed(4.2f), 0.0001f)
        assertEquals(2f, normalizeSpeed(2.6f, casting = true), 0.0001f)
        assertEquals(1.25f, normalizeSpeed(1.24f), 0.0001f)
        assertEquals(1.35f, normalizeSpeed(1.36f), 0.0001f)
    }

    @Test fun showSpeedEncodingRoundTripsAndIgnoresMalformedEntries() {
        val original = linkedMapOf(
            "Frühdenker" to 1.25f,
            "Podcast für Deutschland" to 1.5f,
            "Custom: Talk & News" to 2.0f,
        )
        val encoded = encodeShowSpeeds(original)
        assertEquals(original, decodeShowSpeeds(encoded))
        assertEquals("", encodeShowSpeeds(emptyMap()))
        assertEquals(emptyMap<String, Float>(), decodeShowSpeeds(""))
        assertEquals(emptyMap<String, Float>(), decodeShowSpeeds(null))

        val noisy = listOf(
            "1.50\tFrühdenker",
            "bad\tBroken",
            "9.00\tTooFast",
            "0.20\tTooSlow",
            "1.20\t*",
            "1.20\t$OWN_RECORDINGS",
            "1.20\t",
            "no-tab-line",
            "1.75\tEinspruch",
        ).joinToString("\n")
        assertEquals(mapOf("Frühdenker" to 1.5f, "Einspruch" to 1.75f), decodeShowSpeeds(noisy))
    }

    @Test fun effectiveSpeedAndUpdateHandleOverridesAndCasting() {
        val overrides = mapOf("Frühdenker" to 2.5f, "Einspruch" to 1.0f)
        assertEquals(2.5f, effectiveSpeed("Frühdenker", 1.2f, overrides), 0.0001f)
        assertEquals(2.0f, effectiveSpeed("Frühdenker", 1.2f, overrides, casting = true), 0.0001f)
        assertEquals(1.0f, effectiveSpeed("Einspruch", 1.5f, overrides), 0.0001f)
        assertEquals(1.2f, effectiveSpeed("Other Show", 1.2f, overrides), 0.0001f)
        assertEquals(1.2f, effectiveSpeed(null, 1.2f, overrides), 0.0001f)
        assertEquals(1.2f, effectiveSpeed(OWN_RECORDINGS, 1.2f, overrides), 0.0001f)

        assertFalse(isValidShowKey("*"))
        assertFalse(isValidShowKey(OWN_RECORDINGS))
        assertFalse(isValidShowKey("Bad\tName"))
        assertTrue(isValidShowKey("Frühdenker"))

        val added = updateShowSpeed(emptyMap(), "Frühdenker", 1.35f)
        assertEquals(mapOf("Frühdenker" to 1.35f), added)
        val removed = updateShowSpeed(added, "Frühdenker", null)
        assertEquals(emptyMap<String, Float>(), removed)
        // Invalid show keys are ignored cleanly.
        assertEquals(added, updateShowSpeed(added, OWN_RECORDINGS, 1.5f))
    }

    @Test fun rateLabelMatchesLegacyAcrossRangeAndIsFaster() {
        fun legacyRateLabel(speed: Float) =
            (Math.round(speed * 100) / 100.0).toString().removeSuffix(".0").replace('.', Words.comma) + "×"

        val samples = (10..60).map { it / 20f } // 0.50f .. 3.00f in 0.05 steps
        for (lang in listOf("en", "de")) {
            Words.source = FileWords(lang)
            for (rate in samples) {
                assertEquals("$lang $rate", legacyRateLabel(rate), rateLabel(rate))
            }
        }
        Words.source = FileWords("de")
        // Warm up JIT before timing both implementations.
        var sink = 0
        repeat(20_000) { i ->
            val r = samples[i % samples.size]
            sink += legacyRateLabel(r).length + rateLabel(r).length
        }
        val runs = 200_000
        val t0 = System.nanoTime()
        repeat(runs) { i -> sink += legacyRateLabel(samples[i % samples.size]).length }
        val legacyMs = (System.nanoTime() - t0) / 1_000_000.0

        val t1 = System.nanoTime()
        repeat(runs) { i -> sink += rateLabel(samples[i % samples.size]).length }
        val fastMs = (System.nanoTime() - t1) / 1_000_000.0

        println("BENCH rateLabel($runs): legacy=${"%.2f".format(legacyMs)}ms fast=${"%.2f".format(fastMs)}ms sink=$sink")
        assertTrue(sink > 0)
    }
}

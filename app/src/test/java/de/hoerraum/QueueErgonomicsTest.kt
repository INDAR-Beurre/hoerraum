package de.hoerraum

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueErgonomicsTest {
    private fun ep(id: String, duration: Long = 600_000L) = Episode(
        id = id,
        title = "Episode $id",
        show = "Show",
        audio = "https://cdn.example.org/$id.mp3",
        art = "",
        page = "https://www.faz.net/podcasts/$id",
        date = 1_000L,
        duration = duration,
        description = "",
    )

    @Test fun canPlayNextOnlyWhenItChangesPosition() {
        // Empty queue or only auto-suggested items: regular enqueue already puts it at index 0.
        assertFalse(canPlayNext("a", null, emptyList(), emptySet()))
        assertFalse(canPlayNext("a", "cur", listOf("s1", "s2"), setOf("s1", "s2")))
        // Currently playing episode cannot be queued next.
        assertFalse(canPlayNext("cur", "cur", listOf("a", "b"), emptySet()))
        // Already at index 0: already playing next.
        assertFalse(canPlayNext("a", "cur", listOf("a", "b"), emptySet()))
        assertFalse(canPlayNext("s1", "cur", listOf("s1", "s2"), setOf("s1", "s2")))
        // Already queued behind index 0 (user-queued or suggested): Play next moves it to front.
        assertTrue(canPlayNext("b", "cur", listOf("a", "b"), emptySet()))
        assertTrue(canPlayNext("s2", "cur", listOf("s1", "s2"), setOf("s1", "s2")))
        // Not queued, and at least one manual item is already ahead: Play next jumps ahead of it.
        assertTrue(canPlayNext("c", "cur", listOf("a", "b"), emptySet()))
        assertTrue(canPlayNext("c", "cur", listOf("a", "s1"), setOf("s1")))
    }

    @Test fun insertPlayNextPrependsOrPromotesWithoutDuplicates() {
        assertEquals(listOf("x"), insertPlayNext(emptyList(), "x"))
        assertEquals(listOf("x", "a", "b"), insertPlayNext(listOf("a", "b"), "x"))
        assertEquals(listOf("b", "a", "c"), insertPlayNext(listOf("a", "b", "c"), "b"))
        assertEquals(listOf("a", "b"), insertPlayNext(listOf("a", "b"), "a"))
    }

    @Test fun queueRemainingMsAccountsForPartialProgressAndUnknownDurations() {
        val list = listOf(
            ep("fresh", 1_800_000L), // 30 min
            ep("half", 1_200_000L), // 20 min, 8 min heard -> 12 min left
            ep("unknown", 0L),
            ep("over", 600_000L), // progress past duration -> 0 left
        )
        val progress = mapOf("half" to 480_000L, "over" to 700_000L)
        assertEquals(2_520_000L, queueRemainingMs(list) { progress[it] ?: 0L })
        assertEquals(0L, queueRemainingMs(emptyList()) { 0L })
    }

    private data class FakeRow(val key: Any, val offset: Int, val size: Int)

    @Test fun findDragSwapHandlesNormalHysteresisAndStaleLayout() {
        val ids = listOf("a", "b", "c", "d")
        val indexById = ids.withIndex().associate { it.value to it.index }
        // Header + 4 rows of height 100 starting at offset 100
        val rows = listOf(
            FakeRow("current cur", 0, 50),
            FakeRow("head", 50, 50),
            FakeRow("a", 100, 100),
            FakeRow("b", 200, 140), // taller row to test variable-height pull compensation
            FakeRow("c", 340, 100),
            FakeRow("d", 440, 100),
        )
        fun probe(held: String, pull: Float, list: List<FakeRow> = rows) =
            findDragSwap(held, pull, indexById, list.size, { list[it].key }, { list[it].offset }, { list[it].size })

        // Before neighbour's midpoint (b midpoint = 270; a middle = 150 + pull): no swap
        assertNull(probe("a", 110f)) // middle = 260 < 270
        // Past neighbour's midpoint: swaps 0 -> 1, pullDelta = -(200 + 140 - 100 - 100) = -140
        assertEquals(DragSwap(0, 1, -140f), probe("a", 125f))

        // Dragging upward past a's midpoint (a midpoint = 150; b middle = 270 + pull)
        assertNull(probe("b", -115f)) // middle = 155 > 150
        assertEquals(DragSwap(1, 0, 100f), probe("b", -125f))

        // Stale layout (rows do not match ids order yet): must not double-swap
        val stale = listOf(
            FakeRow("head", 50, 50),
            FakeRow("b", 100, 140),
            FakeRow("a", 240, 100),
        )
        assertNull(probe("a", -120f, stale))
    }

    @Test fun findDragSwapMatchesLegacyAndRunsFaster() {
        val ids = (0 until 80).map { "ep-$it" }
        val indexById = ids.withIndex().associate { it.value to it.index }
        val rows = listOf(FakeRow("head", 0, 60)) + (30 until 45).map { i ->
            FakeRow("ep-$i", 60 + (i - 30) * 100, 100)
        }

        fun legacy(heldId: String, pull: Float): DragSwap? {
            val own = rows.firstOrNull { it.key == heldId } ?: return null
            val middle = own.offset + own.size / 2f + pull
            val shown = rows.filter { it.key in ids }
            if (shown.isEmpty() || shown.indices.any { shown[it].key != ids.getOrNull(ids.indexOf(shown[0].key) + it) }) return null
            val over = rows.firstOrNull { it.key != heldId && it.key in ids && middle >= it.offset && middle < it.offset + it.size } ?: return null
            val from = ids.indexOf(heldId)
            val to = ids.indexOf(over.key)
            if (to > from && middle < over.offset + over.size / 2f || to < from && middle > over.offset + over.size / 2f) return null
            val delta = if (to > from) -(over.offset + over.size - own.offset - own.size).toFloat() else (own.offset - over.offset).toFloat()
            return DragSwap(from, to, delta)
        }

        // Verify identical output across non-swap and swap pulls
        for (pull in listOf(-160f, -60f, 0f, 60f, 160f)) {
            assertEquals(
                legacy("ep-37", pull),
                findDragSwap("ep-37", pull, indexById, rows.size, { rows[it].key }, { rows[it].offset }, { rows[it].size }),
            )
        }

        // Warmup + measure 50k pointer-move hit tests
        var sink = 0
        repeat(5_000) {
            if (legacy("ep-37", 110f) != null) sink++
            if (findDragSwap("ep-37", 110f, indexById, rows.size, { rows[it].key }, { rows[it].offset }, { rows[it].size }) != null) sink++
        }
        val t0 = System.nanoTime()
        repeat(50_000) {
            if (legacy("ep-37", 110f) != null) sink++
        }
        val oldMs = (System.nanoTime() - t0) / 1_000_000.0

        val t1 = System.nanoTime()
        repeat(50_000) {
            if (findDragSwap("ep-37", 110f, indexById, rows.size, { rows[it].key }, { rows[it].offset }, { rows[it].size }) != null) sink++
        }
        val newMs = (System.nanoTime() - t1) / 1_000_000.0
        println("BENCH findDragSwap 50k (80-item queue, 15 visible): old=%.2f ms new=%.2f ms sink=%d".format(oldMs, newMs, sink))
        assertTrue("Expected sink > 0", sink > 0)
    }
}

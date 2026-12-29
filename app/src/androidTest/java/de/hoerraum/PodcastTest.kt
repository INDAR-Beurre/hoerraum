package de.hoerraum

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.hoerraum.ai.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PodcastTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test fun decodingAndTimestampParsing() = runBlocking {
        val file = sample()
        try {
            var seconds = 0.0
            decodeAudio(context, Uri.fromFile(file)) { _, count, rate, _ -> seconds += count.toDouble() / rate }
            assertTrue("sample length $seconds", seconds in 8.0..11.0)
            val cues = parseCues("""{"result":[{"word":"eins","start":0.1,"end":0.4},{"word":"zwei","start":0.5,"end":0.7},{"word":"drei","start":2.1,"end":2.4}]}""")
            assertEquals(2, cues.size)
            assertEquals("eins zwei", cues[0].text)
            assertEquals(2100L, cues[1].startMs)
        } finally { file.delete() }
    }

    @Test fun androidFeedParser() {
        val xml = """<rss xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"><channel>
          <item><title>Eine Folge</title><pubDate>Sat, 26 Dec 2026 15:00:00 +0000</pubDate>
          <itunes:duration>913</itunes:duration><enclosure type="audio/mpeg" url="https://audio.podigee-cdn.net/abc.mp3"/></item>
          </channel></rss>"""
        val ep = parseFeed(stations.first(), xml.byteInputStream()).single()
        assertTrue(ep.date > 0L)
        assertEquals(913_000L, ep.duration)
        assertTrue(ep.audio.endsWith("abc.mp3"))
    }

    @Test fun publicAudioAndCaptionsOffline() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val ep = readFeed(stations.first { it.name == "Frühdenker" })
            .filter { it.audio.isNotBlank() && it.transcript.isNotBlank() && it.duration > 0 }
            .minBy { it.duration }.copy(id = "test-download")
        val store = Archive(context)
        try {
            store.download(ep) {}
            assertTrue(ep.id in store.files())
            assertEquals("file", store.location(ep).scheme)
            assertTrue(store.file(ep.id).length() > 10_000)
            assertTrue(store.captionsFile(ep.id).isFile)
            // Deliberately omit the network URL so a cache miss fails this check.
            val captions = store.captions(ep.copy(transcript = ""))
            assertTrue(captions.isNotEmpty())
            assertTrue(captions.first().start < ep.duration)
            val metadata = android.media.MediaMetadataRetriever()
            try {
                metadata.setDataSource(context, store.location(ep))
                val duration = metadata.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)
                assertTrue(duration != null && duration.toLong() > 0)
            } finally { metadata.release() }
            store.removeDownload(ep.id)
            assertEquals("https", store.location(ep).scheme)
            assertFalse(store.file(ep.id).exists())
            assertFalse(store.captionsFile(ep.id).exists())
            assertFalse(store.file(ep.id).parentFile!!.listFiles()!!.any { it.name.startsWith(ep.id) })
        } finally {
            store.file(ep.id).delete()
            store.captionsFile(ep.id).delete()
        }
    }

    @Test fun interruptedTransferLeavesNoAudioOrCaptionParts() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val ep = readFeed(stations.first { it.name == "Frühdenker" })
            .filter { it.downloadable && it.duration > 0 }.minBy { it.duration }.copy(id = "test-cancel")
        val archive = Archive(context)
        var started = false
        val job = launch(Dispatchers.IO) {
            archive.download(ep) {
                started = true
                throw CancellationException("cancel after the first progress update")
            }
        }
        job.join()
        assertTrue(started && job.isCancelled)
        assertFalse(archive.file(ep.id).parentFile!!.listFiles()!!.any { it.name.startsWith(ep.id) })
    }

    @Test fun annotatedNotesLinkAndSeekOnlyWhenTapped() {
        var opened = ""
        var position = -1L
        val notes = formattedNotes("""<p>00:12 Interview</p><p><strong>Quellen</strong></p>
            <a href="https://example.org/source#details">Artikel</a>
            <a href="javascript:alert(1)">Ungültig</a><a href="intent://test">App</a>""",
            60_000, androidx.compose.ui.graphics.Color.Blue, { opened = it }, { position = it })
        assertEquals("", opened)
        assertEquals(-1L, position)
        assertTrue(notes.text.contains("Interview\n"))
        val links = notes.getLinkAnnotations(0, notes.length)
        assertEquals(2, links.size)
        for (link in links) link.item.linkInteractionListener!!.onClick(link.item)
        assertEquals("https://example.org/source#details", opened)
        assertEquals(12_000L, position)
        val plain = formattedNotes("00:00 Start\n00:03 Weiter\nhttps://example.org.",
            12_000, androidx.compose.ui.graphics.Color.Blue, {}, {})
        assertEquals(3, plain.getLinkAnnotations(0, plain.length).size)
    }

    @Test fun backgroundDownloadPersistsNotesAndAudio() = runBlocking {
        assumeTrue(context.packageName.endsWith(".qa170"))
        assumeTrue(InstrumentationRegistry.getArguments().getString("network") == "true")
        val feed = readFeed(stations.first { it.name == "Frühdenker" })
        val ep = feed.filter { it.audio.isNotBlank() && it.duration > 0 }.minBy { it.duration }
            .copy(id = "test-offline-queue", page = "", notes = "<p>01:05 Kapitel</p>")
        val store = Archive(context)
        val before = store.read()
        val downloads = Downloads(context)
        try {
            store.write(before + ep)
            downloads.enqueue(ep)
            downloads.enqueue(ep)
            withTimeout(120_000L) {
                downloads.states.first { ep.id in it.failed || store.file(ep.id).isFile && ep.id !in it.active }
            }
            val reopened = Archive(context)
            val item = reopened.read().first { it.id == ep.id }
            assertEquals(ep.notes, item.notes)
            assertEquals("file", reopened.location(item.copy(audio = "")).scheme)
            assertTrue(reopened.file(item.id).length() > 10_000)
            reopened.removeDownload(item.id)
            assertFalse(item.id in store.files())
            assertFalse(store.captionsFile(item.id).exists())
            assertEquals(ep.notes, store.read().first { it.id == item.id }.notes)
        } finally {
            downloads.cancel(ep.id)
            store.file(ep.id).delete()
            store.captionsFile(ep.id).delete()
            store.write(before)
        }
    }

    /** Explicitly opt in because a cold run fetches a 47 MB language model. */
    @Test fun recognizeGermanSpeech() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("speech") == "true")
        val id = "smoke-test-recording"
        val file = sample()
        try {
            deleteTranscript(context, id)
            SpeechJob.start(context, Uri.fromFile(file), id)
            val result = withTimeout(180_000) { SpeechJob.state.first { it == null || it.error } }
            assertNull(result?.message, result)
            val transcript = readTranscript(context, id)
            val text = transcript.joinToString(" ") { it.text }
            assertTrue(text, transcript.isNotEmpty())
            assertTrue(text, text.contains("drei") || text.contains("heute") || text.contains("test"))
            assertTrue(transcript.all { it.endMs > it.startMs })
        } finally {
            deleteTranscript(context, id)
            file.delete()
        }
    }

    private fun sample() = File(context.cacheDir, "voice-example.mp3").also { file ->
        instrumentation.context.assets.open("GermanSample.mp3").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
    }
}

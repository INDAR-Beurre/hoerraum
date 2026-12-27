package de.hoerraum.ai

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.Model
import org.vosk.Recognizer

internal data class Cue(val startMs: Long, val endMs: Long, val text: String)

/** Split long stretches of uninterrupted speech without losing Vosk's word offsets. */
internal fun parseCues(json: String): List<Cue> {
    val words = JSONObject(json).optJSONArray("result") ?: return emptyList()
    val result = mutableListOf<Cue>()
    var start = 0L
    var end = 0L
    val sentence = mutableListOf<String>()
    fun finish() {
        if (sentence.isEmpty()) return
        result += Cue(start, end, sentence.joinToString(" "))
        sentence.clear()
    }
    for (i in 0 until words.length()) {
        val word = words.getJSONObject(i)
        val time = (word.getDouble("start") * 1000).toLong()
        if (time - start >= 9_000 || time - end >= 750 || sentence.size >= 24) finish()
        if (sentence.isEmpty()) start = time
        sentence += word.getString("word")
        end = (word.getDouble("end") * 1000).toLong()
    }
    finish()
    return result
}

private fun transcriptFile(context: Context, id: String): File {
    val key = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).toHexString()
    return File(context.noBackupFilesDir, "transcript-$key.json")
}

internal suspend fun readTranscript(context: Context, id: String): List<Cue> = withContext(Dispatchers.IO) {
    val file = transcriptFile(context, id)
    if (!file.isFile) return@withContext emptyList()
    try {
        val data = JSONArray(file.readText())
        List(data.length()) { i ->
            val part = data.getJSONArray(i)
            Cue(part.getLong(0), part.getLong(1), part.getString(2))
        }
    } catch (_: Exception) {
        emptyList() // A damaged cache can be replaced by a fresh transcription.
    }
}

private fun saveTranscript(context: Context, id: String, cues: List<Cue>) {
    val data = JSONArray()
    cues.forEach { data.put(JSONArray().put(it.startMs).put(it.endMs).put(it.text)) }
    val file = transcriptFile(context, id)
    val temporary = File(file.parentFile, file.name + ".part")
    try {
        temporary.writeText(data.toString())
        check(temporary.renameTo(file))
    } finally {
        temporary.delete()
    }
}

suspend fun deleteTranscript(context: Context, id: String) = withContext(Dispatchers.IO) {
    SpeechJob.stopAndWait(id)
    val file = transcriptFile(context, id)
    if (file.exists()) check(file.delete())
    File(file.parentFile, file.name + ".part").delete()
    Unit
}

internal data class SpeechState(
    val id: String,
    val message: String,
    val percent: Int? = null,
    val error: Boolean = false,
)

/** One model in memory, even across rotations or while the player sheet is closed. */
internal object SpeechJob {
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val state = MutableStateFlow<SpeechState?>(null)
    private var running: Job? = null

    @Synchronized
    fun start(context: Context, audio: Uri, id: String) {
        if (running?.isCompleted == false) return
        val app = context.applicationContext
        state.value = SpeechState(id, "Sprachmodell wird vorbereitet …")
        running = worker.launch {
            var failure: String? = null
            var help = "Das Sprachmodell konnte nicht geladen werden. Internet und freien Speicher prüfen."
            try {
                val path = GermanModel.install(app.noBackupFilesDir) { percent ->
                    if (state.value?.percent != percent) {
                        state.value = SpeechState(id, "Deutsch wird geladen", percent)
                    }
                }
                currentCoroutineContext().ensureActive()
                state.value = SpeechState(id, "Spracherkennung startet …")
                help = "Das Sprachmodell lässt sich auf diesem Gerät nicht starten."
                LibVosk.vosk_set_log_level(-1)
                val cues = Model(path.absolutePath).use { model ->
                    help = "Diese Aufnahme lässt sich nicht lesen. Bitte eine lokale Audiodatei auswählen."
                    recognize(app, audio, model) { percent ->
                        val next = SpeechState(id, "Transkript wird erstellt", percent)
                        if (next != state.value) state.value = next
                    }
                }
                currentCoroutineContext().ensureActive()
                if (cues.isEmpty()) {
                    failure = "Keine deutsche Sprache erkannt."
                } else {
                    help = "Transkript konnte nicht gespeichert werden. Freien Speicher prüfen."
                    saveTranscript(app, id, cues)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: LinkageError) {
                failure = "Die Spracherkennung wird auf diesem Gerät nicht unterstützt."
            } catch (_: Exception) {
                failure = help
            } finally {
                state.value = failure?.let { SpeechState(id, it, error = true) }
            }
        }
    }

    @Synchronized
    private fun activeJob(id: String) = running?.takeIf { state.value?.id == id }

    fun cancel(id: String) {
        activeJob(id)?.cancel()
    }

    suspend fun stopAndWait(id: String) {
        activeJob(id)?.cancelAndJoin()
    }
}

private suspend fun recognize(
    context: Context,
    uri: Uri,
    model: Model,
    progress: (Int?) -> Unit,
): List<Cue> {
    var recognizer: Recognizer? = null
    val cues = mutableListOf<Cue>()
    var sampleCount = 0L
    var sampleRate = 0
    var lastPercent = -1
    try {
        decodeAudio(context, uri) { samples, length, rate, duration ->
            val speech = recognizer ?: Recognizer(model, rate.toFloat()).also {
                recognizer = it
                it.setWords(true)
                sampleRate = rate
                progress(null)
            }
            check(rate == sampleRate)
            if (speech.acceptWaveForm(samples, length)) cues += parseCues(speech.result)
            sampleCount += length
            if (duration > 0) {
                val percent = (sampleCount * 100_000_000L / rate / duration).toInt().coerceIn(0, 100)
                if (percent != lastPercent) {
                    progress(percent)
                    lastPercent = percent
                }
            }
        }
        recognizer?.let { cues += parseCues(it.finalResult) }
    } finally {
        recognizer?.close()
    }
    return cues
}

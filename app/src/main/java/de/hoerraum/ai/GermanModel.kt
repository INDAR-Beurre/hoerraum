package de.hoerraum.ai

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One user-initiated download. The model and its license are installed together. */
internal object GermanModel {
    private const val NAME = "vosk-model-small-de-0.15"
    private const val SOURCE = "https://alphacephei.com/vosk/models/$NAME.zip"
    private const val SHA256 = "b7e53c90b1f0a38456f4cd62b366ecd58803cd97cd42b06438e2c131713d5e43"
    private const val BYTES = 46_499_967L

    fun installed(base: File) = File(base, "$NAME/am/final.mdl").isFile

    suspend fun install(base: File, progress: (Int) -> Unit): File {
        val model = File(base, NAME)
        if (installed(base)) return model

        // Staging is private to this process's single transcription worker. Clean up after a kill.
        val stage = File(base, "vosk-staging")
        stage.deleteRecursively()
        if (!stage.mkdirs() || stage.usableSpace < 150_000_000L) {
            throw IOException("Für die Installation werden 150 MB freier Speicher benötigt.")
        }
        try {
            val archive = File(stage, "model.zip")
            download(archive, progress)
            val root = File(stage, NAME)
            ZipInputStream(archive.inputStream().buffered()).use { zip ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val entry = zip.nextEntry ?: break
                    val target = File(stage, entry.name).canonicalFile
                    check(target.toPath().startsWith(root.canonicalFile.toPath()))
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
            check(File(root, "am/final.mdl").isFile && root.renameTo(model))
            return model
        } finally {
            stage.deleteRecursively()
        }
    }

    private suspend fun download(file: File, progress: (Int) -> Unit) {
        val digest = MessageDigest.getInstance("SHA-256")
        val connection = URL(SOURCE).openConnection() as HttpURLConnection
        connection.connectTimeout = 12_000
        connection.readTimeout = 15_000
        connection.instanceFollowRedirects = false
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK)
            DigestInputStream(connection.inputStream, digest).use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var size = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        check(size <= BYTES)
                        output.write(buffer, 0, count)
                        progress((100 * size / BYTES).toInt())
                    }
                    check(size == BYTES && digest.digest().toHexString() == SHA256)
                }
            }
        } finally {
            connection.disconnect()
        }
    }
}

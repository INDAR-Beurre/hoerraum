package de.hoerraum

import java.io.File
import java.io.IOException

/** Run once before any worker creates a file. A crash may leave a committed VTT without audio. */
internal fun cleanOrphanedDownloads(directory: File) {
    for (file in directory.listFiles().orEmpty()) {
        if (file.extension == "part" ||
            file.extension == "vtt" && !File(directory, "${file.nameWithoutExtension}.mp3").isFile) {
            file.delete()
        }
    }
}

/** Keep the audio visible for a retry if a sidecar cannot be removed. */
internal fun removeDownloadFiles(directory: File, id: String) {
    require(id.isNotEmpty() && '/' !in id)
    val legacyPart = Regex(Regex.escape(id) + """-?[0-9]+(?:\.vtt)?\.part""")
    val files = directory.listFiles() ?: throw IOException("Downloads nicht lesbar")
    for (file in files) {
        if (file.name == "$id.mp3.part" || file.name == "$id.vtt.part" ||
            file.name == "$id.part" || file.name == "$id.vtt" || legacyPart.matches(file.name)) {
            if (!file.delete() && file.exists()) throw IOException("Begleitdatei nicht gelöscht")
        }
    }
    val audio = File(directory, "$id.mp3")
    if (!audio.delete() && audio.exists()) throw IOException("Audiodatei nicht gelöscht")
}

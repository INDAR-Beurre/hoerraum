package de.hoerraum

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.ParcelFileDescriptor
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/** Covers get an address of this app, because a car's screen loads nothing from the internet itself. */
internal object Covers {
    private val known = ConcurrentHashMap<String, String>()
    private val HexDigits = "0123456789abcdef".toCharArray()

    fun name(url: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        val hex = CharArray(32)
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            hex[i * 2] = HexDigits[b ushr 4]
            hex[i * 2 + 1] = HexDigits[b and 0x0F]
        }
        return String(hex)
    }

    /** With [at], a percentage, the cover carries a bar that shows how far the episode was heard. */
    fun uri(context: Context, url: String, at: Int = 0): Uri? {
        if (!url.startsWith("https://")) return null
        val name = name(url)
        known[name] = url
        return Uri.Builder().scheme("content").authority(context.packageName + ".covers").appendPath(if (at in 1..100) "$name-${((at + 2) / 5 * 5).coerceIn(5, 95)}" else name).build()
    }

    /** The car may keep an address longer than this process lived. */
    fun url(context: Context, name: String): String? = known[name] ?: CarShelf.read(Archive(context)).let { shelf ->
        (shelf.shows.map { it.art } + shelf.episodes.map { it.art }).distinct().firstOrNull { it.startsWith("https://") && name(it) == name }
            ?.also { known[name] = it }
    }
}

/** Hands out covers of the library, and nothing else. */
class CoverProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException()
        val asked = uri.lastPathSegment.orEmpty()
        if (mode != "r" || uri.pathSegments.size != 1 || !validCoverName.matches(asked)) throw FileNotFoundException()
        val name = asked.take(32)
        val at = asked.drop(33).toIntOrNull() ?: 0
        val folder = File(context.cacheDir, "covers")
        val file = File(folder, "$asked.jpg")
        if (!file.isFile) {
            val url = Covers.url(context, name) ?: throw FileNotFoundException()
            val picture = runBlocking { withTimeoutOrNull(12_000) {
                val request = ImageRequest.Builder(context).data(url).size(SIDE, SIDE).allowHardware(false).build()
                (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            } } ?: throw FileNotFoundException()
            folder.mkdirs()
            val shown = if (at > 0) marked(picture, at) else picture
            // Only the latest position of a cover is ever asked for again.
            if (at > 0) folder.listFiles { _, other -> other.startsWith("$name-") }?.forEach(File::delete)
            // Written aside first: two screens can ask for the same cover at once.
            val part = File.createTempFile(name, ".part", folder)
            try {
                part.outputStream().use { shown.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                if (!part.renameTo(file) && !file.isFile) throw FileNotFoundException()
            } finally { part.delete() }
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun marked(cover: Bitmap, at: Int): Bitmap = cover.copy(Bitmap.Config.ARGB_8888, true).also { copy ->
        val high = copy.height * .035f
        val top = copy.height - high
        val paint = Paint()
        Canvas(copy).apply {
            paint.color = 0x99000000.toInt(); drawRect(0f, top, copy.width.toFloat(), copy.height.toFloat(), paint)
            paint.color = 0xFFFFFFFF.toInt(); drawRect(0f, top, copy.width * at / 100f, copy.height.toFloat(), paint)
        }
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, columns: Array<String>?, where: String?, args: Array<String>?, order: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, where: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, where: String?, args: Array<String>?) = 0

    private companion object {
        const val SIDE = 640
        val validCoverName = Regex("[0-9a-f]{32}(-[1-9]?[05])?")
    }
}

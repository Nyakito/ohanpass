package com.ohansoftwares.ohanpass

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

/** Files leave the app only when you save a backup or an Emergency Kit. */
object Files {
    fun write(c: Context, uri: Uri, bytes: ByteArray) {
        c.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
    }

    /** Reads a picked file, refusing anything over [limit] (a vault is kilobytes, never megabytes). */
    fun read(c: Context, uri: Uri, limit: Int = 32 shl 20): ByteArray =
        c.contentResolver.openInputStream(uri)!!.use { s ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                require(out.size() <= limit) { "Too big" }
            }
            out.toByteArray()
        }

    /** For phones without a file picker: straight into Downloads. */
    fun toDownloads(c: Context, name: String, mime: String, bytes: ByteArray): Uri {
        val v = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val r = c.contentResolver
        val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: error("Can't save to Downloads")
        r.openOutputStream(uri)!!.use { it.write(bytes) }
        r.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        return uri
    }
}

package com.ohansoftwares.ohanpass

import android.content.ContentValues
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

/** Files leave the app only when you save or email a backup, or save an Emergency Kit. */
object Files {
    /**
     * An email with the sealed backup attached, for the mail app you pick. The file waits in the
     * app's own cache until the next one replaces it, so a draft you finish later still has it.
     */
    fun mail(c: Context, name: String, bytes: ByteArray): Intent {
        val dir = java.io.File(c.cacheDir, "mail").apply { deleteRecursively(); mkdirs() }
        val file = java.io.File(dir, name).apply { writeBytes(bytes) }
        val uri = androidx.core.content.FileProvider.getUriForFile(c, c.packageName + ".mail", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name.removeSuffix(".ohanpass"))
            putExtra(Intent.EXTRA_TEXT, MAIL_TEXT)
            clipData = ClipData.newRawUri(name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /**
     * The phone's mail apps that take an attachment, by name: packages and labels. OhanPass lists
     * them itself, because some phones' share sheets ignore a request for mail apps only.
     */
    fun mailApps(c: Context, send: Intent): List<Pair<String, String>> {
        val pm = c.packageManager
        val mail = pm.queryIntentActivities(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), 0).map { it.activityInfo.packageName }.toSet()
        return pm.queryIntentActivities(send, 0).filter { it.activityInfo.packageName in mail }
            .distinctBy { it.activityInfo.packageName }
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .sortedBy { it.second.lowercase() }
    }

    private const val MAIL_TEXT = "A sealed OhanPass backup is attached. It opens only with your master password or your Emergency Kit.\n\n" +
        "To restore it, open the file on your phone, or use Settings › Restore from a backup in OhanPass.\n\n" +
        "Keep your Emergency Kit out of email: with this file, it opens your vault."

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

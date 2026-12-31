package com.ohansoftwares.ohanpass

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract

/**
 * The folder you sync through, reached through Android's file picker: on the phone, on an SD card,
 * or in an app that syncs folders (Syncthing, Nextcloud, Google Drive). OhanPass reads and writes
 * one sealed file there, [NAME], and nothing else; it never sees anything else in the folder.
 */
object SyncFolder {
    const val NAME = "OhanPass.ohanpass"

    /** A copy a sync app kept when two phones wrote at once: Syncthing's, Nextcloud's, and the like. */
    private val CONFLICT = Regex("""^OhanPass[ .(_-].*conflict.*\.ohanpass$""", RegexOption.IGNORE_CASE)

    class Doc(val uri: Uri, val text: String)
    class Found(val main: Doc?, val conflicts: List<Doc>)

    private fun children(c: Context, tree: Uri): List<Pair<String, Uri>> {
        val list = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        val out = mutableListOf<Pair<String, Uri>>()
        c.contentResolver.query(list, cols, null, null, null)?.use { cur ->
            while (cur.moveToNext()) out += (cur.getString(1) ?: "") to DocumentsContract.buildDocumentUriUsingTree(tree, cur.getString(0))
        }
        return out
    }

    /** The sync file and any conflict copies, read. Throws if the folder can't be reached. */
    fun read(c: Context, tree: Uri): Found {
        val all = children(c, tree)
        fun doc(u: Uri) = Doc(u, Files.read(c, u).decodeToString())
        return Found(all.firstOrNull { it.first == NAME }?.let { doc(it.second) }, all.filter { CONFLICT.matches(it.first) }.map { doc(it.second) })
    }

    /** Writes the sync file whole, making it the first time. */
    fun write(c: Context, tree: Uri, main: Uri?, text: String) {
        val uri = main ?: DocumentsContract.createDocument(
            c.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)), "application/octet-stream", NAME,
        ) ?: error("Can't make the sync file")
        Files.write(c, uri, text.toByteArray())
    }

    fun delete(c: Context, uri: Uri) = runCatching { DocumentsContract.deleteDocument(c.contentResolver, uri) }

    /** The folder's name, for Settings. */
    fun name(c: Context, tree: Uri): String = runCatching {
        val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        c.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: "The folder you picked"

    private const val FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** Keeps the right to the folder after the phone restarts. */
    fun keep(c: Context, tree: Uri) = c.contentResolver.takePersistableUriPermission(tree, FLAGS)
    fun release(c: Context, tree: Uri) = runCatching { c.contentResolver.releasePersistableUriPermission(tree, FLAGS) }
}

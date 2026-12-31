package com.ohansoftwares.ohanpass

import android.content.Context
import android.util.AtomicFile
import com.ohansoftwares.ohanpass.core.Recipe
import com.ohansoftwares.ohanpass.core.VaultFile
import java.io.File

/** Where the sealed vault lives. Only the sealed text ever touches storage. */
interface Store {
    fun read(): String?
    fun write(text: String)
}

/** The app's private files folder, written whole and swapped in, so a crash mid-save can't damage it. */
class FileStore(context: Context) : Store {
    private val file = AtomicFile(File(context.filesDir, "vault.ohanpass"))
    override fun read(): String? = runCatching { file.readFully().decodeToString() }.getOrNull()
    override fun write(text: String) {
        val out = file.startWrite()
        try { out.write(text.toByteArray()); file.finishWrite(out) } catch (e: Exception) { file.failWrite(out); throw e }
    }
}

/** For screenshots: nothing is saved. */
class MemoryStore(private var text: String?) : Store {
    override fun read() = text
    override fun write(text: String) { this.text = text }
}

/** Settings that aren't secret. The vault's contents never go here. */
class Prefs(context: Context, name: String) {
    private val p = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    /** Seconds away from the app before it locks; 0 is as soon as you leave. */
    var autoLock: Int
        get() = p.getInt("autoLock", 60)
        set(v) = p.edit().putInt("autoLock", v).apply()
    var lockOnScreenOff: Boolean
        get() = p.getBoolean("screenOff", true)
        set(v) = p.edit().putBoolean("screenOff", v).apply()
    /** Seconds before a copied password is wiped from the clipboard. */
    var clipSeconds: Int
        get() = p.getInt("clip", 30)
        set(v) = p.edit().putInt("clip", v).apply()
    /** The vault key sealed by the fingerprint key, as "iv:data" in Base64; null when fingerprint unlock is off. */
    var bio: String?
        get() = p.getString("bio", null)
        set(v) = p.edit().putString("bio", v).apply()
    var recipe: Recipe
        get() = p.getString("recipe", null)?.let { runCatching { VaultFile.json.decodeFromString(Recipe.serializer(), it) }.getOrNull() } ?: Recipe()
        set(v) = p.edit().putString("recipe", VaultFile.json.encodeToString(Recipe.serializer(), v)).apply()
    /** When the master password was last typed; fingerprint unlock asks for it again after 14 days. */
    var passwordAt: Long
        get() = p.getLong("passwordAt", 0)
        set(v) = p.edit().putLong("passwordAt", v).apply()
    /** Codes ask for a fingerprint or the master password before they show, even in an open vault. */
    var codesLock: Boolean
        get() = p.getBoolean("codesLock", false)
        set(v) = p.edit().putBoolean("codesLock", v).apply()
    /** Set when a new fingerprint made the old key unusable, to explain why it asks for the password. */
    var bioLost: Boolean
        get() = p.getBoolean("bioLost", false)
        set(v) = p.edit().putBoolean("bioLost", v).apply()
    /** The folder the vault syncs through, as the picker gave it; null when sync is off. */
    var syncTree: String?
        get() = p.getString("syncTree", null)
        set(v) = p.edit().putString("syncTree", v).apply()
    var syncName: String?
        get() = p.getString("syncName", null)
        set(v) = p.edit().putString("syncName", v).apply()
    /** Website icons on login tiles, each fetched from its own site. Off until you turn it on. */
    var siteIcons: Boolean
        get() = p.getBoolean("siteIcons", false)
        set(v) = p.edit().putBoolean("siteIcons", v).apply()
    /** When the vault and the sync file last matched. */
    var syncedAt: Long
        get() = p.getLong("syncedAt", 0)
        set(v) = p.edit().putLong("syncedAt", v).apply()
}

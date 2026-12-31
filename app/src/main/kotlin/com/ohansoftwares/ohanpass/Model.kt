package com.ohansoftwares.ohanpass

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ohansoftwares.ohanpass.core.Share
import com.ohansoftwares.ohanpass.core.CantImport
import com.ohansoftwares.ohanpass.core.Contents
import com.ohansoftwares.ohanpass.core.Sync
import com.ohansoftwares.ohanpass.core.Haul
import com.ohansoftwares.ohanpass.core.Import
import com.ohansoftwares.ohanpass.core.Migration
import com.ohansoftwares.ohanpass.core.NeedsPassword
import com.ohansoftwares.ohanpass.core.Otp
import com.ohansoftwares.ohanpass.core.OtpType
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kdf
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.NewerVault
import com.ohansoftwares.ohanpass.core.NotAVault
import com.ohansoftwares.ohanpass.core.Recipe
import com.ohansoftwares.ohanpass.core.Recovery
import com.ohansoftwares.ohanpass.core.Search
import com.ohansoftwares.ohanpass.core.Vault
import com.ohansoftwares.ohanpass.core.VaultFile
import com.ohansoftwares.ohanpass.core.WrongKey
import com.ohansoftwares.ohanpass.core.randomBytes
import com.ohansoftwares.ohanpass.core.wipe
import javax.crypto.Cipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class State { SETUP, LOCKED, OPEN }
enum class Tab { VAULT, CODES, GENERATOR }
enum class Filter(val label: String) { ALL("All"), FAVOURITES("Favourites"), LOGINS("Logins"), CODES("2FA codes"), CARDS("Cards"), ADDRESSES("Addresses"), NOTES("Notes"), WIFI("Wi-Fi") }

/** Where a scanned QR code goes: a new code, the login being edited, or Google Authenticator's transfer. */
enum class ScanFor { CODE, EDITOR }

/** A code read from a QR code or a link, waiting for you to say where it goes. */
data class NewCode(val otp: Otp)

/** Google Authenticator's transfer, which can take several QR codes: what's been read so far. */
data class Transfer(val id: Int, val size: Int, val got: Map<Int, List<Otp>>, val skipped: Int) {
    val done get() = got.size >= size
}

/** An export from another app, read and waiting to come in. */
data class Incoming(val haul: Haul, val file: android.net.Uri?)

/**
 * The vault, locked or open, and everything you do with it.
 *
 * While it's open, the vault key and the contents are in memory only. Locking wipes the
 * key and drops the contents. The file on storage is always the sealed [VaultFile].
 */
private const val PASSWORD_EVERY = 14 * 86_400_000L
private const val FOLDER_WAIT = 20_000L
private const val PICKED = "the folder you picked"

class Model(
    private val context: Context,
    private val store: Store,
    val prefs: Prefs,
    private val scope: CoroutineScope,
    val demo: Boolean,
) {
    private val clip = Clip(context)
    /** The pictures on login tiles. */
    val icons = SiteIcons(context, scope)
    var siteIcons by mutableStateOf(prefs.siteIcons)
        private set
    private val main = Handler(Looper.getMainLooper())
    private val writer = Dispatchers.IO.limitedParallelism(1)

    private var file: VaultFile? = store.read()?.let { runCatching { VaultFile.decode(it) }.getOrNull() }
    private var key: ByteArray? = null

    var state by mutableStateOf(if (file == null) State.SETUP else State.LOCKED)
        private set
    var contents by mutableStateOf(Contents())
        private set
    /** True while a key is being worked out from a password, which takes about a second on purpose. */
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var note by mutableStateOf<String?>(null)
    /** Opened with the recovery words: a new master password is needed before anything else. */
    var needsPassword by mutableStateOf(false)
        private set
    /** Bumps on each unlock, so the lock screen's keyhole can play its opening. */
    var unlocks by mutableStateOf(0)
        private set

    // Where you are.
    var tab by mutableStateOf(Tab.VAULT)
    var query by mutableStateOf("")
    var filter by mutableStateOf(Filter.ALL)
    var tag by mutableStateOf<String?>(null)
    var openId by mutableStateOf<String?>(null)
    /** The item being edited; an empty id means a new one. */
    var editing by mutableStateOf<Item?>(null)
    var page by mutableStateOf<String?>(null)

    var recipe by mutableStateOf(prefs.recipe)
        private set
    var bioOn by mutableStateOf(prefs.bio != null)
        private set

    val open: Item? get() = openId?.let { id -> contents.items.firstOrNull { it.id == id } }

    val shown: List<Item> get() {
        val all = Vault.shelf(contents).filter { i ->
            when (filter) {
                Filter.ALL -> true
                Filter.FAVOURITES -> i.favourite
                Filter.LOGINS -> i.kind == Kind.LOGIN
                Filter.CODES -> i.otp != null
                Filter.CARDS -> i.kind == Kind.CARD
                Filter.ADDRESSES -> i.kind == Kind.ADDRESS
                Filter.NOTES -> i.kind == Kind.NOTE
                Filter.WIFI -> i.kind == Kind.WIFI
            } && (tag == null || tag in i.tags)
        }
        return Search.find(all, query)
    }

    // ---------- Setup, locking and unlocking ----------

    /** Makes the vault. Returns the Emergency Kit's words, to show once. */
    fun create(password: String, done: (List<String>) -> Unit) = work {
        val words = Recovery.make()
        val k = randomBytes(32)
        val f = withContext(Dispatchers.Default) {
            VaultFile.create(k, password.toByteArray(), Recovery.secret(words), if (demo) Kdf(memoryKiB = 8192, iterations = 1) else Kdf.calibrate())
        }
        file = f; key = k; contents = Contents()
        persist(f)
        prefs.passwordAt = System.currentTimeMillis()
        done(words)
    }

    /** After the kit and the fingerprint offer: into the vault. */
    fun finishSetup() { state = State.OPEN; unlocks++ }

    fun unlock(password: String) = work {
        val f = file ?: return@work
        val k = try { withContext(Dispatchers.Default) { f.unlock(VaultFile.PASSWORD, password.toByteArray()) } } catch (e: WrongKey) { error = "That's not the master password"; return@work }
        prefs.passwordAt = System.currentTimeMillis()
        opened(f, k)
    }

    /** Opens with the Emergency Kit's words; a new master password comes next. */
    fun unlockWithWords(text: String) = work {
        val f = file ?: return@work
        val words = Recovery.read(text) ?: run {
            val bad = Recovery.unknown(text)
            error = if (bad.isNotEmpty()) "Not a kit word: ${bad.first()}" else "The kit has ${Recovery.COUNT} words"
            return@work
        }
        val k = try { withContext(Dispatchers.Default) { f.unlock(VaultFile.RECOVERY, Recovery.secret(words)) } } catch (e: WrongKey) { error = "Those words don't open this vault"; return@work }
        needsPassword = true
        opened(f, k)
    }

    fun setNewPassword(password: String) = work {
        val f = file ?: return@work
        val k = key ?: return@work
        val n = withContext(Dispatchers.Default) { f.withSlot(k, VaultFile.PASSWORD, password.toByteArray(), Kdf.calibrate()) }
        file = n; save(Sync.vouch(n, contents))
        prefs.passwordAt = System.currentTimeMillis()
        needsPassword = false
        note = "New master password set"
    }

    /** When you last proved it's you: an unlock, a fingerprint, or the master password. For passkeys. */
    var verifiedAt = 0L

    private fun opened(f: VaultFile, k: ByteArray) {
        verifiedAt = System.currentTimeMillis()
        val c = try { f.read(k) } catch (e: Exception) { error = "The vault couldn't be read"; k.wipe(); return }
        key = k
        val purged = Vault.purge(c, now())
        contents = purged
        if (purged.items.size != c.items.size) save(purged)
        state = State.OPEN
        error = null
        unlocks++
        if (!demo) { icons.open(k); fetchIcons() }
        pendingLink?.let { pendingLink = null; link(it) }
        pendingWhere?.let { pendingWhere = null; go(it) }
        sync()
    }

    fun lock() {
        if (state != State.OPEN || demo && !lockable) return
        key?.wipe(); key = null
        contents = Contents()
        icons.close()
        openId = null; editing = null; page = null; query = ""; tag = null; filter = Filter.ALL
        needsPassword = false
        codesOpen = false; newCode = null; transfer = null; scanning = null; editorCode = null
        importing = null; sealedImport = null
        clip.wipeNow()
        state = State.LOCKED
    }

    /** Website icons on or off. Off deletes the ones kept. */
    fun useSiteIcons(on: Boolean) {
        prefs.siteIcons = on; siteIcons = on
        if (on) fetchIcons() else icons.forget()
    }

    /** New sites get their icon, a little after the vault opens or changes. */
    private fun fetchIcons() {
        if (!siteIcons || demo) return
        main.removeCallbacks(iconsSoon); main.postDelayed(iconsSoon, 1_500)
    }
    private val iconsSoon = Runnable { if (state == State.OPEN) icons.fetch(com.ohansoftwares.ohanpass.core.SiteIcon.sites(contents)) { key } }

    /** Demo vaults stay open on leaving, so screenshots aren't interrupted, unless started locked. */
    var lockable = !demo

    // ---------- Fingerprint ----------

    /** The cipher to show with the fingerprint sheet when turning it on. */
    fun bioSealer(): Cipher? = runCatching { Bio.sealer() }.getOrNull()

    fun bioTurnOn(c: Cipher) {
        val k = key ?: return
        val sealed = c.doFinal(k)
        prefs.bio = Base64.encodeToString(c.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(sealed, Base64.NO_WRAP)
        prefs.bioLost = false
        bioOn = true
    }

    fun bioTurnOff() { prefs.bio = null; Bio.delete(); bioOn = false }

    /** Fingerprint unlock asks for the master password every two weeks, so it isn't forgotten. */
    val passwordDue: Boolean get() = System.currentTimeMillis() - prefs.passwordAt > PASSWORD_EVERY

    /** The cipher for the unlock sheet, or null when fingerprint unlock is off, the password is due, or a new fingerprint broke it. */
    fun bioOpener(): Cipher? {
        val s = prefs.bio ?: return null
        if (passwordDue) return null
        val iv = Base64.decode(s.substringBefore(':'), Base64.NO_WRAP)
        val c = Bio.opener(iv)
        if (c == null) { prefs.bio = null; prefs.bioLost = true; bioOn = false }
        return c
    }

    fun bioUnlock(c: Cipher) {
        val f = file ?: return
        val s = prefs.bio ?: return
        val k = try { c.doFinal(Base64.decode(s.substringAfter(':'), Base64.NO_WRAP)) } catch (e: Exception) { error = "Fingerprint didn't work. Use the master password."; return }
        // The sealed key must still open this vault's contents.
        try { f.read(k) } catch (e: Exception) { bioTurnOff(); error = "Use the master password"; return }
        opened(f, k)
    }

    // ---------- Leaving and coming back ----------

    /** Set while a file picker is open, so picking a file doesn't lock the vault. */
    var away = false
    private val timeout = Runnable { lock() }

    fun left() {
        if (state != State.OPEN || away) return
        val s = prefs.autoLock
        if (s == 0) lock() else main.postDelayed(timeout, s * 1000L)
    }

    fun back() { main.removeCallbacks(timeout); away = false; sync() }

    fun screenOff() { if (prefs.lockOnScreenOff) lock() }

    // ---------- Changing the vault ----------

    fun save(c: Contents) {
        val k = key ?: return
        val f = file ?: return
        contents = c
        val n = f.with(k, c)
        file = n
        persist(n)
        fetchIcons()
        // Soon after, so a burst of changes goes to the sync folder at once.
        if (prefs.syncTree != null) { main.removeCallbacks(syncSoon); main.postDelayed(syncSoon, 2_000) }
    }

    private fun persist(f: VaultFile) {
        val text = f.encode()
        scope.launch(writer) { runCatching { store.write(text) }.onFailure { withContext(Dispatchers.Main) { note = "Couldn't save. Is the phone full?" } } }
    }

    fun startNew(kind: Kind) { editing = Item(id = "", kind = kind, title = "") }

    fun commit(item: Item) {
        val now = now()
        if (item.id.isEmpty()) {
            val n = item.copy(id = Item.newId())
            save(Vault.add(contents, n, now)); openId = n.id
        } else save(Vault.update(contents, item, now, started = editing))
        editing = null
    }

    fun favourite(i: Item) = save(Vault.favourite(contents, i.id, !i.favourite, now()))
    fun trash(i: Item) { save(Vault.trash(contents, i.id, now())); openId = null; note = "Moved to the trash" }
    fun restore(i: Item) { save(Vault.restore(contents, i.id, now())); note = "Put back" }
    fun deleteForGood(i: Item) = save(Vault.delete(contents, i.id, now()))
    fun emptyTrash() = save(Vault.emptyTrash(contents, now()))

    fun copy(label: String, text: String, item: Item? = null, secret: Boolean = true) {
        if (text.isEmpty()) return
        val s = prefs.clipSeconds
        clip.copy(label, text, secret, s)
        note = if (secret && s > 0) "$label copied · clears in $s s" else "$label copied"
        if (item != null) save(Vault.used(contents, item.id, now()))
    }

    fun generated(password: String) = save(Vault.generated(contents, password, now()))
    fun clearGenerated() = save(Vault.clearGenerated(contents))
    fun changeRecipe(r: Recipe) { recipe = r; prefs.recipe = r }

    /** Checks the current password, then replaces it. */
    fun changePassword(old: String, new: String, done: () -> Unit) = work {
        val f = file ?: return@work
        val k = key ?: return@work
        try { withContext(Dispatchers.Default) { f.unlock(VaultFile.PASSWORD, old.toByteArray()) }.wipe() } catch (e: WrongKey) { error = "That's not the current master password"; return@work }
        val n = withContext(Dispatchers.Default) { f.withSlot(k, VaultFile.PASSWORD, new.toByteArray(), if (demo) Kdf(memoryKiB = 8192, iterations = 1) else Kdf.calibrate()) }
        file = n; save(Sync.vouch(n, contents))
        note = "Master password changed"
        done()
    }

    /** New Emergency Kit words; the old ones stop working. */
    fun newKit(done: (List<String>) -> Unit) = work {
        val f = file ?: return@work
        val k = key ?: return@work
        val words = Recovery.make()
        val n = withContext(Dispatchers.Default) { f.withSlot(k, VaultFile.RECOVERY, Recovery.secret(words), Kdf.recovery()) }
        file = n; save(Sync.vouch(n, contents))
        done(words)
    }

    // ---------- Backups ----------

    /** The vault file as it is: sealed, and opened by the same master password or Emergency Kit. */
    fun backupBytes(): ByteArray? = file?.encode()?.toByteArray()

    fun backupName() = "OhanPass backup ${java.time.LocalDate.now()}.ohanpass"

    /** A backup picked or opened from another app, waiting for its password. */
    var incoming by mutableStateOf<VaultFile?>(null)

    /** A file opened or shared from another app: an OhanPass backup, or another app's export. */
    fun peek(bytes: ByteArray, uri: android.net.Uri? = null, backupOnly: Boolean = false) {
        incoming = try { VaultFile.decode(bytes.decodeToString()) } catch (e: NotAVault) {
            if (state == State.SETUP && Share.isShare(bytes.decodeToString())) note = "Make your vault first, then open the share again"
            else if (backupOnly || state == State.SETUP) note = "That isn't an OhanPass backup" else readImport(bytes, uri)
            null
        } catch (e: NewerVault) { note = e.message; null }
    }

    /**
     * Opens the waiting backup with its master password or Emergency Kit words. On a new phone
     * it becomes the vault; otherwise its items are merged in.
     */
    fun restore(secret: String, done: () -> Unit) = work {
        val b = incoming ?: return@work
        val k = withContext(Dispatchers.Default) {
            runCatching { b.unlock(VaultFile.PASSWORD, secret.toByteArray()) }.getOrNull()
                ?: Recovery.read(secret)?.let { w -> runCatching { b.unlock(VaultFile.RECOVERY, Recovery.secret(w)) }.getOrNull() }
        } ?: run { error = "That doesn't open this backup"; return@work }
        val theirs = try { b.read(k) } catch (e: Exception) { error = "The backup couldn't be read"; return@work }
        if (state == State.SETUP) {
            file = b; persist(b)
            prefs.passwordAt = System.currentTimeMillis()
            opened(b, k)
            note = "Restored ${theirs.items.size} items. Use that backup's master password from now on."
        } else {
            k.wipe()
            val (merged, n) = Vault.merge(contents, theirs, now(), revive = true)
            save(merged)
            note = if (n == 0) "Nothing new in that backup" else "$n items added or updated"
        }
        incoming = null
        done()
    }

    // ---------- Sync ----------

    /** The folder's name while sync is on. */
    var syncName by mutableStateOf(prefs.syncTree?.let { prefs.syncName ?: PICKED })
        private set
    var syncedAt by mutableStateOf(prefs.syncedAt)
        private set
    /** What went wrong at the last sync, if anything. */
    var syncProblem by mutableStateOf<String?>(null)
        private set
    /** The folder holds another vault: this phone can join it, or pick another folder. */
    var joining by mutableStateOf<VaultFile?>(null)
        private set

    private var syncing = false
    private var again = false
    private val syncSoon = Runnable { sync() }

    /** Starts syncing through a folder picked in the file picker. */
    fun syncTo(tree: android.net.Uri) {
        runCatching { SyncFolder.keep(context, tree) }.onFailure { note = "OhanPass couldn't keep access to that folder"; return }
        prefs.syncTree?.takeIf { it != tree.toString() }?.let { SyncFolder.release(context, android.net.Uri.parse(it)) }
        prefs.syncTree = tree.toString()
        // The folder's own name is looked up with the first sync, off the main thread.
        prefs.syncName = null
        prefs.syncedAt = 0
        syncName = PICKED; syncedAt = 0; syncProblem = null; joining = null
        sync()
    }

    fun syncOff() {
        prefs.syncTree?.let { SyncFolder.release(context, android.net.Uri.parse(it)) }
        prefs.syncTree = null; prefs.syncName = null
        syncName = null; syncProblem = null; joining = null
        note = "Sync is off. The file stays in the folder"
    }

    /**
     * Brings this phone and the sync file together: what's new on either side goes to the other.
     * A file that doesn't open as this vault is never written over.
     */
    fun sync() {
        main.removeCallbacks(syncSoon)
        if (demo || state != State.OPEN || needsPassword || joining != null) return
        val tree = prefs.syncTree?.let(android.net.Uri::parse) ?: return
        if (syncing) { again = true; return }
        syncing = true
        scope.launch {
            try { syncOnce(tree) } finally {
                syncing = false
                if (again) { again = false; sync() }
            }
        }
    }

    /**
     * Folder work, off the writer, so a folder that hangs (a sync app or a file picker that stops
     * answering) never holds up saving on this phone. Given up on after [FOLDER_WAIT].
     */
    private suspend fun <T> folder(block: () -> T): Result<T> {
        folderBusy = true
        val d = scope.async(Dispatchers.IO) { try { runCatching(block) } finally { folderBusy = false } }
        return withTimeoutOrNull(FOLDER_WAIT) { d.await() } ?: Result.failure(java.util.concurrent.TimeoutException())
    }

    /** A folder call is still out, perhaps one given up on: the next sync waits rather than piling up. */
    @Volatile private var folderBusy = false

    private suspend fun syncOnce(tree: android.net.Uri) {
        if (folderBusy) { syncProblem = "Waiting for the folder to answer"; return }
        val needName = prefs.syncName == null
        val (found, name) = folder { SyncFolder.read(context, tree) to (if (needName) SyncFolder.name(context, tree) else null) }.getOrElse {
            syncProblem = if (it is java.util.concurrent.TimeoutException) "The folder didn't answer. OhanPass tries again next time" else "Can't reach the folder. Pick it again if it moved"
            return
        }
        if (name != null && prefs.syncTree == tree.toString()) { prefs.syncName = name; syncName = name }
        // Merged here, against the vault as it is now, so an edit made while reading isn't lost.
        val k = key ?: return
        val f = file ?: return
        val now = now()
        // A file cut short (a write that was stopped half way) opens for no one, so this phone's copy
        // takes its place; every phone keeps its whole vault, so nothing is lost. Another vault,
        // or one from a newer OhanPass, is never written over.
        val remote = found.main?.let { d ->
            try { VaultFile.decode(d.text) } catch (e: NewerVault) { syncProblem = "The sync file is from a newer OhanPass. Update this one"; return }
            catch (e: Exception) { null }
        }
        var m = if (remote == null) Sync.Merged(f, contents, 0, false, true) else try { Sync.merge(f, contents, remote, k, now) } catch (e: WrongKey) {
            joining = remote; syncProblem = "This folder holds another OhanPass vault"; return
        } catch (e: Exception) { Sync.Merged(f, contents, 0, false, true) }
        var write = m.write
        var taken = m.taken
        var slots = m.newSlots
        val merged = mutableListOf<android.net.Uri>()
        for (d in found.conflicts) {
            val other = runCatching { VaultFile.decode(d.text) }.getOrNull() ?: continue
            val c = runCatching { Sync.merge(m.file, m.contents, other, k, now) }.getOrNull() ?: continue
            if (c.taken > 0 || c.newSlots) write = true
            taken += c.taken; slots = slots || c.newSlots
            m = c; merged += d.uri
        }
        if (taken > 0 || slots) {
            contents = m.contents; file = m.file; persist(m.file); fetchIcons()
            note = when {
                slots -> "The master password was changed on your other phone. Use the new one from now on"
                else -> "$taken change${if (taken == 1) "" else "s"} from your other phone"
            }
        }
        val text = if (write) m.file.encode() else null
        val ok = folder {
            if (text != null) SyncFolder.write(context, tree, found.main?.uri, text)
            merged.forEach { SyncFolder.delete(context, it) }
        }
        if (ok.isSuccess) { syncProblem = null; syncedAt = now; prefs.syncedAt = now } else syncProblem = "Couldn't write to the folder"
    }

    /**
     * Joins the vault in the sync folder: this phone's items go into it, and from then on this
     * phone opens with that vault's master password and Emergency Kit. Fingerprint unlock is set up again.
     */
    fun join(password: String, done: () -> Unit) = work {
        val r = joining ?: return@work
        val k = try { withContext(Dispatchers.Default) { r.unlock(VaultFile.PASSWORD, password.toByteArray()) } } catch (e: WrongKey) {
            error = "That's not the master password of the vault in that folder"; return@work
        }
        val theirs = try { r.read(k) } catch (e: Exception) { k.wipe(); error = "That vault couldn't be read"; return@work }
        val (merged, _) = Vault.merge(theirs, contents, now())
        val n = r.with(k, merged)
        key?.wipe(); key = k
        file = n; contents = merged; persist(n); fetchIcons()
        if (bioOn) bioTurnOff()
        prefs.passwordAt = System.currentTimeMillis()
        joining = null; syncProblem = null
        note = "Joined. Use that vault's master password from now on"
        sync()
        done()
    }

    /** Leaves the folder's other vault alone and stops syncing. */
    fun dontJoin() { syncOff() }

    // ---------- Codes ----------

    /** Passed "Codes need their own unlock" since the vault opened. */
    var codesOpen by mutableStateOf(false)
    var codesLock by mutableStateOf(prefs.codesLock)
        private set
    val codesLocked get() = codesLock && !codesOpen

    fun lockCodes(on: Boolean) { codesLock = on; prefs.codesLock = on; if (on) codesOpen = true }

    /** The extra check for codes: the master password. (Fingerprint goes through [Bio.confirm].) */
    fun unlockCodes(password: String) = work {
        val f = file ?: return@work
        try { withContext(Dispatchers.Default) { f.unlock(VaultFile.PASSWORD, password.toByteArray()) }.wipe() } catch (e: WrongKey) { error = "That's not the master password"; return@work }
        codesOpen = true
        verifiedAt = System.currentTimeMillis()
    }

    /** The master password again, with the vault open: [ok] runs if it's right. */
    fun checkPassword(password: String, ok: () -> Unit) = work {
        val f = file ?: return@work
        try { withContext(Dispatchers.Default) { f.unlock(VaultFile.PASSWORD, password.toByteArray()) }.wipe() } catch (e: WrongKey) { error = "That's not the master password"; return@work }
        verifiedAt = System.currentTimeMillis()
        ok()
    }

    var newCode by mutableStateOf<NewCode?>(null)
    var transfer by mutableStateOf<Transfer?>(null)
    /** The scanner is open, and for what. */
    var scanning by mutableStateOf<ScanFor?>(null)
    /** A code scanned for the login being edited, for the editor to pick up. */
    var editorCode by mutableStateOf<Otp?>(null)
    /** Where a shortcut or the tile asked to go, kept until the vault opens. */
    private var pendingWhere: String? = null

    /** Opens a tab from outside the app: "codes" or "generator". */
    fun go(where: String) {
        if (state != State.OPEN) { pendingWhere = where; return }
        openId = null; editing = null; page = null
        tab = when (where) { "codes" -> Tab.CODES; "generator" -> Tab.GENERATOR; else -> Tab.VAULT }
    }

    /** A link that came in while the vault was locked. */
    private var pendingLink: String? = null

    /**
     * A QR code's text or a link: a code, or one part of Google Authenticator's transfer.
     * Returns false when it's neither, so the scanner keeps looking.
     */
    fun link(text: String, from: ScanFor = ScanFor.CODE): Boolean {
        if (state != State.OPEN) { pendingLink = text; return true }
        val t = text.trim()
        // An item someone shared, scanned off their screen: it asks for their words next.
        if (Share.isShare(t)) { scanning = null; readImport(t.toByteArray(), null); return true }
        if (Migration.isMigration(t)) {
            val b = Migration.read(t) ?: run { note = "That transfer code couldn't be read"; return false }
            val tr = transfer?.takeIf { it.id == b.id && it.size == b.size } ?: Transfer(b.id, b.size, emptyMap(), 0)
            if (b.index in tr.got) return true
            val n = tr.copy(got = tr.got + (b.index to b.codes), skipped = tr.skipped + b.skipped)
            if (n.done) {
                transfer = null; scanning = null
                offer(Haul("Google Authenticator", n.got.toSortedMap().values.flatten().map { Import.code(it) }, n.skipped), null)
            } else { transfer = n; note = "${n.got.size} of ${n.size} transfer codes read" }
            return true
        }
        val otp = Otp.parse(t) ?: return false
        scanning = null
        if (from == ScanFor.EDITOR) { editorCode = otp; return true }
        if (Vault.has(contents, otp)) { note = "That code is already in the vault"; return true }
        newCode = NewCode(otp)
        return true
    }

    /** Puts a new code on a login, or on its own when [loginId] is null. */
    fun addCode(otp: Otp, loginId: String?) {
        val now = now()
        if (loginId != null) {
            save(Vault.attach(contents, loginId, otp, now)); note = "Code added to ${contents.items.firstOrNull { it.id == loginId }?.title}"
        } else {
            save(Vault.add(contents, Import.code(otp), now)); note = "Code added"
        }
        newCode = null
    }

    fun copyCode(i: Item) {
        val o = i.otp ?: return
        if (codesLocked) { note = "Codes are locked. Open them on the Codes tab."; return }
        copy("Code", o.code(System.currentTimeMillis()), i)
    }

    /** HOTP: the next code, which the site will expect after this one. */
    fun nextCode(i: Item) = save(Vault.nextCounter(contents, i.id, now()))

    // ---------- Autofill ----------

    /** A card or address filled into a form: it comes first next time. */
    fun usedItem(id: String) = save(Vault.used(contents, id, now()))

    /** A login picked for a form, kept so this app or site finds it next time. */
    fun rememberFill(i: Item, w: com.ohansoftwares.ohanpass.core.Fill.Where): Item {
        val r = com.ohansoftwares.ohanpass.core.Fill.remember(i, w)
        val now = now()
        save(Vault.used(if (r != i) Vault.update(contents, r, now) else contents, i.id, now))
        return r
    }

    /**
     * A suggested password, used: saved at once, before the site has it, so it's never lost.
     * On [target] the old password moves to its history; otherwise it's a new login. It also
     * goes in the generator's "Made recently".
     */
    fun useSuggested(w: com.ohansoftwares.ohanpass.core.Fill.Where, username: String, password: String, target: Item?, title: String?) {
        val now = now()
        val i = com.ohansoftwares.ohanpass.core.Fill.suggested(w, username, password, target, now).let { if (it.id.isEmpty() && title != null) it.copy(title = title) else it }
        val c = Vault.generated(contents, password, now)
        save(if (i.id.isEmpty()) Vault.add(c, i.copy(id = Item.newId()), now) else Vault.update(c, i, now))
    }

    /** A sign-in another app sent: a new login, or a new password for one that's here. */
    fun saveFill(i: Item) {
        val now = now()
        if (i.id.isEmpty()) save(Vault.add(contents, i.copy(id = Item.newId()), now)) else save(Vault.update(contents, i, now))
    }

    // ---------- Passkeys ----------

    /** A new passkey, on [home] (a login for the site and account) or on a new login. */
    fun addPasskey(p: com.ohansoftwares.ohanpass.core.Passkey, home: Item?) {
        val now = now()
        if (home != null) {
            val current = contents.items.firstOrNull { it.id == home.id } ?: home
            save(Vault.update(contents, current.copy(passkeys = current.passkeys + p), now))
        } else {
            val title = p.rpName.ifBlank { p.rpId.removePrefix("www.") }
            save(Vault.add(contents, Item(Item.newId(), Kind.LOGIN, title, username = p.userName, urls = listOf("https://${p.rpId}"), passkeys = listOf(p), created = now, modified = now), now))
        }
    }

    /** A passkey was used to sign in. */
    fun usedPasskey(itemId: String, id: String) {
        save(Vault.usedKey(contents, itemId, id, now()))
    }

    // ---------- Importing from other apps ----------

    var importing by mutableStateOf<Incoming?>(null)
    /** An export with a password, waiting for it. */
    var sealedImport by mutableStateOf<Pair<String, ByteArray>?>(null)
    private var sealedUri: android.net.Uri? = null

    /** An export file from another app. Ones with a password ask for it first. */
    fun readImport(bytes: ByteArray, uri: android.net.Uri?, password: String? = null) = work {
        try {
            val h = withContext(Dispatchers.Default) { Import.read(bytes, password) }
            sealedImport = null
            offer(h, uri ?: sealedUri)
        } catch (e: NeedsPassword) { sealedImport = e.source to bytes; sealedUri = uri }
        catch (e: WrongKey) { error = if (sealedImport?.first == Share.SOURCE) "Those words don't open this share" else "That's not the password for this export" }
        catch (e: CantImport) { note = e.message; sealedImport = null }
        catch (e: Exception) { note = "That file couldn't be read"; sealedImport = null }
    }

    /** The share just made, with its words, until its panel closes. */
    var shared by mutableStateOf<Share.Made?>(null)

    /** Seals one item for someone else. A 2FA code goes with it only if asked, and never while codes are locked. */
    fun makeShare(i: Item, days: Int, withCode: Boolean) = work {
        shared = withContext(Dispatchers.Default) { Share.make(i, days, withCode && !codesLocked, now()) }
    }

    private fun offer(h: Haul, uri: android.net.Uri?) {
        if (h.items.isEmpty()) { note = "Nothing to bring in from that file"; return }
        importing = Incoming(h, uri)
    }

    /** What bringing it in would do, for the panel to say before you agree. */
    fun preview(h: Haul) = Vault.bring(contents, h.items, now())

    fun bringIn(): Vault.Brought? {
        val inc = importing ?: return null
        val r = Vault.bring(contents, inc.haul.items, now())
        save(r.contents)
        return r
    }

    // ---------- Helpers ----------

    private fun now() = System.currentTimeMillis()

    /** Runs a slow step with the busy state on, one at a time. */
    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true; error = null
        scope.launch { try { block() } finally { busy = false } }
    }

    /** Debug screenshots only: an open vault of made-up items. */
    fun loadDemo(c: Contents, password: String, locked: Boolean) {
        val k = randomBytes(32)
        val f = VaultFile.create(k, password.toByteArray(), Recovery.secret(Recovery.make()), Kdf(memoryKiB = 8192, iterations = 1), c)
        file = f; persist(f)
        if (locked) { lockable = true; state = State.LOCKED } else opened(f, k)
    }
}

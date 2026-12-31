package com.ohansoftwares.ohanpass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.ohansoftwares.ohanpass.core.Item
import com.ohansoftwares.ohanpass.core.Kind
import com.ohansoftwares.ohanpass.core.SiteIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The pictures on login and code tiles. A login for an app shows that app's own icon, read from the phone.
 * A login for a website, and a 2FA code for one, shows the site's icon once "Site icons" is on: each site is asked for its
 * own icon over HTTPS, with no cookies and nothing about you, and the icons are kept sealed with the
 * vault key. Off, nothing is downloaded and what was kept is deleted.
 */
class SiteIcons(private val context: Context, private val scope: CoroutineScope) {
    /** What tiles show: "app:<package>" and "web:<site>". Empty while the vault is locked. */
    private val shown = mutableStateMapOf<String, ImageBitmap>()
    private val noApp = mutableSetOf<String>()
    private var kept = mutableMapOf<String, SiteIcon.Kept>()
    private var job: Job? = null
    private val file get() = File(context.noBackupFilesDir, "icons.sealed")
    private val io = Dispatchers.IO.limitedParallelism(4)

    /** The picture for a login's tile, or null for its letters. [web] says whether site icons are on. */
    fun of(i: Item, web: Boolean): ImageBitmap? {
        if (i.kind != Kind.LOGIN && i.kind != Kind.CODE) return null
        if (i.kind == Kind.LOGIN) SiteIcon.app(i)?.let { pkg -> app(pkg)?.let { return it } }
        if (!web) return null
        return SiteIcon.site(i)?.let { shown["web:$it"] }
    }

    private fun app(pkg: String): ImageBitmap? {
        shown["app:$pkg"]?.let { return it }
        if (pkg in noApp) return null
        val b = runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(SIZE, SIZE).asImageBitmap() }.getOrNull()
        if (b == null) noApp += pkg else shown["app:$pkg"] = b
        return b
    }

    /** The vault opened: the kept icons come back. */
    fun open(key: ByteArray) {
        val k = key.copyOf()
        scope.launch(Dispatchers.IO) {
            val read = runCatching { file.takeIf { it.exists() }?.readText()?.let { SiteIcon.open(k, it) } }.getOrNull().orEmpty()
            k.fill(0)
            val pictures = read.mapNotNull { (site, v) -> picture(v.png)?.let { site to it } }
            withContext(Dispatchers.Main) {
                kept = read.toMutableMap()
                pictures.forEach { (site, b) -> shown["web:$site"] = b }
            }
        }
    }

    /** The vault locked: no icon stays in memory to say which sites you use. */
    fun close() {
        job?.cancel(); job = null
        shown.keys.filter { it.startsWith("web:") }.forEach(shown::remove)
        kept = mutableMapOf()
    }

    /** "Site icons" turned off: what was downloaded is deleted. */
    fun forget() {
        close()
        runCatching { file.delete() }
    }

    /**
     * Asks the [sites] that have no icon yet, or whose icon is old, then keeps the result sealed
     * with [key]. One fetch at a time; a newer call waits for the running one to finish.
     */
    fun fetch(sites: Set<String>, key: () -> ByteArray?) {
        if (job?.isActive == true) return
        val now = System.currentTimeMillis()
        val wanted = sites.filter { SiteIcon.due(kept[it], now) }
        if (wanted.isEmpty()) return
        job = scope.launch(Dispatchers.Main) {
            val got = wanted.map { site -> async(io) { site to download(site) } }.awaitAll()
            got.forEach { (site, png) ->
                kept[site] = SiteIcon.Kept(png?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty(), now)
                png?.let(::picture)?.let { shown["web:$site"] = it }
            }
            val k = key()?.copyOf() ?: return@launch
            val snapshot = kept.toMap()
            withContext(Dispatchers.IO) {
                runCatching { file.writeText(SiteIcon.seal(k, snapshot)) }
                k.fill(0)
            }
        }
    }

    private fun picture(b64: String): ImageBitmap? =
        if (b64.isEmpty()) null else runCatching { Base64.decode(b64, Base64.NO_WRAP).let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap() }.getOrNull()

    private fun picture(png: ByteArray): ImageBitmap? = runCatching { BitmapFactory.decodeByteArray(png, 0, png.size)?.asImageBitmap() }.getOrNull()

    // ---------- Asking a site ----------

    /** The site's icon as a small PNG, or null when it has none OhanPass can draw. */
    private fun download(site: String): ByteArray? {
        val page = runCatching { get("https://$site/", PAGE_LIMIT, html = true) }.getOrNull()
        val candidates = (page?.let { (url, bytes) -> SiteIcon.links(bytes.decodeToString(), url) }.orEmpty() + SiteIcon.guesses(site)).distinct().take(6)
        for (u in candidates) {
            val bytes = runCatching { get(u, ICON_LIMIT, html = false)?.second }.getOrNull() ?: continue
            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
            if (b.width < 16 || b.height < 16) continue
            return small(b)
        }
        return null
    }

    /** One HTTPS request, without cookies: the final address and at most [limit] bytes. Null unless it worked. */
    private fun get(url: String, limit: Int, html: Boolean): Pair<String, ByteArray>? {
        var u = URL(url)
        // Redirects followed by hand, so each one is checked to still be HTTPS on the open internet.
        repeat(4) {
            if (u.protocol != "https" || !SiteIcon.public(u.host)) return null
            val c = (u.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000; readTimeout = 8_000
                useCaches = false
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) OhanPass")
                setRequestProperty("Accept", if (html) "text/html" else "image/*")
            }
            try {
                when (c.responseCode) {
                    in 300..399 -> { u = URL(u, c.getHeaderField("Location") ?: return null); return@repeat }
                    in 200..299 -> {
                        val type = c.contentType.orEmpty().lowercase()
                        if (html && "html" !in type) return null
                        if (!html && ("html" in type || "svg" in type)) return null
                        val out = ByteArrayOutputStream()
                        c.inputStream.use { s ->
                            val buf = ByteArray(16 * 1024)
                            while (true) { val n = s.read(buf); if (n < 0) break; out.write(buf, 0, n); if (out.size() > limit) { if (html) break else return null } }
                        }
                        return u.toString() to out.toByteArray()
                    }
                    else -> return null
                }
            } finally { c.disconnect() }
        }
        return null
    }

    private fun small(b: Bitmap): ByteArray {
        val s = Bitmap.createScaledBitmap(b, SIZE, SIZE, true)
        return ByteArrayOutputStream().also { s.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    companion object {
        private const val SIZE = 96
        private const val PAGE_LIMIT = 256 * 1024
        private const val ICON_LIMIT = 512 * 1024
    }
}

package com.ohansoftwares.ohanpass.fill

import android.content.Context
import android.content.pm.PackageManager
import com.ohansoftwares.ohanpass.R
import org.json.JSONObject
import java.security.MessageDigest

/**
 * The browsers whose web addresses OhanPass believes: Google's list of privileged apps (bundled
 * in res/raw, so nothing is fetched), each checked against the signing certificate of the app
 * that's actually installed. An app that only borrows a browser's package name gets nothing.
 */
object Browsers {
    @Volatile private var list: Map<String, Set<String>>? = null

    /** The list as it ships, for passkeys (Android checks it the same way). */
    fun json(c: Context): String = c.resources.openRawResource(R.raw.privileged_apps).bufferedReader().use { it.readText() }

    private fun list(c: Context): Map<String, Set<String>> = list ?: run {
        val apps = JSONObject(json(c)).getJSONArray("apps")
        buildMap<String, MutableSet<String>> {
            for (i in 0 until apps.length()) {
                val info = apps.getJSONObject(i).optJSONObject("info") ?: continue
                val signatures = info.optJSONArray("signatures") ?: continue
                val set = getOrPut(info.getString("package_name")) { mutableSetOf() }
                for (j in 0 until signatures.length()) set += signatures.getJSONObject(j).getString("cert_fingerprint_sha256").norm()
            }
        }.also { list = it }
    }

    private fun String.norm() = replace(":", "").uppercase()

    /** Whether [pkg] is on the list at all, whatever signed it. */
    fun listed(c: Context, pkg: String): Boolean = pkg in list(c)

    /** Whether [pkg] is on the list and is signed by a certificate the list names for it. */
    fun trusted(c: Context, pkg: String): Boolean {
        val want = list(c)[pkg] ?: return false
        val info = runCatching { c.packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo }.getOrNull() ?: return false
        // With key rotation the current certificate is the last in its history.
        val certs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        val sha = MessageDigest.getInstance("SHA-256")
        val have = certs.orEmpty().map { s -> sha.digest(s.toByteArray()).joinToString("") { "%02X".format(it) } }
        return if (info.hasMultipleSigners()) have.isNotEmpty() && have.all { it in want } else have.any { it in want }
    }
}

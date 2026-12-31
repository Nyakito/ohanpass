package com.ohansoftwares.ohanpass

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Fingerprint (or strong face) unlock. A key in the Android Keystore, in StrongBox when the
 * phone has one, seals the vault key. That key can only be used right after you pass the
 * fingerprint check, and Android destroys it when a new fingerprint is added.
 */
object Bio {
    private const val ALIAS = "ohanpass.unlock"
    private val store get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun available(c: Context): Boolean {
        val m = c.getSystemService(BiometricManager::class.java) ?: return false
        val r = if (Build.VERSION.SDK_INT >= 30) m.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) else @Suppress("DEPRECATION") m.canAuthenticate()
        return r == BiometricManager.BIOMETRIC_SUCCESS
    }

    /** A fresh key, and a cipher ready to seal the vault key once the check passes. */
    fun sealer(): Cipher {
        delete()
        val key = try { generate(strongBox = Build.VERSION.SDK_INT >= 28) } catch (e: StrongBoxUnavailableException) { generate(strongBox = false) }
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    /** A cipher ready to open the sealed vault key, or null when the key is gone (a new fingerprint was added). */
    fun opener(iv: ByteArray): Cipher? {
        val key = store.getKey(ALIAS, null) as? SecretKey ?: return null
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        } catch (e: KeyPermanentlyInvalidatedException) { delete(); null }
    }

    fun delete() { runCatching { store.deleteEntry(ALIAS) } }

    private fun generate(strongBox: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
            .apply {
                if (Build.VERSION.SDK_INT >= 30) setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                if (strongBox) setIsStrongBoxBacked(true)
            }
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    /** Shows Android's fingerprint sheet; [ok] gets the unlocked cipher. */
    fun ask(a: Activity, title: String, cipher: Cipher, ok: (Cipher) -> Unit, failed: (String?) -> Unit) {
        val cancel = CancellationSignal()
        val run = a.mainExecutor
        val prompt = BiometricPrompt.Builder(a)
            .setTitle(title)
            .setConfirmationRequired(false)
            .setNegativeButton("Use password", run) { _, _ -> cancel.cancel(); failed(null) }
            .build()
        prompt.authenticate(BiometricPrompt.CryptoObject(cipher), cancel, run, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                result.cryptoObject?.cipher?.let(ok) ?: failed("Try again")
            }
            override fun onAuthenticationError(code: Int, message: CharSequence?) {
                val quiet = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                failed(if (quiet) null else message?.toString())
            }
        })
    }

    /** Fingerprint only, with no key behind it: for "Codes need their own unlock", once the vault is already open. */
    fun confirm(a: Activity, title: String, ok: () -> Unit, failed: (String?) -> Unit) {
        val cancel = CancellationSignal()
        val run = a.mainExecutor
        val prompt = BiometricPrompt.Builder(a)
            .setTitle(title)
            .setConfirmationRequired(false)
            .apply { if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG) }
            .setNegativeButton("Use password", run) { _, _ -> cancel.cancel(); failed(null) }
            .build()
        prompt.authenticate(cancel, run, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = ok()
            override fun onAuthenticationError(code: Int, message: CharSequence?) {
                val quiet = code == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                failed(if (quiet) null else message?.toString())
            }
        })
    }
}

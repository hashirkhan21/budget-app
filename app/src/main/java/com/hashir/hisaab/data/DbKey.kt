package com.hashir.hisaab.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The database is encrypted with a random 32-byte key made on this phone. That key is itself
 * locked by a key in Android's Keystore, which never leaves the phone's secure hardware, so a copy
 * of the app's files is unreadable anywhere else.
 */
object DbKey {
    private const val ALIAS = "hisaab-db"
    private const val FILE = "dbkey"

    /** Returns the database key, making one the first time. Null if a saved key can't be unlocked. */
    fun get(ctx: Context): ByteArray? {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val iv = sp.getString("iv", null)
        val data = sp.getString("data", null)
        if (iv != null && data != null) {
            return try {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, keystoreKey(create = false) ?: return null,
                    GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
                c.doFinal(Base64.decode(data, Base64.NO_WRAP))
            } catch (e: Exception) {
                null
            }
        }
        return newKey(ctx)
    }

    /** Makes and saves a new database key, replacing any old one. */
    fun newKey(ctx: Context): ByteArray {
        val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, keystoreKey(create = true)!!)
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
            .putString("data", Base64.encodeToString(c.doFinal(key), Base64.NO_WRAP))
            .commit()
        return key
    }

    private fun keystoreKey(create: Boolean): SecretKey? {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        if (!create) return null
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }
}

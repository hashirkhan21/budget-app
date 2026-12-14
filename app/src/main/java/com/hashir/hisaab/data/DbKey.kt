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

    /** The saved key can never be unlocked again (its Keystore key is gone or was wiped). */
    class KeyLost(cause: Throwable?) : Exception("The database key can't be unlocked", cause)

    /**
     * Returns the database key, making one the first time. Throws [KeyLost] only when the Keystore key is
     * really gone. Any other error is tried again a few times and then thrown as it is, so a passing
     * Keystore hiccup stops the app from opening this once instead of setting your data aside.
     */
    fun get(ctx: Context): ByteArray {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val iv = sp.getString("iv", null)
        val data = sp.getString("data", null) ?: return newKey(ctx)
        var last: Exception? = null
        repeat(4) { attempt ->
            try {
                val k = keystoreKey(create = false) ?: throw KeyLost(null)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
                return c.doFinal(Base64.decode(data, Base64.NO_WRAP))
            } catch (e: KeyLost) {
                throw e
            } catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) {
                throw KeyLost(e)
            } catch (e: javax.crypto.AEADBadTagException) {
                throw KeyLost(e)
            } catch (e: java.security.UnrecoverableKeyException) {
                throw KeyLost(e)
            } catch (e: Exception) {
                last = e
                Thread.sleep(250L * (attempt + 1))
            }
        }
        throw last ?: IllegalStateException("Couldn't unlock the database key")
    }

    /**
     * Keeps a copy of the old wrapped key next to the file that was set aside, so the old data could still be
     * opened if the Keystore key ever comes back, instead of being overwritten by [newKey].
     */
    fun keepOldKey(ctx: Context, tag: String) {
        val sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        ctx.getSharedPreferences("$FILE-$tag", Context.MODE_PRIVATE).edit()
            .putString("iv", sp.getString("iv", null))
            .putString("data", sp.getString("data", null))
            .commit()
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

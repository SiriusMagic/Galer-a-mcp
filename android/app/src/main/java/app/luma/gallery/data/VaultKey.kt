package app.luma.gallery.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where the vault's seed is kept closed. */
interface KeyBox {
    /** Closes [seed]; null when the phone could not. A new key each time: what was closed before no longer opens. */
    fun close(seed: ByteArray): ByteArray?
    fun open(closed: ByteArray): Opened
}

sealed interface Opened {
    class Seed(val seed: ByteArray) : Opened
    /** Android wants the PIN (some fingerprints and faces are not enough for it). */
    data object AskAgain : Opened
    /** The key is gone: Android destroys it when the screen lock is removed. Only the rescue code opens the vault now. */
    data object Lost : Opened
}

/**
 * The phone's security chip (AndroidKeyStore). The key never leaves it, and it works only in the [SECONDS] after the person
 * confirmed the phone's lock: not even Luma can open the vault without that.
 */
class PhoneKeyBox : KeyBox {
    private val store get() = KeyStore.getInstance(STORE).apply { load(null) }

    override fun close(seed: ByteArray): ByteArray? = runCatching {
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, newKey()) }
        cipher.iv + cipher.doFinal(seed)
    }.getOrNull()

    override fun open(closed: ByteArray): Opened = try {
        val key = store.getKey(ALIAS, null) as? SecretKey
        if (key == null || closed.size <= IV) Opened.Lost
        else Opened.Seed(Cipher.getInstance(MODE).run { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, closed, 0, IV)); doFinal(closed, IV, closed.size - IV) })
    } catch (_: UserNotAuthenticatedException) { Opened.AskAgain } catch (_: Exception) { Opened.Lost }

    private fun newKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
            .setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(false)
        if (Build.VERSION.SDK_INT >= 30) spec.setUserAuthenticationParameters(SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
        else @Suppress("DEPRECATION") spec.setUserAuthenticationValidityDurationSeconds(SECONDS)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply { init(spec.build()) }.generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"; const val ALIAS = "luma_boveda"; const val MODE = "AES/GCM/NoPadding"
        const val IV = 12; const val SECONDS = 15
    }
}

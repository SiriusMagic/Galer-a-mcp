package app.luma.gallery

import android.app.KeyguardManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * The vault opens only after the phone's own lock (fingerprint, face, PIN, pattern or password). Its key ([app.luma.gallery.data.PhoneKeyBox])
 * takes only what Android calls strong, so a simple face unlock does not count; Android 10 cannot ask for that, and Luma then asks for the PIN.
 */
object VaultLock {
    fun ask(activity: FragmentActivity, onOpen: () -> Unit, onNoLock: () -> Unit) {
        if (activity.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != true) return onNoLock()
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOpen()
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(activity.getString(R.string.vault))
            .setSubtitle(activity.getString(R.string.vault_unlock)).setAllowedAuthenticators(if (android.os.Build.VERSION.SDK_INT >= 30) BIOMETRIC_STRONG or DEVICE_CREDENTIAL else BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build())
    }
}

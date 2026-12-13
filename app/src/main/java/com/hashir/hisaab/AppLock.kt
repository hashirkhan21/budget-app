package com.hashir.hisaab

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Locks Hisaab behind your fingerprint, face or phone screen lock. Nothing is stored by the app. */
object AppLock {
    /** Relock after the app has been in the background this long. */
    const val GRACE_MS = 60_000L

    private val authenticators = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun canUse(ctx: Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    @Suppress("DEPRECATION")
    fun prompt(activity: FragmentActivity, onSuccess: () -> Unit) {
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Hisaab")
            .setSubtitle("Use your fingerprint, face or screen lock")
            .apply {
                if (Build.VERSION.SDK_INT >= 30) setAllowedAuthenticators(authenticators)
                else setDeviceCredentialAllowed(true)
            }
            .build()
        prompt.authenticate(info)
    }
}

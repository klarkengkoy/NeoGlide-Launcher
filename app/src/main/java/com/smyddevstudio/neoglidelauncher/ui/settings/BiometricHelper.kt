package com.smyddevstudio.neoglidelauncher.ui.settings

import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

object BiometricHelper {
    fun showBiometricPrompt(
        activity: FragmentActivity,
        title: String = "Hidden Apps Vault",
        subtitle: String = "Authenticate to view hidden apps",
        onSuccess: () -> Unit,
        onNoSecurityEnrolled: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val biometricManager = BiometricManager.from(activity)
        val useModernAuthenticators = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        val checkAuthenticators = if (useModernAuthenticators) {
            BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        }

        val canAuth = try {
            biometricManager.canAuthenticate(checkAuthenticators)
        } catch (_: Exception) {
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE
        }

        when (canAuth) {
            BiometricManager.BIOMETRIC_SUCCESS -> {
                val executor = ContextCompat.getMainExecutor(activity)
                val biometricPrompt = BiometricPrompt(activity, executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            super.onAuthenticationError(errorCode, errString)
                            onError(errString.toString())
                        }

                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            super.onAuthenticationSucceeded(result)
                            onSuccess()
                        }

                        override fun onAuthenticationFailed() {
                            super.onAuthenticationFailed()
                        }
                    })

                val promptInfoBuilder = BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)

                if (useModernAuthenticators) {
                    promptInfoBuilder.setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
                } else {
                    @Suppress("DEPRECATION")
                    promptInfoBuilder.setDeviceCredentialAllowed(true)
                }

                biometricPrompt.authenticate(promptInfoBuilder.build())
            }
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                onNoSecurityEnrolled()
            }
            else -> {
                onError("Secure authentication is not available on this device.")
            }
        }
    }
}

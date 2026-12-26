package com.samiiino.samio

import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.widget.Toast

private const val LOCKED_KEY = "locked_packages"

internal fun appLockSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

private fun lockPrefs(context: Context) =
    context.getSharedPreferences(SAMIO_PREFERENCES_NAME, Context.MODE_PRIVATE)

internal fun isAppLocked(context: Context, key: String): Boolean =
    key in lockPrefs(context).getStringSet(LOCKED_KEY, emptySet()).orEmpty()

private fun setAppLocked(context: Context, key: String, locked: Boolean) {
    val prefs = lockPrefs(context)
    val current = prefs.getStringSet(LOCKED_KEY, emptySet()).orEmpty()
    prefs.edit().putStringSet(LOCKED_KEY, if (locked) current + key else current - key).apply()
}

/** Shows the system fingerprint / face / screen-lock prompt, then calls [onSuccess]. */
internal fun authenticate(context: Context, title: String, onSuccess: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
        Toast.makeText(context, "App lock needs Android 9 or newer.", Toast.LENGTH_LONG).show()
        return
    }
    val builder = BiometricPrompt.Builder(context).setTitle(title)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        builder.setAllowedAuthenticators(
            android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )
    } else {
        builder.setNegativeButton("Cancel", context.mainExecutor) { _, _ -> }
    }
    runCatching {
        builder.build().authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    // User cancelled: stay locked silently. Real problems get a message.
                    if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                        errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    ) {
                        Toast.makeText(context, errString ?: "Authentication failed.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }.onFailure {
        Toast.makeText(context, "Could not start the unlock prompt.", Toast.LENGTH_LONG).show()
    }
}

/** Turns the lock on or off for an app; removing a lock requires unlocking first. */
internal fun toggleAppLock(context: Context, key: String, label: String) {
    if (isAppLocked(context, key)) {
        authenticate(context, "Unlock $label to remove its lock") {
            setAppLocked(context, key, false)
            Toast.makeText(context, "$label is no longer locked.", Toast.LENGTH_SHORT).show()
        }
    } else if (!appLockSupported()) {
        Toast.makeText(context, "App lock needs Android 9 or newer.", Toast.LENGTH_LONG).show()
    } else {
        setAppLocked(context, key, true)
        Toast.makeText(context, "$label is locked. It opens only after you unlock it.", Toast.LENGTH_SHORT).show()
    }
}

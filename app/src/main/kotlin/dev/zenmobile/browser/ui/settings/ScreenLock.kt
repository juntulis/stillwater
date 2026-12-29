package dev.zenmobile.browser.ui.settings

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect

/** The phone's own lock: whoever can open it owns what is on the phone. */
internal class ScreenLock(
    /** Whether there is one. Without it anybody holding the phone would get in. */
    val exists: Boolean,
    /** Asks to open it. */
    val ask: () -> Unit,
)

/** Calls [onOpened] once the user has opened the lock; until then nothing happens. */
@Composable
internal fun screenLock(
    question: String,
    onOpened: () -> Unit,
): ScreenLock {
    val context = LocalContext.current
    val keyguard = remember { context.getSystemService(KeyguardManager::class.java) }
    val opened by rememberUpdatedState(onOpened)
    var exists by remember { mutableStateOf(keyguard.isDeviceSecure) }
    // The user may have just been to the phone's settings for it.
    LifecycleResumeEffect(Unit) {
        exists = keyguard.isDeviceSecure
        onPauseOrDispose {}
    }
    val cancel = remember { CancellationSignal() }
    DisposableEffect(Unit) { onDispose(cancel::cancel) }
    val older = rememberLauncherForActivityResult(StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) opened() }
    return ScreenLock(exists) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            askWithPrompt(context, question, cancel) { opened() }
        } else {
            try {
                olderQuestion(keyguard, question)?.let(older::launch)
            } catch (_: ActivityNotFoundException) {
                // Then it stays locked.
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.R)
private fun askWithPrompt(
    context: Context,
    question: String,
    cancel: CancellationSignal,
    onOpened: () -> Unit,
) = BiometricPrompt
    .Builder(context)
    .setTitle(question)
    // Only what Android trusts with its own keys, or the code of the lock.
    .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
    .build()
    .authenticate(
        cancel,
        context.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOpened()
        },
    )

@Suppress("DEPRECATION")
private fun olderQuestion(
    keyguard: KeyguardManager,
    question: String,
): Intent? = keyguard.createConfirmDeviceCredentialIntent(question, null)

/** What is on screen now is only for whoever opened the lock: there are no pictures of it, and [onLeft] is called as soon as the browser is out of sight. */
@Composable
internal fun OnlyForOwner(onLeft: () -> Unit) {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onLeft() }
}

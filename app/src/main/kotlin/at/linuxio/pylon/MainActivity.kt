package at.linuxio.pylon

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.AndroidViewModel
import at.linuxio.pylon.ui.Empty
import at.linuxio.pylon.ui.Frame
import at.linuxio.pylon.ui.Icons
import at.linuxio.pylon.ui.Shell
import at.linuxio.pylon.ui.Themed
import at.linuxio.pylon.ui.look

class Held(app: android.app.Application) : AndroidViewModel(app) {
    /** It lives as long as the screen does, turned or not. */
    val shell = Shell(app as App)
    var locked by mutableStateOf((app as App).store.settings.value.lock)
    var left = 0L
}

/** Whether the phone has anything to ask for. */
fun canLock(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

class MainActivity : ComponentActivity() {
    private val held: Held by viewModels()
    private var asking: CancellationSignal? = null

    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        setContent {
            if (held.locked) {
                val settings by (application as App).store.settings.collectAsState()
                Themed(isSystemInDarkTheme(), settings.hue) {
                    Box(Modifier.fillMaxSize().background(look.bg), Alignment.Center) { Empty(Icons.Lock, "Locked", "", "Unlock", onAction = ::ask) }
                }
            } else Frame(held.shell)
        }
    }

    override fun onStart() {
        super.onStart()
        val lock = (application as App).store.settings.value.lock
        // a moment away, e.g. to copy a code from the authenticator, does not lock
        if (lock && held.left > 0 && SystemClock.elapsedRealtime() - held.left > AWAY) held.locked = true
        // what is shown must not be in the list of recent apps either
        if (lock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (held.locked) ask()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) held.left = SystemClock.elapsedRealtime()
        asking?.cancel()
    }

    private fun ask() {
        if (!canLock(this)) {
            held.locked = false
            return
        }
        asking?.cancel()
        val signal = CancellationSignal().also { asking = it }
        val prompt = BiometricPrompt.Builder(this).setTitle("Unlock Pylon")
        if (Build.VERSION.SDK_INT >= 30) prompt.setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        else @Suppress("DEPRECATION") prompt.setDeviceCredentialAllowed(true)
        prompt.build().authenticate(
            signal, mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    held.locked = false
                    held.left = 0
                }
            },
        )
    }

    private companion object {
        const val AWAY = 30_000L
    }
}

package at.linuxio.pylon

import android.app.Application
import at.linuxio.pylon.data.Hub
import at.linuxio.pylon.data.PhoneVault
import at.linuxio.pylon.data.Store
import at.linuxio.pylon.data.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

open class App : Application() {
    open val vault: Vault by lazy { PhoneVault() }
    val store by lazy { Store(this) }
    val hub by lazy { Hub(store, vault) }
    /** For what has to go on when a page is left, above all watching a task. */
    val work = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
}

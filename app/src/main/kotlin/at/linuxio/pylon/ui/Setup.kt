package at.linuxio.pylon.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.linuxio.pylon.BuildConfig
import at.linuxio.pylon.Watch
import at.linuxio.pylon.canLock
import at.linuxio.pylon.data.Theme

@Composable
private fun Under(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shell = shell
    Column(Modifier.fillMaxSize()) {
        TopBar(title, { shell.nav.back() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = Sizes.edge, end = Sizes.edge, bottom = 24.dp), Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
fun SetupPage() = Under("Settings") {
    val shell = shell
    val context = LocalContext.current
    val settings by shell.app.store.settings.collectAsState()
    fun watch(on: Boolean) {
        shell.app.store.change { it.copy(watch = on) }
        Watch.plan(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) watch(true) else shell.say("Without the permission nothing can be announced")
    }
    Card(title = "Servers", spacing = 4.dp) {
        settings.servers.forEach { server ->
            NavRow(server.name, words("${server.host}:${server.port}", server.user), server.product.icon) {
                shell.go("server/${server.id}") { ServerPage(server) }
            }
        }
        NavRow("Add a server", icon = Icons.Plus) { shell.go("server/new") { ServerPage(null) } }
    }
    Card(title = "Look") {
        Segments(listOf("System", "Light", "Dark"), settings.theme.ordinal) { i -> shell.app.store.change { it.copy(theme = Theme.entries[i]) } }
        Muted("Colour")
        Chips {
            Look.HUES.forEachIndexed { i, name ->
                val colour = Look(look.dark, i).accent
                Box(
                    Modifier.size(Sizes.control).tap(CircleShape, role = Role.RadioButton) { shell.app.store.change { it.copy(hue = i) } }.semantics {
                        contentDescription = name
                        selected = settings.hue == i
                    }.padding(7.dp).background(colour, CircleShape).border(if (settings.hue == i) 3.dp else 0.dp, if (settings.hue == i) look.text else colour, CircleShape),
                )
            }
        }
    }
    Card(title = "Safety") {
        Toggle("Lock the app", settings.lock, hint = "Asks for fingerprint, face or the phone's PIN") { on ->
            if (on && !canLock(context)) shell.say("Set up a screen lock on this phone first")
            else shell.app.store.change { it.copy(lock = on) }
        }
        Toggle("Announce failures", settings.watch, hint = "About every 15 minutes: failed tasks, nodes that went offline, lost quorum, storages that fill up, and on Unraid a stopped array, disks with errors and its own warnings. A server that asks for a second factor can only be looked at with an API token.") { on ->
            if (on && Build.VERSION.SDK_INT >= 33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS) else watch(on)
        }
        if (settings.watch) Toggle("Also servers that do not answer", settings.absent, hint = "After two tries in a row, and when they are back. Only useful if this phone reaches them from everywhere, e.g. over a VPN.") { on ->
            shell.app.store.change { it.copy(absent = on) }
        }
        val limits = listOf(80, 85, 90, 95, 101)
        Muted("Call a storage full from")
        Segments(limits.map { if (it > 100) "Never" else "$it %" }, limits.indexOf(settings.full)) { i -> shell.app.store.change { it.copy(full = limits[i]) } }
    }
    Card { NavRow("About", "Version ${BuildConfig.VERSION_NAME}, licences", Icons.Info) { shell.go("about") { AboutPage() } } }
}

/** Where the source of the app is: the GPL wants whoever has the app to be able to get it. */
private const val SOURCE = "https://github.com/RayvenClaw/pylon"

private class Licence(val name: String, val of: String, val file: String)

private val licences = listOf(
    Licence("GNU General Public License 3.0", "Pylon", "gpl-3.0.txt"),
    Licence("Apache License 2.0", "Jetpack Compose, AndroidX, Kotlin, kotlinx, OkHttp, Okio, the terminal of Termux", "apache-2.0.txt"),
    Licence("Terminal emulator notices", "From Termux and Android Terminal Emulator", "terminal.txt"),
    Licence("Kotlin notices", "Kotlin standard library", "kotlin.txt"),
    Licence("BSD 3-Clause License", "ThreeTenBp, in Kotlin's dates and times", "threetenbp.txt"),
    Licence("Boost Software License 1.0", "Boost, in Kotlin's mathematics", "boost.txt"),
    Licence("Public Suffix List", "In OkHttp, Mozilla Public License 2.0", "publicsuffix.txt"),
)

@Composable
fun AboutPage() = Under("About") {
    val shell = shell
    val context = LocalContext.current
    Card {
        Text("Pylon ${BuildConfig.VERSION_NAME}", style = Type.title)
        Label("Manage Proxmox VE, its clusters, Proxmox Backup Server, and Unraid.")
        Muted("© 2027 RayvenClaw")
        Muted("Free software under the GNU General Public License, version 3 only. You may share and change it under its terms. It comes without any warranty.")
        Muted("This app is not made or endorsed by Proxmox Server Solutions GmbH. Proxmox is their trademark, named here only to say what the app works with.")
        Muted("Nor is it made or endorsed by Lime Technology, Inc. Unraid is their trademark, and named for the same reason.")
        Muted("It talks only to the servers you add. There is no account, no tracking and no other service.")
    }
    Card {
        NavRow("Source code", SOURCE.removePrefix("https://"), Icons.Share) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE))) }.onFailure { shell.say("No app can open the link") }
        }
    }
    Card(title = "Licences", spacing = 4.dp) {
        licences.forEachIndexed { i, licence -> NavRow(licence.name, licence.of, Icons.Doc) { shell.go("licence/$i") { LicencePage(i) } } }
    }
}

@Composable
private fun LicencePage(at: Int) {
    val shell = shell
    val context = LocalContext.current
    val licence = licences[at]
    val parts = remember(at) { context.assets.open(licence.file).bufferedReader().use { it.readText() }.split(Regex("\n\\s*\n")) }
    Column(Modifier.fillMaxSize()) {
        TopBar(licence.name, { shell.nav.back() })
        LazyColumn(Modifier.weight(1f).padding(horizontal = Sizes.pad), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(parts.size) { Text(parts[it].trimEnd(), Modifier.fillMaxWidth(), style = Type.small) }
        }
    }
}

package at.linuxio.pylon.ui

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import at.linuxio.pylon.api.Product
import at.linuxio.pylon.data.Theme
import kotlinx.coroutines.delay

/** Everything on the screen. */
@Composable
fun Frame(shell: Shell) {
    val settings by shell.app.store.settings.collectAsState()
    val dark = when (settings.theme) {
        Theme.SYSTEM -> isSystemInDarkTheme()
        Theme.LIGHT -> false
        Theme.DARK -> true
    }
    Themed(dark, settings.hue) {
        val view = LocalView.current
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        Box(Modifier.fillMaxSize().background(look.bg)) {
            CompositionLocalProvider(LocalShell provides shell) {
                // a keyboard that was up for the page that is left has nothing to type into on the next one
                val keyboard = LocalSoftwareKeyboardController.current
                val focus = LocalFocusManager.current
                LaunchedEffect(shell.nav.top.key) {
                    focus.clearFocus()
                    keyboard?.hide()
                }
                if (settings.servers.isEmpty() && shell.nav.depth == 1) Welcome() else Pages(shell.nav)
                MenuSheet()
                ToastLine(Modifier.align(Alignment.BottomCenter))
                Ask(shell.question) { shell.question = null }
            }
        }
    }
}

@Composable
private fun Pages(nav: Nav) {
    val holder = rememberSaveableStateHolder()
    var known by remember { mutableStateOf(nav.spots.map { it.key }) }
    LaunchedEffect(nav.spots.toList()) {
        val keys = nav.spots.map { it.key }
        // what is gone need not be remembered; the tabs are never gone
        known.filter { it !in keys && Tab.entries.none { tab -> tab.name == it } }.forEach(holder::removeState)
        known = keys
    }
    val top = nav.top
    val turner = rememberTurn(top.key, top.depth)
    // the dashboard is about all servers, and the bar below leads to pages of one
    val main = top.page.tab != null && top.page.tab != Tab.DASHBOARD
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal))) {
        val bar = rememberWay(main, Motion.STATE)
        val bottom = if (main) WindowInsets.navigationBars.add(WindowInsets(bottom = 84.dp)) else WindowInsets.navigationBars.union(WindowInsets.ime)
        BackHandler(nav.depth > 1 || top.page.tab != nav.root()) { nav.back() }
        Box(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .windowInsetsPadding(bottom.only(WindowInsetsSides.Bottom)).fades(main).turns(turner)
                // a second tap on "Stop" or "Delete" was meant for the page that is gone, and must not count for the one below
                .then(if (turner.uncovers) Modifier.deaf() else Modifier),
        ) {
            key(top.key) {
                holder.SaveableStateProvider(top.key) {
                    Box(Modifier.fillMaxSize().background(look.bg), Alignment.TopCenter) {
                        Box(Modifier.fillMaxSize().widthIn(max = 720.dp)) { CompositionLocalProvider(LocalSpot provides top) { top.page.content() } }
                    }
                }
            }
        }
        if (main || bar.seen) Box(Modifier.align(Alignment.BottomCenter).graphicsLayer { translationY = size.height * (1 - bar.at) }) { TabBar(nav) }
    }
}

/** Each server has main pages of its own: nothing that was looked up, filtered or opened for one is there for another. */
@Composable
fun TabContent(tab: Tab) = if (tab == Tab.DASHBOARD) Dashboard() else key(shell.server?.id) { TabPage(tab) }

@Composable
private fun TabPage(tab: Tab) = when (tab) {
    Tab.DASHBOARD -> Dashboard()
    Tab.OVERVIEW -> when (shell.server?.product) {
        Product.BACKUP -> BackupOverview()
        Product.UNRAID -> UnraidOverview()
        else -> Overview()
    }
    Tab.GUESTS -> Guests()
    Tab.NODES -> Nodes()
    Tab.STORES -> Datastores()
    Tab.JOBS -> Jobs()
    Tab.TASKS -> Tasks()
    Tab.DOCKER -> Containers()
    Tab.MACHINES -> Machines()
    Tab.ARRAY -> ArrayPage()
    Tab.NOTICES -> Notices()
}

/** The lower end of a page goes over into the ground: more of it lies below. */
@Composable
private fun Modifier.fades(on: Boolean): Modifier {
    if (!on) return this
    val ground = look.bg
    return drawWithCache {
        val high = 20.dp.toPx()
        val brush = Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground), size.height - high, size.height)
        onDrawWithContent {
            drawContent()
            drawRect(brush, Offset(0f, size.height - high), Size(size.width, high))
        }
    }
}

/** The main pages, and between them what makes something new: near the thumb, above everything that scrolls. */
@Composable
private fun TabBar(nav: Nav) = Row(
    Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)).padding(start = Sizes.edge, end = Sizes.edge, bottom = 8.dp).widthIn(max = 520.dp).fillMaxWidth().height(68.dp)
        .floats(Shapes.bar, look.shadow, 3.dp, 16.dp).background(look.surface, Shapes.bar).pointerInput(Unit) { }.padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val shell = shell
    val place = Modifier.weight(1f).fillMaxHeight()
    @Composable
    fun tab(tab: Tab) = TabButton(
        when (tab) {
            Tab.DASHBOARD -> Icons.Layers
            Tab.OVERVIEW -> Icons.Home
            Tab.GUESTS -> Icons.Monitor
            Tab.NODES -> Icons.Server
            Tab.STORES -> Icons.Disk
            Tab.JOBS -> Icons.Clock
            Tab.TASKS -> Icons.List
            Tab.DOCKER -> Icons.Cube
            Tab.MACHINES -> Icons.Monitor
            Tab.ARRAY -> Icons.Disk
            Tab.NOTICES -> Icons.Bell
        },
        tab, nav, place,
    )
    @Composable
    fun add() = Box(place, Alignment.Center) {
        Box(
            Modifier.size(50.dp).tap(RoundedCornerShape(17.dp), look.accent, look.accent.darker()) { shell.addSomething() }
                .semantics { contentDescription = "Add" },
            Alignment.Center,
        ) { Pic(Icons.Plus, look.onAccent, 26.dp) }
    }
    tab(Tab.OVERVIEW)
    if (shell.backup) {
        tab(Tab.STORES)
        add()
        tab(Tab.JOBS)
        tab(Tab.TASKS)
    } else if (shell.unraid) {
        // nothing can be made anew through its API
        tab(Tab.DOCKER)
        tab(Tab.MACHINES)
        tab(Tab.ARRAY)
        tab(Tab.NOTICES)
    } else {
        tab(Tab.GUESTS)
        add()
        tab(Tab.NODES)
        tab(Tab.TASKS)
    }
}

@Composable
private fun TabButton(icon: ImageVector, page: Tab, nav: Nav, modifier: Modifier) {
    val current = nav.top.page.tab == page
    val wide by animateDpAsState(if (current) 24.dp else 0.dp, tween(Motion.STATE, easing = Motion.rest), label = "wide")
    Column(
        modifier.padding(vertical = 4.dp).tap(Shapes.radius, role = Role.Tab) { nav.choose(page) }.semantics { selected = current },
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Pic(icon, eased(if (current) look.accent else look.muted))
        Text(page.title, color = if (current) look.accentText else look.muted, style = Type.tag.atMost(12.dp).copy(fontWeight = if (current) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
        // it always has its place
        Box(Modifier.size(24.dp, 3.dp), Alignment.Center) { Box(Modifier.size(wide, 3.dp).background(look.accent, CircleShape)) }
    }
}

/** The sheet of choices: what can be done with something, or what can be picked. */
@Composable
private fun MenuSheet() {
    val shell = shell
    BottomSheet(shell.menu, { it.title }, { shell.menu = null }) { menu ->
        menu.acts.forEachIndexed { i, act ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).tap(androidx.compose.ui.graphics.RectangleShape, if (i == menu.chosen) look.accentSoft else null) {
                    if (shell.menu === menu) {
                        shell.menu = null
                        act.run()
                    }
                }.semantics { selected = i == menu.chosen }.padding(horizontal = 20.dp, vertical = 8.dp),
                Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
            ) {
                IconTile(act.icon, tint = if (act.danger) look.danger else look.accent)
                Column(Modifier.weight(1f)) {
                    Text(act.label, color = if (act.danger) look.danger else look.text, style = Type.row)
                    if (act.hint.isNotEmpty()) Muted(act.hint)
                }
                if (i == menu.chosen) Pic(Icons.Check, look.accentText)
            }
        }
    }
}

/** A message at the lower edge, for a few seconds. */
@Composable
private fun ToastLine(modifier: Modifier) {
    val shell = shell
    val toast = shell.toast
    var last by remember { mutableStateOf(toast) }
    if (toast != null) last = toast
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(if (toast.action != null) 8000 else 5000)
            if (shell.toast === toast) shell.toast = null
        }
    }
    val way = rememberWay(toast != null, Motion.STATE)
    val shown = last ?: return
    if (toast != null || way.seen) Box(
        modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)).padding(start = 12.dp, end = 12.dp, bottom = 88.dp)
            .graphicsLayer { translationY = (1 - way.at) * 16.dp.toPx(); alpha = way.at; compositingStrategy = CompositingStrategy.ModulateAlpha },
    ) {
        Row(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().floats(Shapes.radius, look.shadow, 2.dp, 8.dp).background(look.text, Shapes.radius).heightIn(min = 48.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 16.dp, end = 6.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            Text(shown.text, Modifier.weight(1f).padding(vertical = 12.dp), look.bg, style = Type.tab, maxLines = 5, overflow = TextOverflow.Ellipsis)
            if (shown.action != null) Box(
                Modifier.heightIn(min = 40.dp).tap(Shapes.small, down = look.bg.copy(alpha = 0.15f), ground = look.bg.copy(alpha = 0f)) { if (toast != null) { shell.toast = null; shown.onAction() } }.padding(horizontal = 12.dp), Alignment.Center,
            ) { Text(shown.action, color = look.toastAction, style = Type.tab.copy(fontWeight = FontWeight.Bold)) }
        }
    }
}

/** A question. */
@Composable
private fun Ask(asked: Question?, onClose: () -> Unit) = Over(asked, asked?.title.orEmpty(), onClose) { question ->
    var text by remember(question) { mutableStateOf(question.start) }
    val may = question.field == null || if (question.must != null) text == question.must else text.isNotBlank()
    val yes = {
        onClose()
        question.onYes(text)
    }
    Column(
        Modifier.widthIn(max = 440.dp).fillMaxWidth().clip(Shapes.dialog).background(look.surface).verticalScroll(rememberScrollState()).padding(20.dp),
        Arrangement.spacedBy(12.dp),
    ) {
        Text(question.title, Modifier.semantics { heading() }, look.text, style = Type.title)
        if (question.text.isNotEmpty()) Muted(question.text)
        if (question.field != null) key(question) { Field(text, { text = it }, question.field, typed = question.typed, last = true, now = true, onDone = { if (may) yes() }) }
        Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(10.dp)) {
            Button(question.no, Modifier.weight(1f)) { onClose() }
            Button(question.yes, Modifier.weight(1f), primary = !question.danger, danger = question.danger, enabled = may, onClick = yes)
        }
    }
}

/** The same bar on top of the main pages: its title opens the choice of servers. */
@Composable
fun MainBar(title: String, actions: @Composable RowScope.() -> Unit = {}) = Column(Modifier.fillMaxWidth().background(look.bg)) {
    val shell = shell
    Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 10.dp, end = Sizes.edge), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.heightIn(min = 48.dp).tap(Shapes.small, label = "Choose a server") { shell.servers() }.padding(horizontal = 8.dp),
                Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
            ) {
                Text(title, Modifier.weight(1f, false).semantics { heading() }, look.text, style = Type.main.atMost(30.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Pic(Icons.Down, look.muted, 20.dp)
            }
        }
        actions()
        if (shell.nav.top.page.tab != Tab.DASHBOARD && shell.nav.root() == Tab.DASHBOARD) IconButton(Icons.Layers, "Dashboard") { shell.nav.choose(Tab.DASHBOARD) }
        IconButton(Icons.Gear, "Settings") { shell.go("setup") { SetupPage() } }
    }
}

private fun Shell.servers() {
    val settings = app.store.settings.value
    menu(
        "Servers",
        listOfNotNull(Act("Dashboard", Icons.Layers, "All servers together") { nav.choose(Tab.DASHBOARD) }.takeIf { settings.servers.isNotEmpty() }) + settings.servers.map { s -> Act(s.name, s.product.icon, words(s.host, s.user)) { switchTo(s.id) } } +
            Act("Add a server", Icons.Plus) { go("server/new") { ServerPage(null) } },
        if (nav.top.page.tab == Tab.DASHBOARD) 0 else settings.servers.indexOfFirst { it.id == settings.server?.id } + 1,
    )
}

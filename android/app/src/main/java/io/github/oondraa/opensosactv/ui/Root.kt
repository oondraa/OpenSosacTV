@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.github.oondraa.opensosactv.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.oondraa.opensosactv.R
import io.github.oondraa.opensosactv.api.Season
import io.github.oondraa.opensosactv.api.Title
import io.github.oondraa.opensosactv.data.Repo

enum class Tab(val label: String, @DrawableRes val icon: Int) {
    SEARCH("Hledat", R.drawable.ic_magnifying_glass),
    HOME("Domů", R.drawable.ic_house),
    MOVIES("Filmy", R.drawable.ic_film_slate),
    SERIALS("Seriály", R.drawable.ic_television_simple),
    MY("Můj seznam", R.drawable.ic_stack),
    PROFILE("Profil", R.drawable.ic_user),
}

sealed interface Screen {
    data class Detail(val item: Title) : Screen
    data class Player(val item: Title, val seasons: List<Season>?, val fromStart: Boolean = false) : Screen
}

class Nav {
    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Screen>()
    /** Lišta požádá o fokus (Zpět z obsahu). */
    var railFocus = FocusRequester()

    fun detail(item: Title) {
        // Epizoda z řady „Nové epizody“ otevře svůj seriál.
        val target = if (item.kind == io.github.oondraa.opensosactv.api.Kind.EPISODE && item.serialId != null)
            item.copy(kind = io.github.oondraa.opensosactv.api.Kind.SERIAL, id = item.serialId, title = item.serialTitle ?: item.title)
        else item
        stack.add(Screen.Detail(target))
    }

    fun play(item: Title, seasons: List<Season>? = null, fromStart: Boolean = false) {
        stack.add(Screen.Player(item, seasons, fromStart))
    }

    /** Přehrávač nahradí sám sebe dalším dílem. */
    fun replacePlayer(item: Title, seasons: List<Season>?) {
        if (stack.lastOrNull() is Screen.Player) stack.removeAt(stack.lastIndex)
        stack.add(Screen.Player(item, seasons, fromStart = true))
    }
}

@Composable
fun OsctvRoot(repo: Repo) {
    val nav = remember { Nav() }
    val home = remember { HomeModel(repo) }
    val holder = rememberSaveableStateHolder()
    val account by repo.account.collectAsState()
    val activity = LocalContext.current as? Activity
    var railFocused by remember { mutableStateOf(false) }

    // Zpět: z obrazovky nad lištou o krok zpět; na kartě → lišta; na liště mimo Domů → Domů; jinak konec.
    BackHandler {
        when {
            nav.stack.isNotEmpty() -> nav.stack.removeAt(nav.stack.lastIndex)
            !railFocused -> runCatching { nav.railFocus.requestFocus() }
            nav.tab != Tab.HOME -> nav.tab = Tab.HOME
            else -> activity?.finish()
        }
    }

    val top = nav.stack.lastOrNull()
    val margin = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides minimalScroll(margin)) {
    Box(Modifier.fillMaxSize().background(C.bg)) {
        when (top) {
            is Screen.Player -> holder.SaveableStateProvider("player") { PlayerScreen(repo, top.item, top.seasons, top.fromStart, nav) }
            is Screen.Detail -> holder.SaveableStateProvider("detail-${top.item.key}") { DetailScreen(repo, top.item, nav) }
            null -> {
                holder.SaveableStateProvider("tab-${nav.tab}") {
                    Box(Modifier.fillMaxSize()) {
                        when (nav.tab) {
                            Tab.HOME -> HomeScreen(home, nav)
                            Tab.MOVIES -> BrowseScreen(repo, io.github.oondraa.opensosactv.api.Kind.MOVIE, nav)
                            Tab.SERIALS -> BrowseScreen(repo, io.github.oondraa.opensosactv.api.Kind.SERIAL, nav)
                            Tab.SEARCH -> SearchScreen(repo, nav)
                            Tab.MY -> MyListScreen(repo, nav)
                            Tab.PROFILE -> ProfileScreen(repo, nav)
                        }
                    }
                }
                Rail(nav, account.loggedIn, onFocus = { railFocused = it })
            }
        }
    }
    }
    // Po přihlášení nebo odhlášení se Domů načte znovu.
    LaunchedEffect(account) { home.rows = null; home.hero = null; home.focusRow = 0; home.focusItem = 0 }
}

/** Lišta vlevo: ikony, ve fokusu se roztáhne s popisky přes obsah (jako web). */
@Composable
private fun Rail(nav: Nav, loggedIn: Boolean, onFocus: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxHeight()
            .width(if (expanded) 260.dp else D.gutter)
            .background(if (expanded) Brush.horizontalGradient(0f to Color(0xF2050505), 0.75f to Color(0xB3050505), 1f to Color.Transparent) else Brush.horizontalGradient(0f to C.bg, 0.8f to Color(0xE6050505), 1f to Color.Transparent))
            .onFocusChanged { expanded = it.hasFocus; onFocus(it.hasFocus) }
            // Do lišty se vstupuje vždy na vybranou záložku.
            .focusProperties { onEnter = { nav.railFocus.requestFocus() } }
            .focusGroup(),
    ) {
        Ico(R.drawable.ic_play, C.accent, 22.dp, Modifier.padding(start = 21.dp, top = 26.dp))
        Column(
            Modifier.padding(start = 12.dp).align(Alignment.CenterStart),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Tab.entries.forEach { tab ->
                RailItem(tab, nav.tab == tab, expanded, if (tab == nav.tab) Modifier.focusRequester(nav.railFocus) else Modifier) {
                    nav.tab = tab
                }
            }
        }
    }
}

@Composable
private fun RailItem(tab: Tab, selected: Boolean, expanded: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) C.focus else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 8.dp)
            .animateContentSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Ico(tab.icon, if (focused) Color(0xFF0A0A0A) else if (selected) C.ink else C.ink3, 20.dp)
            // Vybraná záložka: oranžová čárka vlevo, jako na webu.
            if (selected && !focused) Box(Modifier.align(Alignment.CenterStart).padding(end = 0.dp).offset(x = (-9).dp).width(3.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(C.accent))
        }
        AnimatedVisibility(expanded, enter = fadeIn(), exit = fadeOut()) {
            Row {
                Spacer(Modifier.width(12.dp))
                Txt(tab.label, T.button, color = if (focused) Color(0xFF0A0A0A) else if (selected) C.ink else C.ink2)
                Spacer(Modifier.width(8.dp))
            }
        }
    }
}

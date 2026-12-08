@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.github.oondraa.opensosactv.ui

import android.app.Activity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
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
    /** Obsah záložky (skupina fokusu); vstup do něj vrátí fokus tam, kde naposled byl. */
    val content = FocusRequester()
    var contentFocusTick by mutableStateOf(0)

    /** Fokus z lišty do obsahu. Po přepnutí záložky až po vykreslení nové obrazovky. */
    fun focusContent() { contentFocusTick++ }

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
    var askExit by remember { mutableStateOf(false) }

    // Zpět: z obrazovky nad lištou o krok zpět; na kartě → lišta; na liště mimo Domů → Domů; jinak konec.
    BackHandler {
        when {
            nav.stack.isNotEmpty() -> nav.stack.removeAt(nav.stack.lastIndex)
            !railFocused -> runCatching { nav.railFocus.requestFocus() }
            nav.tab != Tab.HOME -> nav.tab = Tab.HOME
            else -> askExit = true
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
                val focusManager = LocalFocusManager.current
                LaunchedEffect(nav.contentFocusTick) {
                    if (nav.contentFocusTick == 0) return@LaunchedEffect
                    // Nová obrazovka může mít karty až po načtení, proto pár pokusů.
                    repeat(25) {
                        withFrameNanos { }
                        runCatching { nav.content.requestFocus() }
                        withFrameNanos { }
                        if (!railFocused) return@LaunchedEffect
                        delay(80)
                    }
                }
                holder.SaveableStateProvider("tab-${nav.tab}") {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .focusRequester(nav.content)
                            .focusRestorer()
                            // Šipka doleva, když už v obsahu nikam nevede, skočí na lištu.
                            .onKeyEvent {
                                if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionLeft) {
                                    if (!focusManager.moveFocus(FocusDirection.Left)) runCatching { nav.railFocus.requestFocus() }
                                    true
                                } else false
                            }
                            .focusGroup(),
                    ) {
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
                Rail(nav, account.name?.take(1)?.uppercase(), onFocus = { railFocused = it })
            }
        }
    }
    // Úvodní obrazovka: aspoň do konce animace, pak dokud se nenačte Domů (nejdéle pár sekund).
    var splash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1600)
        var waited = 0
        while (home.rows == null && home.error == null && waited < 6000) { delay(100); waited += 100 }
        splash = false
    }
    AnimatedVisibility(splash, enter = fadeIn(tween(0)), exit = fadeOut(tween(500)) + scaleOut(tween(700), targetScale = 1.06f)) { Splash() }
    if (askExit) ExitDialog(onExit = { activity?.finish() }, onStay = { askExit = false })
    }
    // Po přihlášení nebo odhlášení se Domů načte znovu.
    LaunchedEffect(account) { home.rows = null; home.hero = null; home.focusRow = 0; home.focusItem = 0 }
}

/**
 * Lišta vlevo jako na webu: sbalená jen ikony bez pozadí, s fokusem se rozbalí
 * s názvy a obsah za ní ztmavne. Rozbalení je jen průhlednost a posun, nic se
 * znovu neměří, takže na slabé krabičce neškube.
 */
@Composable
private fun Rail(nav: Nav, initial: String?, onFocus: (Boolean) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val p by animateFloatAsState(if (expanded) 1f else 0f, tween(220), label = "rail")
    Box(Modifier.fillMaxHeight().width(RAIL_OPEN)) {
        // Ztmavení obsahu za rozbalenou lištou.
        Box(
            Modifier.fillMaxHeight().width(RAIL_OPEN + 120.dp)
                .graphicsLayer { alpha = p }
                .background(Brush.horizontalGradient(0f to Color(0xF7050505), 0.55f to Color(0xEB050505), 1f to Color.Transparent)),
        )
        Column(
            Modifier
                .fillMaxHeight()
                .padding(start = 30.dp, top = 26.dp, bottom = 26.dp)
                .onFocusChanged { expanded = it.hasFocus; onFocus(it.hasFocus) }
                // Do lišty se vstupuje vždy na vybranou záložku, ven šipkou doprava do obsahu.
                .focusProperties {
                    onEnter = { nav.railFocus.requestFocus() }
                }
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionRight) { nav.focusContent(); true } else false
                }
                .focusGroup(),
        ) {
            Row(Modifier.padding(start = 4.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                LogoMark(Modifier.size(28.dp))
                Row(Modifier.padding(start = 12.dp).graphicsLayer { alpha = p; translationX = (1 - p) * -12f }) {
                    Txt("Open", T.title.copy(fontWeight = FontWeight.Normal), color = C.ink2)
                    Txt("Sosac", T.title)
                }
            }
            Spacer(Modifier.weight(1f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Tab.entries.filter { it != Tab.PROFILE }.forEach { tab -> RailItem(nav, tab, p) { Ico(tab.icon, it, 21.dp) } }
            }
            Spacer(Modifier.weight(1f))
            RailItem(nav, Tab.PROFILE, p) { ink ->
                if (initial == null) Ico(R.drawable.ic_user, ink, 21.dp) else Box(Modifier.size(22.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFFFF7A45), Color(0xFFC2185B)))), Alignment.Center) {
                    Txt(initial, T.small.copy(fontWeight = FontWeight.SemiBold, color = Color.White))
                }
            }
        }
    }
}

private val RAIL_OPEN = 232.dp

@Composable
private fun RailItem(nav: Nav, tab: Tab, p: Float, icon: @Composable (Color) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val selected = nav.tab == tab
    val ink = if (focused) Color(0xFF0A0A0A) else if (selected) C.ink else C.ink2
    Row(
        (if (selected) Modifier.focusRequester(nav.railFocus) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer { val k = if (focused) 1.04f else 1f; scaleX = k; scaleY = k }
            .height(42.dp)
            // Sbalená je položka jen ikona: šipka doleva z obsahu ji pak spolehlivě najde.
            .width(42.dp + (RAIL_OPEN - 42.dp - 44.dp) * p)
            .clip(CircleShape)
            .background(if (focused) C.ink else Color.Transparent)
            .drawBehind {
                if (selected) drawRoundRect(
                    if (focused) Color(0xFF0A0A0A) else C.accent,
                    topLeft = Offset(2.dp.toPx(), size.height / 2 - 6.dp.toPx()),
                    size = Size(2.5.dp.toPx(), 12.dp.toPx()),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                )
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                nav.tab = tab
                nav.focusContent()
            }
            .padding(start = 10.5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(22.dp), Alignment.Center) { icon(ink) }
        Txt(tab.label, T.button.copy(fontWeight = FontWeight.Medium), Modifier.padding(start = 14.dp).graphicsLayer { alpha = p; translationX = (1 - p) * -10f }, color = ink, maxLines = 1)
    }
}

/** Značka z webu: přerušený kroužek s přechodem a bílý trojúhelník. */
@Composable
fun LogoMark(modifier: Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 64f
        val brush = Brush.linearGradient(listOf(Color(0xFFFFB347), Color(0xFFFF5A36), Color(0xFFE0245E)), Offset.Zero, Offset(size.width, size.height))
        // strokeDasharray 117 21 na kružnici r=22 (obvod 138): oblouk 305°, mezera začíná na -50°.
        drawArc(brush, startAngle = -50f, sweepAngle = 305f, useCenter = false,
            topLeft = Offset(10 * u, 10 * u), size = Size(44 * u, 44 * u), style = Stroke(7 * u, cap = StrokeCap.Round))
        val tri = Path().apply { moveTo(27.5f * u, 22.75f * u); lineTo(41.25f * u, 32 * u); lineTo(27.5f * u, 41.25f * u); close() }
        drawPath(tri, Color.White)
        drawPath(tri, Color.White, style = Stroke(2.75f * u, join = StrokeJoin.Round))
    }
}

/** Zavřít aplikaci? Fokus rovnou na Zavřít, takže stačí ještě jednou OK. */
@Composable
private fun ExitDialog(onExit: () -> Unit, onStay: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onStay) {
        val ok = remember { androidx.compose.ui.focus.FocusRequester() }
        LaunchedEffect(Unit) { delay(30); runCatching { ok.requestFocus() } }
        androidx.compose.foundation.layout.Column(
            Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(D.radiusLg))
                .background(Color(0xFF1C1C1E)).padding(horizontal = 36.dp, vertical = 28.dp),
        ) {
            Txt("Zavřít OpenSosacTV?", T.title)
            androidx.compose.foundation.layout.Spacer(Modifier.height(20.dp))
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                Pill("Zavřít", onExit, Modifier.focusRequester(ok), primary = true)
                Pill("Zůstat", onStay)
            }
        }
    }
}

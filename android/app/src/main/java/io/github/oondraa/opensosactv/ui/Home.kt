package io.github.oondraa.opensosactv.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.oondraa.opensosactv.api.Title
import io.github.oondraa.opensosactv.data.Repo
import io.github.oondraa.opensosactv.data.Row
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ROWS_TOP = 236.dp
private val HERO_H = 190.dp

/** Stav Domů žije v Root, takže po návratu z detailu se nic nenačítá znovu a fokus je tam, kde byl. */
class HomeModel(private val repo: Repo) {
    var rows by mutableStateOf<List<Row>?>(null)
    var error by mutableStateOf<String?>(null)
    var hero by mutableStateOf<Title?>(null)
    var heroReason by mutableStateOf<String?>(null)
    var focusRow = 0
    var focusItem = 0
    var loadedFor: String? = null

    suspend fun load(force: Boolean = false) {
        val who = repo.account.value.name ?: "anon"
        if (!force && rows != null && loadedFor == who) return
        error = null
        try {
            val r = repo.homeRows()
            rows = r
            loadedFor = who
            if (hero == null) r.firstOrNull()?.let { hero = it.items.firstOrNull(); heroReason = it.reasons?.firstOrNull() }
        } catch (e: Exception) {
            error = e.message ?: "Nepodařilo se načíst"
        }
    }
}

/** Fokusovaná položka se v řadě zarovná k levému okraji obsahu (jako Netflix). */
@OptIn(ExperimentalFoundationApi::class)
fun pivot(px: Float) = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = offset - px
}

/**
 * Posun jen o tolik, aby byl fokus celý vidět (s okrajem). Compose na TV jinak
 * centruje fokus na třetinu obrazovky a obrazovky skáčou.
 */
@OptIn(ExperimentalFoundationApi::class)
fun minimalScroll(marginPx: Float) = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val start = offset - marginPx
        val end = offset + size + marginPx
        return when {
            start < 0 -> start
            end > containerSize -> if (size + 2 * marginPx > containerSize) start else end - containerSize
            else -> 0f
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(model: HomeModel, nav: Nav) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { model.load() }

    val rows = model.rows
    Box(Modifier.fillMaxSize().background(C.bg)) {
        Hero(model.hero, model.heroReason)
        when {
            rows == null && model.error != null -> ErrorBox(model.error!!, { scope.launch { model.load(true) } })
            rows == null -> Loading()
            else -> HomeRows(rows, model, nav)
        }
    }
}

@Composable
private fun Hero(item: Title?, reason: String?) {
    // Krátké zpoždění: při rychlém projíždění se obrázek nemění s každou kartou.
    var shown by remember { mutableStateOf(item) }
    LaunchedEffect(item) {
        delay(140)
        shown = item
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(shown, transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(420)) }, label = "hero",
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.74f).height(400.dp)) { it ->
            Box(Modifier.fillMaxSize()) {
                Img(it?.backdrop ?: it?.poster, Modifier.fillMaxSize(), 1280, 720)
            }
        }
        Scrims()
        val it = shown ?: return
        // Pevná výška nad řadami: dlouhý název ani popis nikdy nevlezou do nadpisu řady.
        Column(Modifier.padding(start = D.gutter, top = 34.dp).widthIn(max = 560.dp).height(HERO_H).clipToBounds()) {
            if (!reason.isNullOrEmpty()) {
                Box(Modifier.clip(CircleShape).background(C.accentSoft).padding(horizontal = 9.dp, vertical = 3.dp)) {
                    Txt(reason, T.small.copy(color = C.ink))
                }
                Spacer(Modifier.height(8.dp))
            }
            // Dlouhé názvy menším písmem, vždy na jeden řádek.
            Txt(it.displayTitle, if (it.displayTitle.length > 22) T.displaySm else T.display, maxLines = 1)
            Spacer(Modifier.height(8.dp))
            MetaLine(it)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                it.languages.distinctBy { l -> languageLabel(l) }.take(3).forEach { l -> Tag(languageLabel(l)) }
                Txt(it.genres.take(3).joinToString(", "), T.meta)
            }
            Spacer(Modifier.height(10.dp))
            // Popis dostane jen zbývající místo a zkrátí se trojtečkou.
            Txt(it.description ?: "", T.body, Modifier.weight(1f, fill = false), maxLines = 3)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeRows(rows: List<Row>, model: HomeModel, nav: Nav) {
    val listState = rememberLazyListState(model.focusRow)
    val scope = rememberCoroutineScope()
    val restore = remember { FocusRequester() }
    val gutterPx = with(LocalDensity.current) { D.gutter.toPx() }
    // Aktivní řada drží pevné místo: nad kartou zůstane vidět nadpis řady.
    val rowTopPx = with(LocalDensity.current) { 38.dp.toPx() }

    LaunchedEffect(rows) {
        // Návrat na Domů: fokus na poslední kartu.
        delay(50)
        runCatching { restore.requestFocus() }
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides pivot(rowTopPx)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(top = ROWS_TOP),
            contentPadding = PaddingValues(bottom = 300.dp),
        ) {
            itemsIndexed(rows, key = { _, r -> r.id }) { ri, row ->
                Column(Modifier.padding(bottom = 6.dp)) {
                    Txt(row.title, T.title, Modifier.padding(start = D.gutter, bottom = 8.dp))
                    val rowState = rememberLazyListState(if (ri == model.focusRow) model.focusItem else 0)
                    CompositionLocalProvider(LocalBringIntoViewSpec provides pivot(gutterPx)) {
                        LazyRow(
                            state = rowState,
                            contentPadding = PaddingValues(start = D.gutter, end = 200.dp, top = 8.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(D.rowGap),
                        ) {
                            itemsIndexed(row.items, key = { _, t -> t.key }) { ii, item ->
                                val req = if (ri == model.focusRow && ii == model.focusItem) Modifier.focusRequester(restore) else Modifier
                                val onFocus = {
                                    model.focusRow = ri
                                    model.focusItem = ii
                                    model.hero = item
                                    model.heroReason = row.reasons?.getOrNull(ii)
                                }
                                val onClick = { if (row.play && item.isPlayable) nav.play(item) else nav.detail(item) }
                                if (row.wide) WideCard(item, onFocus, onClick, req) else PosterCard(item, onFocus, onClick, req)
                            }
                        }
                    }
                }
            }
        }
    }
}

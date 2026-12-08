package io.github.oondraa.opensosactv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.oondraa.opensosactv.R
import io.github.oondraa.opensosactv.api.Kind
import io.github.oondraa.opensosactv.api.Normalize
import io.github.oondraa.opensosactv.api.Season
import io.github.oondraa.opensosactv.api.Title
import io.github.oondraa.opensosactv.data.Repo
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(repo: Repo, initial: Title, nav: Nav) {
    var item by remember { mutableStateOf(initial) }
    var seasons by remember { mutableStateOf<List<Season>?>(null) }
    var seasonIdx by remember { mutableStateOf(0) }
    var similar by remember { mutableStateOf<List<Title>>(emptyList()) }
    var queued by remember { mutableStateOf<Boolean?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    val account by repo.account.collectAsState()
    val scope = rememberCoroutineScope()
    val playFocus = remember { FocusRequester() }

    suspend fun load() {
        loading = true
        error = null
        try {
            coroutineScope {
                val sim = async { runCatching { repo.similar(initial) }.getOrDefault(emptyList()) }
                val q = async { runCatching { repo.queueKeys() }.getOrNull() }
                if (initial.kind == Kind.SERIAL) {
                    val (s, eps) = repo.serial(initial.id, if (initial.genres.isNotEmpty()) initial else null)
                    item = s
                    seasons = eps
                    val cont = Normalize.continueEpisode(eps)
                    seasonIdx = eps.indexOfFirst { it.number == cont?.season }.coerceAtLeast(0)
                } else {
                    item = runCatching { repo.movie(initial.id) }.getOrDefault(initial)
                }
                similar = sim.await()
                queued = q.await()?.contains(item.key)
            }
        } catch (e: Exception) {
            error = e.message ?: "Nepodařilo se načíst"
        }
        loading = false
    }

    LaunchedEffect(initial.key) { load() }
    LaunchedEffect(loading) {
        if (!loading) {
            delay(30)
            runCatching { playFocus.requestFocus() }
        }
    }

    val eps = seasons
    val continueEp = eps?.let { Normalize.continueEpisode(it) }
    val playTarget: Title? = if (item.kind == Kind.SERIAL) continueEp else item
    val resume = playTarget?.let { Normalize.resumePosition(it) } ?: 0
    val listState = rememberLazyListState()

    Box(Modifier.fillMaxSize().background(C.bg)) {
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.74f).height(420.dp)) {
            Img(item.backdrop ?: item.poster, Modifier.fillMaxSize(), 1280, 720)
        }
        Scrims()

        if (error != null && eps == null && item.kind == Kind.SERIAL) {
            ErrorBox(error!!, { scope.launch { load() } })
            return@Box
        }

        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
            item(key = "head") {
                Column(Modifier.padding(start = D.gutter, top = 60.dp, end = 40.dp).widthIn(max = 620.dp)) {
                    Txt(item.displayTitle, T.display, maxLines = 2)
                    item.originalTitle?.let { Txt(it, T.meta, color = C.ink3, modifier = Modifier.padding(top = 4.dp)) }
                    Spacer(Modifier.height(10.dp))
                    MetaLine(item)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        item.languages.distinctBy { languageLabel(it) }.take(4).forEach { Tag(languageLabel(it)) }
                        Txt(item.genres.take(3).joinToString(", "), T.meta)
                    }
                    Spacer(Modifier.height(10.dp))
                    Txt(item.description ?: "", T.body, maxLines = 4)
                    Spacer(Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val playLabel = when {
                            loading && playTarget == null -> "Načítám…"
                            playTarget == null -> "Nedostupné"
                            item.kind == Kind.SERIAL && resume > 0 -> "Pokračovat ${Normalize.episodeCode(playTarget.season, playTarget.episode)}"
                            item.kind == Kind.SERIAL -> "Přehrát ${Normalize.episodeCode(playTarget.season, playTarget.episode)}"
                            resume > 0 -> "Pokračovat"
                            else -> "Přehrát"
                        }
                        Pill(playLabel, { playTarget?.let { nav.play(it, eps) } }, Modifier.focusRequester(playFocus), icon = R.drawable.ic_play, primary = true,
                            onFocus = { scope.launch { listState.animateScrollToItem(0) } })
                        if (resume > 0 && playTarget != null) {
                            Pill("Od začátku", { nav.play(playTarget, eps, fromStart = true) }, icon = R.drawable.ic_arrow_counter_clockwise)
                        }
                        if (account.sosacLoggedIn && queued != null) {
                            Pill(if (queued == true) "V seznamu" else "Chci vidět", {
                                val next = queued != true
                                queued = next
                                scope.launch { runCatching { repo.setQueued(item, next) }.onFailure { queued = !next } }
                            }, icon = if (queued == true) R.drawable.ic_check else R.drawable.ic_plus)
                        }
                    }
                    playTarget?.let { t ->
                        remaining(t)?.let { Txt(if (item.kind == Kind.SERIAL) "${t.episodeTitle} · $it" else it, T.meta, Modifier.padding(top = 12.dp)) }
                    }
                    val facts = listOfNotNull(
                        item.directors.takeIf { it.isNotEmpty() }?.let { "Režie: ${it.take(2).joinToString(", ")}" },
                        item.cast.takeIf { it.isNotEmpty() }?.let { "Hrají: ${it.take(5).joinToString(", ")}" },
                        item.countries.takeIf { it.isNotEmpty() }?.let { it.joinToString(", ") },
                    )
                    if (facts.isNotEmpty()) Txt(facts.joinToString("\n"), T.small.copy(color = C.ink3), Modifier.padding(top = 12.dp), maxLines = 3)
                }
            }

            if (eps != null && eps.isNotEmpty()) {
                item(key = "seasons") {
                    Column(Modifier.padding(top = 26.dp)) {
                        Row(Modifier.padding(start = D.gutter, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
                            Txt("Epizody", T.title.copy(fontSize = T.displaySm.fontSize * 0.7f))
                            Txt("  ${eps.sumOf { it.episodes.size }} dílů", T.meta, color = C.ink3)
                        }
                        if (eps.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = D.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(eps.size) { i ->
                                Pill("${eps[i].number}. série", { seasonIdx = i }, selected = i == seasonIdx, onFocus = { seasonIdx = i })
                            }
                        }
                    }
                }
                val season = eps.getOrNull(seasonIdx) ?: eps.first()
                items(season.episodes, key = { "ep-${it.id}" }) { ep ->
                    EpisodeRow(ep, ep.key == continueEp?.key) { nav.play(ep, eps) }
                }
            }

            if (similar.isNotEmpty()) {
                item(key = "similar") {
                    Column(Modifier.padding(top = 28.dp)) {
                        Txt(if (item.kind == Kind.SERIAL) "Podobné seriály" else "Podobné filmy", T.title, Modifier.padding(start = D.gutter, bottom = 8.dp))
                        LazyRow(contentPadding = PaddingValues(start = D.gutter, end = 120.dp, top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(D.rowGap)) {
                            items(similar, key = { it.key }) { s -> PosterCard(s, {}, { nav.detail(s) }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(ep: Title, current: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(D.radiusLg)
    Row(
        Modifier
            .padding(start = D.gutter - 8.dp, end = 48.dp, top = 4.dp)
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) Color(0x29FFFFFF) else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt("${ep.episode}", T.title.copy(fontSize = T.displaySm.fontSize * 0.75f), Modifier.width(36.dp), color = if (focused || current) C.ink else C.ink3)
        Box(Modifier.width(120.dp).height(68.dp).clip(RoundedCornerShape(D.radius)).background(C.raise)
            .border(if (focused) BorderStroke(2.dp, C.focus) else BorderStroke(1.dp, C.hair), RoundedCornerShape(D.radius))) {
            Img(ep.thumbnail ?: ep.backdrop, Modifier.fillMaxSize(), 240, 136)
            if (focused) Box(Modifier.align(Alignment.Center).size(28.dp).clip(CircleShape).background(Color(0xB3000000)), Alignment.Center) {
                Ico(R.drawable.ic_play, C.ink, 13.dp)
            }
            ProgressBar(ep, Modifier.align(Alignment.BottomCenter).padding(6.dp))
        }
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(ep.episodeTitle ?: "Epizoda ${ep.episode}", T.title.copy(fontSize = T.button.fontSize * 1.15f), Modifier.weight(1f), color = if (focused) C.ink else C.ink2)
                durationLabel(ep.duration)?.let { Txt(it, T.meta, color = C.ink3) }
            }
            val status = when {
                ep.watch.finished -> "Zhlédnuto"
                current && (ep.watch.position ?: 0) > 0 -> remaining(ep) ?: "Rozkoukáno"
                current -> "Další na řadě"
                else -> null
            }
            status?.let { Txt(it, T.small, color = if (ep.watch.finished) C.ok else C.accent, modifier = Modifier.padding(top = 2.dp)) }
            Txt(ep.description ?: "", T.small.copy(color = C.ink3), Modifier.padding(top = 3.dp), maxLines = 2)
        }
    }
}

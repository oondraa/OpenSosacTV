package io.github.oondraa.opensosactv.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.oondraa.opensosactv.R
import io.github.oondraa.opensosactv.api.Kind
import io.github.oondraa.opensosactv.api.Page
import io.github.oondraa.opensosactv.api.Title
import io.github.oondraa.opensosactv.data.Genres
import io.github.oondraa.opensosactv.data.Repo
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class Filter(val id: String, val label: String, val genre: Boolean = false)

private val PRESETS = listOf(Filter("popular", "Populární"), Filter("top-rated", "Nejlépe hodnocené"), Filter("last-added", "Nově přidané"))

/** Filmy / Seriály: filtry nahoře, mřížka plakátů, další stránky se načítají samy. */
@Composable
fun BrowseScreen(repo: Repo, kind: Kind, nav: Nav) {
    val filters = remember { PRESETS + Genres.BROWSE.map { Filter(it, Genres.LABELS.getValue(it), true) } }
    var filter by rememberSaveable(kind) { mutableStateOf(0) }
    val items = remember(kind, filter) { mutableStateListOf<Title>() }
    var page by remember(kind, filter) { mutableStateOf(0) }
    var hasMore by remember(kind, filter) { mutableStateOf(true) }
    var loading by remember(kind, filter) { mutableStateOf(false) }
    var error by remember(kind, filter) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()

    suspend fun more() {
        if (loading || !hasMore) return
        loading = true
        try {
            val f = filters[filter]
            val p: Page = if (f.genre) repo.genre(kind, f.id, page + 1)
            else if (kind == Kind.MOVIE) repo.movies(f.id, page + 1) else repo.serials(f.id, page + 1)
            val known = items.map { it.key }.toHashSet()
            items.addAll(p.items.filter { it.key !in known })
            page = p.page
            hasMore = p.hasMore
        } catch (e: Exception) {
            error = e.message
        }
        loading = false
    }

    LaunchedEffect(kind, filter) { more() }
    LaunchedEffect(grid, kind, filter) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (last >= items.size - 12) more()
        }
    }

    Column(Modifier.fillMaxSize().background(C.bg).padding(top = 32.dp)) {
        Txt(if (kind == Kind.MOVIE) "Filmy" else "Seriály", T.displaySm, Modifier.padding(start = D.gutter))
        Spacer(Modifier.height(14.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = D.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filters.size) { i -> Pill(filters[i].label, { filter = i }, selected = i == filter) }
        }
        Spacer(Modifier.height(10.dp))
        when {
            items.isEmpty() && error != null -> ErrorBox(error!!, { error = null; scope.launch { more() } })
            items.isEmpty() && loading -> Loading()
            else -> PosterGrid(items, nav, grid)
        }
    }
}

@Composable
private fun PosterGrid(items: List<Title>, nav: Nav, state: androidx.compose.foundation.lazy.grid.LazyGridState = rememberLazyGridState()) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(D.posterW),
        state = state,
        contentPadding = PaddingValues(start = D.gutter, end = 40.dp, top = 10.dp, bottom = 60.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        itemsIndexed(items, key = { _, t -> t.key }) { _, t -> PosterCard(t, {}, { nav.detail(t) }) }
    }
}

/** Textové pole pro ovladač: klávesnice se otevře až stiskem OK, šipky z pole normálně odejdou. */
@Composable
fun TvField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = T.title.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
        cursorBrush = SolidColor(C.accent),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Text, imeAction = imeAction, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onAny = { keyboard?.hide(); onDone() }),
        modifier = modifier
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) keyboard?.hide() }
            .onPreviewKeyEvent {
                // Šipky sem dojdou jen se zavřenou klávesnicí (otevřenou je ovládá ona):
                // pak mají přesouvat fokus, ne kurzor, jinak z políčka nejde odejít.
                val dir = when (it.key) {
                    Key.DirectionLeft -> FocusDirection.Left
                    Key.DirectionRight -> FocusDirection.Right
                    Key.DirectionUp -> FocusDirection.Up
                    Key.DirectionDown -> FocusDirection.Down
                    else -> null
                }
                when {
                    dir != null -> { if (it.type == KeyEventType.KeyDown) focusManager.moveFocus(dir); true }
                    it.type == KeyEventType.KeyUp && (it.key == Key.DirectionCenter || it.key == Key.Enter) -> { keyboard?.show(); true }
                    else -> false
                }
            },
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().clip(CircleShape)
                    .background(if (focused) Color(0x33FFFFFF) else Color(0x14FFFFFF))
                    .border(2.dp, if (focused) C.focus else C.hair, CircleShape)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                if (value.isEmpty()) Txt(placeholder, T.title.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = C.ink3)
                inner()
            }
        },
    )
}

@Composable
fun SearchScreen(repo: Repo, nav: Nav) {
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Title>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }

    LaunchedEffect(Unit) { delay(50); runCatching { field.requestFocus() } }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) { results = emptyList(); return@LaunchedEffect }
        delay(350)
        searching = true
        results = runCatching {
            kotlinx.coroutines.coroutineScope {
                val m = async { repo.search(Kind.MOVIE, q).items }
                val s = async { repo.search(Kind.SERIAL, q).items }
                // Přesnější shody napřed, filmy a seriály promíchané.
                (m.await() + s.await()).sortedByDescending { score(it, q) }
            }
        }.getOrDefault(emptyList())
        searching = false
    }

    var az by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(C.bg).padding(top = 32.dp)) {
        Txt(if (az) "Podle abecedy" else "Hledat", T.displaySm, Modifier.padding(start = D.gutter))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.padding(start = D.gutter), verticalAlignment = Alignment.CenterVertically) {
            if (!az) {
                TvField(query, { query = it }, "Název filmu nebo seriálu", Modifier.width(480.dp).focusRequester(field), imeAction = ImeAction.Search)
                Spacer(Modifier.width(12.dp))
            }
            // Přepínač vpravo vedle hledání: procházení podle písmen.
            Pill(if (az) "Hledat podle názvu" else "A–Z", { az = !az }, icon = if (az) R.drawable.ic_magnifying_glass else R.drawable.ic_sliders_horizontal)
        }
        Spacer(Modifier.height(8.dp))
        if (az) {
            AzBrowser(repo, nav)
        } else when {
            searching && results.isEmpty() -> Loading()
            query.trim().length >= 2 && results.isEmpty() -> Txt("Nic nenalezeno", T.meta, Modifier.padding(start = D.gutter, top = 20.dp))
            else -> PosterGrid(results, nav)
        }
    }
}

private val LETTERS = listOf("0–9") + ('A'..'Z').map { it.toString() }

/** Abecední výpis: Filmy/Seriály, řada písmen (vybírá se OK), mřížka se stránkováním. */
@Composable
private fun AzBrowser(repo: Repo, nav: Nav) {
    var kind by rememberSaveable { mutableStateOf(Kind.MOVIE) }
    var letter by rememberSaveable { mutableStateOf("A") }
    val items = remember(kind, letter) { mutableStateListOf<Title>() }
    var page by remember(kind, letter) { mutableStateOf(0) }
    var hasMore by remember(kind, letter) { mutableStateOf(true) }
    var loading by remember(kind, letter) { mutableStateOf(false) }
    var error by remember(kind, letter) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()

    suspend fun more() {
        if (loading || !hasMore) return
        loading = true
        try {
            val p = repo.az(kind, if (letter == "0–9") "0" else letter, page + 1)
            val known = items.map { it.key }.toHashSet()
            items.addAll(p.items.filter { it.key !in known })
            page = p.page
            hasMore = p.hasMore
        } catch (e: Exception) {
            error = e.message
        }
        loading = false
    }

    LaunchedEffect(kind, letter) { more() }
    LaunchedEffect(grid, kind, letter) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (last >= items.size - 12) more()
        }
    }

    Column {
        Spacer(Modifier.height(6.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = D.gutter), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            item { Pill("Filmy", { kind = Kind.MOVIE }, selected = kind == Kind.MOVIE) }
            item { Pill("Seriály", { kind = Kind.SERIAL }, selected = kind == Kind.SERIAL) }
            item { Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(22.dp).background(C.hairStrong)) }
            items(LETTERS) { l -> Pill(l, { letter = l }, selected = l == letter) }
        }
        Spacer(Modifier.height(10.dp))
        when {
            items.isEmpty() && error != null -> ErrorBox(error!!, { error = null; scope.launch { more() } })
            items.isEmpty() && loading -> Loading()
            items.isEmpty() -> Txt("Na tohle písmeno tu nic není.", T.meta, Modifier.padding(start = D.gutter, top = 20.dp))
            else -> PosterGrid(items, nav, grid)
        }
    }
}

private fun score(t: Title, q: String): Int {
    val a = t.title.lowercase()
    val b = q.lowercase()
    return when {
        a == b -> 3
        a.startsWith(b) -> 2
        b in a -> 1
        else -> 0
    } * 100 + (t.ratings.csfdVotes ?: 0).coerceAtMost(99)
}

/** Můj seznam: rozkoukané, chci vidět, dokoukané (účet Sosáč). */
@Composable
fun MyListScreen(repo: Repo, nav: Nav) {
    val account by repo.account.collectAsState()
    var rows by remember { mutableStateOf<List<Pair<String, List<Title>>>?>(null) }
    LaunchedEffect(account) {
        if (!account.sosacLoggedIn) return@LaunchedEffect
        val h = repo.history()
        rows = listOf("Rozkoukané" to h.unfinished, "Chci vidět" to h.queue, "Dokoukané" to h.finished).filter { it.second.isNotEmpty() }
    }
    Column(Modifier.fillMaxSize().background(C.bg).padding(top = 32.dp)) {
        Txt("Můj seznam", T.displaySm, Modifier.padding(start = D.gutter))
        when {
            !account.sosacLoggedIn -> Column(Modifier.padding(start = D.gutter, top = 20.dp)) {
                Txt("Seznam se ukládá na účet. Přihlas se v Profilu.", T.body)
                Spacer(Modifier.height(14.dp))
                Pill("Přihlásit", { nav.tab = Tab.PROFILE }, icon = R.drawable.ic_sign_in)
            }
            rows == null -> Loading()
            rows!!.isEmpty() -> Txt("Zatím tu nic není. Přidej si tituly přes Chci vidět.", T.body, Modifier.padding(start = D.gutter, top = 20.dp))
            else -> LazyColumn(contentPadding = PaddingValues(top = 16.dp, bottom = 60.dp)) {
                items(rows!!, key = { it.first }) { (title, list) ->
                    Column(Modifier.padding(bottom = 8.dp)) {
                        Txt(title, T.title, Modifier.padding(start = D.gutter, bottom = 6.dp))
                        LazyRow(contentPadding = PaddingValues(start = D.gutter, end = 120.dp, top = 8.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(D.rowGap)) {
                            items(list, key = { it.key }) { t -> PosterCard(t, {}, { nav.detail(t) }) }
                        }
                    }
                }
            }
        }
    }
}

package io.github.oondraa.opensosactv.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import io.github.oondraa.opensosactv.R
import io.github.oondraa.opensosactv.api.Kind
import io.github.oondraa.opensosactv.api.Normalize
import io.github.oondraa.opensosactv.api.Title

@Composable
fun Txt(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 1, color: Color? = null) {
    BasicText(
        text, modifier,
        style = if (color != null) style.copy(color = color) else style,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Ico(@DrawableRes res: Int, tint: Color = C.ink, size: Dp = 20.dp, modifier: Modifier = Modifier) {
    Image(painterResource(res), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

/** Obrázek z webu, zmenšený na velikost karty (slabé krabičky nemají dekódovat plné rozlišení). */
@Composable
fun Img(url: String?, modifier: Modifier, widthPx: Int, heightPx: Int, contentScale: ContentScale = ContentScale.Crop) {
    if (url == null) return
    val ctx = LocalContext.current
    val req = remember(url, widthPx, heightPx) { ImageRequest.Builder(ctx).data(url).size(widthPx, heightPx).build() }
    AsyncImage(req, null, modifier, contentScale = contentScale)
}

@Composable
fun PosterCard(item: Title, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, queued: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.08f else 1f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "s")
    val shape = RoundedCornerShape(D.radius)
    Box(
        modifier
            .width(D.posterW).height(D.posterH)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clip(shape)
            .background(C.raise)
            .border(if (focused) BorderStroke(2.dp, C.focus) else BorderStroke(1.dp, C.hair), shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
    ) {
        Txt(item.displayTitle, T.card, Modifier.align(Alignment.BottomStart).padding(8.dp), maxLines = 3, color = C.ink2)
        Img(item.poster, Modifier.fillMaxSize(), 200, 300)
        ProgressBar(item, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 8.dp))
        if (queued) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp).clip(CircleShape).background(C.accent), Alignment.Center) {
            Ico(R.drawable.ic_check, C.ink, 11.dp)
        }
    }
}

@Composable
fun ProgressBar(item: Title, modifier: Modifier = Modifier) {
    val p = item.watch.progress
    if (p <= 0.01 || item.watch.finished) return
    Box(modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color(0x66FFFFFF))) {
        Box(Modifier.fillMaxWidth(p.toFloat()).height(3.dp).background(C.accent))
    }
}

/** Široká karta (Pokračovat, Nové epizody): náhled 16:9, pod ním název a epizoda. */
@Composable
fun WideCard(item: Title, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "s")
    val shape = RoundedCornerShape(D.radius)
    Column(modifier.width(D.wideW)) {
        Box(
            Modifier
                .width(D.wideW).height(D.wideH)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
                .clip(shape)
                .background(C.raise)
                .border(if (focused) BorderStroke(2.dp, C.focus) else BorderStroke(1.dp, C.hair), shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        ) {
            val img = if (item.kind == Kind.EPISODE) item.thumbnail ?: item.backdrop ?: item.poster else item.backdrop ?: item.poster
            Img(img, Modifier.fillMaxSize(), 384, 216)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color(0xB3000000))))
            if (focused) Box(Modifier.align(Alignment.Center).size(34.dp).clip(CircleShape).background(Color(0xB3000000)), Alignment.Center) {
                Ico(R.drawable.ic_play, C.ink, 16.dp)
            }
            ProgressBar(item, Modifier.align(Alignment.BottomCenter).padding(8.dp))
        }
        Spacer(Modifier.height(6.dp))
        Txt(item.displayTitle, T.card.copy(fontSize = 12.sp), color = if (focused) C.ink else C.ink2)
        val sub = when (item.kind) {
            Kind.EPISODE -> "${Normalize.episodeCode(item.season, item.episode)} · ${item.episodeTitle ?: ""}"
            else -> remaining(item) ?: item.year?.toString() ?: ""
        }
        Txt(sub, T.small, color = C.ink3)
    }
}

fun remaining(item: Title): String? {
    val pos = item.watch.position ?: return null
    val dur = item.duration ?: return null
    val left = (dur - pos) / 60
    if (left <= 0 || pos < 10) return null
    return if (left >= 60) "Zbývá ${left / 60} h ${left % 60} min" else "Zbývá $left min"
}

fun durationLabel(sec: Int?): String? {
    if (sec == null || sec <= 0) return null
    val m = sec / 60
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

fun scoreColor(csfd: Int) = when {
    csfd >= 70 -> C.ok
    csfd >= 50 -> C.mid
    else -> C.ink3
}

/** Řádek „Film · 2026 · 2 h 37 min · 13+ · HD · 85 % ČSFD · 8.4 IMDb“. */
@Composable
fun MetaLine(item: Title, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val parts = listOfNotNull(
            when (item.kind) { Kind.MOVIE -> "Film"; Kind.SERIAL -> "Seriál"; Kind.EPISODE -> "Epizoda" },
            item.year?.toString(),
            if (item.kind == Kind.SERIAL) item.seasonCount?.let { "$it ${if (it == 1) "série" else if (it in 2..4) "série" else "sérií"}" } else durationLabel(item.duration),
        )
        Txt(parts.joinToString("  ·  "), T.meta)
        item.ageRating?.let { Tag("$it+") }
        item.quality?.let { Tag(it.uppercase()) }
        item.ratings.csfd?.let { Txt("$it %", T.meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = scoreColor(it)); Txt("ČSFD", T.small, color = C.ink3) }
        item.ratings.imdb?.let { Txt("%.1f".format(it), T.meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = C.ink); Txt("IMDb", T.small, color = C.ink3) }
    }
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier) {
    Box(modifier.border(1.dp, C.hairStrong, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Txt(text, T.small.copy(color = C.ink2))
    }
}

fun languageLabel(l: io.github.oondraa.opensosactv.api.LanguageTrack): String {
    val a = l.audio.uppercase()
    return when {
        l.subtitles != null -> "$a + ${l.subtitles.uppercase()} titulky"
        a == "CZ" -> "CZ dabing"
        a == "SK" -> "SK dabing"
        else -> "$a zvuk"
    }
}

/** Tlačítko jako na webu: sklo, ve fokusu bílé s černým textem. */
@Composable
fun Pill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    primary: Boolean = false,
    selected: Boolean = false,
    onFocus: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        when {
            focused -> C.focus
            primary -> Color(0x33FFFFFF)
            selected -> Color(0x40FFFFFF)
            else -> Color(0x1FFFFFFF)
        }, label = "bg",
    )
    val fg = if (focused) Color(0xFF0A0A0A) else C.ink
    val scale by animateFloatAsState(if (focused) 1.05f else 1f, label = "s")
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
            .clip(CircleShape)
            .background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = if (icon != null) 16.dp else 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Ico(icon, fg, 16.dp)
        Txt(label, T.button, color = fg)
    }
}

/** Ztmavení zleva a zespodu přes velký obrázek, ať je text čitelný. */
@Composable
fun Scrims(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(Brush.horizontalGradient(0f to C.bg, 0.35f to Color(0xD9050505), 0.7f to Color(0x33050505), 1f to Color.Transparent)))
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x80050505), 0.25f to Color.Transparent, 0.6f to Color(0x99050505), 1f to C.bg)))
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), Alignment.Center) { Txt("Načítám…", T.meta) }
}

@Composable
fun ErrorBox(message: String, onRetry: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Txt(message, T.title, maxLines = 3)
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            Pill("Zkusit znovu", onRetry, icon = R.drawable.ic_arrow_counter_clockwise)
        }
    }
}

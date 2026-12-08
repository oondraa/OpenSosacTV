package io.github.oondraa.opensosactv.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.util.TypedValue
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C as MC
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import io.github.oondraa.opensosactv.R
import io.github.oondraa.opensosactv.api.Http
import io.github.oondraa.opensosactv.api.Kind
import io.github.oondraa.opensosactv.api.Normalize
import io.github.oondraa.opensosactv.api.Season
import io.github.oondraa.opensosactv.api.StreamVariant
import io.github.oondraa.opensosactv.api.SubtitleTrack
import io.github.oondraa.opensosactv.api.Title
import io.github.oondraa.opensosactv.data.Playback
import io.github.oondraa.opensosactv.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

private const val SEEK_MS = 10_000L
private const val SAVE_EVERY_MS = 30_000L
private const val NEXT_COUNTDOWN = 10

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(repo: Repo, item: Title, seasons: List<Season>?, fromStart: Boolean, nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val player = remember {
        ExoPlayer.Builder(ctx).setSeekBackIncrementMs(SEEK_MS).setSeekForwardIncrementMs(SEEK_MS).build().apply { playWhenReady = true }
    }
    var playback by remember { mutableStateOf<Playback?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var warning by remember { mutableStateOf<String?>(null) }
    var subtitle by remember { mutableStateOf<SubtitleTrack?>(null) }
    var variant by remember { mutableStateOf<StreamVariant?>(null) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var controls by remember { mutableStateOf(true) }
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var countdown by remember { mutableIntStateOf(-1) }
    val next = remember(seasons, item) { if (item.kind == Kind.EPISODE && seasons != null) Normalize.nextEpisode(seasons, item) else null }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val current = playback?.item ?: item

    fun poke() { lastInput = System.currentTimeMillis() }
    fun save() {
        val p = playback ?: return
        val sec = (player.currentPosition / 1000).toInt()
        if (sec < 5) return
        val dur = (player.duration / 1000).toInt()
        val finalSec = if (dur > 0 && sec >= dur - 60) dur else sec
        scope.launch { repo.saveWatchingTime(p.item, finalSec) }
    }

    suspend fun start(media: String, sub: SubtitleTrack?, seekSec: Int) {
        val builder = MediaItem.Builder().setUri(media)
        if (sub != null) {
            val file = runCatching { downloadSubtitle(ctx, sub) }.getOrNull()
            if (file != null) {
                builder.setSubtitleConfigurations(listOf(
                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file)).setMimeType(MimeTypes.APPLICATION_SUBRIP)
                        .setLanguage(sub.language.lowercase()).setSelectionFlags(MC.SELECTION_FLAG_DEFAULT).build(),
                ))
            }
        }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(MC.TRACK_TYPE_TEXT, sub == null)
            .setPreferredTextLanguage(sub?.language?.lowercase())
            .build()
        player.setMediaItem(builder.build(), seekSec * 1000L)
        player.prepare()
        player.play()
    }

    LaunchedEffect(item.key) {
        try {
            val p = repo.preparePlayback(item)
            playback = p
            variant = p.variant
            subtitle = p.subtitle
            warning = p.options.warning
            start(p.url, p.subtitle, if (fromStart) 0 else p.resumeAt)
        } catch (e: Exception) {
            error = e.message ?: "Video se nepodařilo spustit."
        }
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (!isPlaying) save()
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED) {
                    save()
                    if (next != null) countdown = NEXT_COUNTDOWN else controls = true
                }
            }
            override fun onPlayerError(e: PlaybackException) {
                error = "Přehrávání selhalo (${e.errorCodeName})."
            }
        }
        player.addListener(listener)
        onDispose {
            save()
            player.removeListener(listener)
            player.release()
        }
    }

    // Čas, ukládání pozice, skrývání ovládání.
    LaunchedEffect(Unit) {
        var lastSave = System.currentTimeMillis()
        while (isActive) {
            position = player.currentPosition.coerceAtLeast(0)
            duration = player.duration.takeIf { it > 0 } ?: 0
            val now = System.currentTimeMillis()
            if (player.isPlaying && now - lastSave > SAVE_EVERY_MS) { save(); lastSave = now }
            if (controls && sheet == null && player.isPlaying && now - lastInput > 4500) {
                controls = false
                runCatching { rootFocus.requestFocus() }
            }
            delay(500)
        }
    }

    LaunchedEffect(countdown) {
        if (countdown < 0) return@LaunchedEffect
        if (countdown == 0) { next?.let { nav.replacePlayer(it, seasons) }; return@LaunchedEffect }
        delay(1000)
        countdown--
    }

    LaunchedEffect(controls) {
        if (controls) { delay(30); runCatching { playFocus.requestFocus() } } else runCatching { rootFocus.requestFocus() }
    }

    BackHandler(enabled = sheet != null || countdown >= 0 || (controls && playing)) {
        when {
            sheet != null -> sheet = null
            countdown >= 0 -> countdown = -1
            else -> controls = false
        }
    }

    fun switchVariant(v: StreamVariant) {
        val at = (player.currentPosition / 1000).toInt()
        sheet = null
        variant = v
        scope.launch {
            try {
                val url = repo.resolve(v)
                val p = playback ?: return@launch
                val sub = if (v.language == p.variant.language) subtitle else io.github.oondraa.opensosactv.api.StreamujClient.pickSubtitle(p.options, v, repo.playPrefs.value.languages.first())
                subtitle = sub
                start(url, sub, at)
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    fun switchSubtitle(s: SubtitleTrack?) {
        sheet = null
        subtitle = s
        val at = (player.currentPosition / 1000).toInt()
        val p = playback ?: return
        scope.launch { runCatching { start(player.currentMediaItem?.localConfiguration?.uri?.toString() ?: p.url, s, at) } }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                poke()
                when (e.key) {
                    Key.MediaPlayPause -> { if (player.isPlaying) player.pause() else player.play(); controls = true; true }
                    Key.MediaPlay -> { player.play(); true }
                    Key.MediaPause -> { player.pause(); controls = true; true }
                    Key.MediaFastForward -> { player.seekForward(); controls = true; true }
                    Key.MediaRewind -> { player.seekBack(); controls = true; true }
                    else -> if (!controls && countdown < 0 && error == null) {
                        when (e.key) {
                            Key.DirectionLeft -> { player.seekBack(); controls = true; true }
                            Key.DirectionRight -> { player.seekForward(); controls = true; true }
                            Key.DirectionCenter, Key.Enter -> { if (player.isPlaying) player.pause() else player.play(); controls = true; true }
                            Key.DirectionUp, Key.DirectionDown -> { controls = true; true }
                            else -> false
                        }
                    } else false
                }
            }
            .focusable(),
    ) {
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    useController = false
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    subtitleView?.apply {
                        setStyle(CaptionStyleCompat(android.graphics.Color.WHITE, 0x8C000000.toInt(), android.graphics.Color.TRANSPARENT,
                            CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW, android.graphics.Color.BLACK, Typeface.DEFAULT_BOLD))
                        setFixedTextSize(TypedValue.COMPLEX_UNIT_DIP, 26f)
                        setBottomPaddingFraction(0.08f)
                    }
                    this.player = player
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (buffering && error == null) Box(Modifier.align(Alignment.Center)) { Txt("Načítám…", T.title) }

        error?.let { msg ->
            Column(Modifier.align(Alignment.Center).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(msg, T.title, maxLines = 4)
                Spacer(Modifier.height(16.dp))
                val back = remember { FocusRequester() }
                LaunchedEffect(Unit) { delay(30); runCatching { back.requestFocus() } }
                Pill("Zpět", { nav.stack.removeAt(nav.stack.lastIndex) }, Modifier.focusRequester(back), icon = R.drawable.ic_caret_left)
            }
            return@Box
        }

        AnimatedVisibility(controls && countdown < 0, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().height(140.dp).background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(220.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))))
                Column(Modifier.padding(start = 48.dp, top = 30.dp)) {
                    Txt(current.displayTitle, T.displaySm)
                    if (current.kind == Kind.EPISODE) Txt("${Normalize.episodeCode(current.season, current.episode)} · ${current.episodeTitle ?: ""}", T.meta)
                    warning?.let { Txt(it, T.meta, Modifier.padding(top = 6.dp), color = C.accent, maxLines = 2) }
                }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 48.dp, vertical = 28.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(clock(position), T.meta, color = C.ink)
                        Box(Modifier.weight(1f).padding(horizontal = 14.dp).height(4.dp).clip(CircleShape).background(Color(0x40FFFFFF))) {
                            if (duration > 0) Box(Modifier.fillMaxWidth((position.toFloat() / duration).coerceIn(0f, 1f)).height(4.dp).background(C.accent))
                        }
                        Txt(if (duration > 0) "-" + clock(duration - position) else "", T.meta)
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        RoundButton(R.drawable.ic_clock_counter_clockwise) { poke(); player.seekBack() }
                        RoundButton(if (playing) R.drawable.ic_pause else R.drawable.ic_play, Modifier.focusRequester(playFocus), big = true) {
                            poke(); if (player.isPlaying) player.pause() else player.play()
                        }
                        RoundButton(R.drawable.ic_clock_clockwise) { poke(); player.seekForward() }
                        Spacer(Modifier.width(12.dp))
                        if (next != null) Pill("Další díl", { save(); nav.replacePlayer(next, seasons) }, icon = R.drawable.ic_skip_forward, onFocus = { poke() })
                        playback?.let { p ->
                            if (p.options.variants.size > 1) Pill(variant?.let { "${it.language} · ${qualityLabel(it.quality)}" } ?: "Zvuk", { poke(); sheet = "variant" },
                                icon = R.drawable.ic_speaker_high, onFocus = { poke() })
                            if (p.options.subtitles.isNotEmpty()) Pill(subtitle?.label ?: "Titulky vyp.", { poke(); sheet = "subs" },
                                icon = R.drawable.ic_subtitles, onFocus = { poke() })
                        }
                    }
                }
            }
        }

        if (sheet != null) {
            val p = playback
            Sheet(if (sheet == "variant") "Zvuk a kvalita" else "Titulky") {
                if (p != null && sheet == "variant") {
                    items(p.options.variants) { v ->
                        SheetItem("${languageName(v.language)} · ${qualityLabel(v.quality)}", v == variant) { switchVariant(v) }
                    }
                } else if (p != null) {
                    item { SheetItem("Vypnuté", subtitle == null) { switchSubtitle(null) } }
                    items(p.options.subtitles) { s -> SheetItem("${s.label} (${s.language})", s == subtitle) { switchSubtitle(s) } }
                }
            }
        }

        if (countdown >= 0 && next != null) {
            NextUp(next, countdown, onPlay = { nav.replacePlayer(next, seasons) }, onCancel = { countdown = -1; controls = true })
        }
    }
}

@Composable
private fun RoundButton(@DrawableRes icon: Int, modifier: Modifier = Modifier, big: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val s = if (big) 56.dp else 44.dp
    Box(
        modifier
            .graphicsLayer { val k = if (focused) 1.1f else 1f; scaleX = k; scaleY = k }
            .size(s)
            .onFocusChanged { focused = it.isFocused }
            .clip(CircleShape)
            .background(if (focused) C.focus else Color(0x33FFFFFF))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Ico(icon, if (focused) Color(0xFF0A0A0A) else C.ink, if (big) 26.dp else 20.dp) }
}

@Composable
private fun Sheet(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val first = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(Color(0x99000000))) {
        Column(
            Modifier.align(Alignment.CenterEnd).padding(28.dp).width(340.dp).clip(RoundedCornerShape(D.radiusLg))
                .background(C.glassStrong).padding(16.dp).focusRequester(first),
        ) {
            Txt(title, T.title, Modifier.padding(start = 8.dp, bottom = 10.dp))
            LazyColumn(Modifier.height(320.dp), content = content)
        }
    }
    LaunchedEffect(Unit) { delay(40); runCatching { first.requestFocus() } }
}

@Composable
private fun SheetItem(label: String, selected: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) C.focus else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(label, T.button, Modifier.weight(1f), color = if (focused) Color(0xFF0A0A0A) else C.ink)
        if (selected) Ico(R.drawable.ic_check, if (focused) Color(0xFF0A0A0A) else C.accent, 16.dp)
    }
}

@Composable
private fun NextUp(next: Title, seconds: Int, onPlay: () -> Unit, onCancel: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xE6000000))))) {
        Column(Modifier.align(Alignment.BottomEnd).padding(48.dp).width(360.dp)) {
            Txt("Další díl za $seconds s", T.meta, color = C.accent)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(D.radius)).background(C.raise)) {
                Img(next.thumbnail ?: next.backdrop, Modifier.fillMaxSize(), 640, 360)
            }
            Spacer(Modifier.height(8.dp))
            Txt("${Normalize.episodeCode(next.season, next.episode)} · ${next.episodeTitle ?: ""}", T.title)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Přehrát hned", onPlay, Modifier.focusRequester(first), icon = R.drawable.ic_play, primary = true)
                Pill("Zrušit", onCancel)
            }
        }
    }
}

private fun clock(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

private fun qualityLabel(q: String) = when (q) { "UHD" -> "4K"; "FHD" -> "Full HD"; else -> q }
private fun languageName(l: String) = when (l.uppercase()) { "CZ" -> "Čeština"; "SK" -> "Slovenština"; "EN" -> "Angličtina"; else -> l }

/** Titulky ze Streamuj bývají ve windows-1250. ExoPlayer chce UTF-8, takže je převedeme do souboru. */
private suspend fun downloadSubtitle(ctx: Context, sub: SubtitleTrack): File = withContext(Dispatchers.IO) {
    val bytes = Http.client.newCall(Request.Builder().url(sub.url).build()).execute().use { it.body?.bytes() ?: ByteArray(0) }
    val text = try {
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        String(bytes, Charset.forName("windows-1250"))
    }.removePrefix("﻿")
    File(ctx.cacheDir, "sub-${sub.url.hashCode()}.srt").apply { writeText(text) }
}

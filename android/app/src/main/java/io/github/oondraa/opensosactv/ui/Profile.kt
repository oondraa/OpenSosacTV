package io.github.oondraa.opensosactv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.oondraa.opensosactv.BuildConfig
import io.github.oondraa.opensosactv.R
import io.github.oondraa.opensosactv.data.Repo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(repo: Repo, nav: Nav) {
    val account by repo.account.collectAsState()
    if (account.loggedIn) Settings(repo, nav) else Login(repo, nav)
}

@Composable
private fun Login(repo: Repo, nav: Nav) {
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val passFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); runCatching { first.requestFocus() } }

    fun submit() {
        if (busy) return
        if (user.isBlank() || pass.isEmpty()) { message = "Vyplň jméno a heslo."; return }
        busy = true
        message = null
        scope.launch {
            try {
                repo.login(user, pass)
                nav.tab = Tab.HOME
            } catch (e: Exception) {
                message = e.message ?: "Přihlášení se nepovedlo."
            }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().background(C.bg).padding(start = D.gutter + 40.dp, top = 56.dp)) {
        Txt("OpenSosacTV", T.title, color = C.ink2)
        Spacer(Modifier.height(10.dp))
        Txt("Filmy a seriály ze Sosáče.\nKonečně v pořádném kabátě.", T.display, maxLines = 2)
        Spacer(Modifier.height(26.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Txt("Účet Streamuj.tv", T.title)
            Txt("  platí i pro Sosáč", T.meta, color = C.ink3)
        }
        Spacer(Modifier.height(10.dp))
        TvField(user, { user = it }, "Uživatelské jméno", Modifier.width(380.dp).focusRequester(first), imeAction = ImeAction.Next,
            onDone = { runCatching { passFocus.requestFocus() } })
        Spacer(Modifier.height(10.dp))
        TvField(pass, { pass = it }, "Heslo", Modifier.width(380.dp).focusRequester(passFocus), password = true, onDone = { submit() })
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(if (busy) "Ověřuji…" else "Přihlásit", { submit() }, icon = R.drawable.ic_sign_in, primary = true)
            Pill("Bez účtu", { nav.tab = Tab.HOME })
        }
        message?.let { Txt(it, T.meta, Modifier.padding(top = 14.dp), maxLines = 2, color = C.accent) }
        Spacer(Modifier.height(18.dp))
        Txt("Celé filmy pustí účet Streamuj s VIP. Heslo se neukládá, v zařízení zůstává jen jeho otisk.", T.small.copy(color = C.ink3), maxLines = 2)
    }
}

@Composable
private fun Settings(repo: Repo, nav: Nav) {
    val account by repo.account.collectAsState()
    val prefs by repo.playPrefs.collectAsState()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(50); runCatching { first.requestFocus() } }
    val qualities = listOf("UHD" to "4K", "FHD" to "Full HD", "HD" to "HD", "SD" to "SD (úspora dat)")
    val langs = listOf(listOf("CZ", "SK", "EN") to "Čeština, pak slovenština", listOf("SK", "CZ", "EN") to "Slovenština, pak čeština", listOf("EN", "CZ", "SK") to "Původní znění (EN)")

    Column(Modifier.fillMaxSize().background(C.bg).verticalScroll(rememberScrollState()).padding(start = D.gutter + 40.dp, top = 48.dp, bottom = 60.dp)) {
        Txt("Profil", T.small.copy(color = C.ink3))
        Txt(account.name ?: "", T.display)
        Spacer(Modifier.height(6.dp))
        Txt(
            when {
                account.hasStreamuj && account.vip -> "Streamuj VIP aktivní"
                account.hasStreamuj -> "Streamuj bez VIP: přehraje se jen ukázka"
                else -> "Streamuj nepřipojen: přehraje se jen ukázka"
            } + if (account.sosacLoggedIn) "  ·  Sosáč připojen" else "",
            T.meta, color = if (account.vip) C.ok else C.ink2,
        )
        Spacer(Modifier.height(24.dp))
        Txt("Přehrávání", T.title)
        Spacer(Modifier.height(8.dp))
        val q = qualities.indexOfFirst { it.first == prefs.quality }.coerceAtLeast(0)
        SettingRow("Kvalita", qualities[q].second, Modifier.focusRequester(first)) {
            repo.updatePlayPrefs(prefs.copy(quality = qualities[(q + 1) % qualities.size].first))
        }
        val l = langs.indexOfFirst { it.first == prefs.languages }.coerceAtLeast(0)
        SettingRow("Jazyk zvuku", langs[l].second) { repo.updatePlayPrefs(prefs.copy(languages = langs[(l + 1) % langs.size].first)) }
        SettingRow("Titulky, když zvuk není česky", if (prefs.autoSubtitles) "Zapnuté" else "Vypnuté") {
            repo.updatePlayPrefs(prefs.copy(autoSubtitles = !prefs.autoSubtitles))
        }
        SettingRow("Server Streamuj", "Lokace ${prefs.location}") { repo.updatePlayPrefs(prefs.copy(location = if (prefs.location == 1) 2 else 1)) }
        Spacer(Modifier.height(22.dp))
        Pill("Odhlásit", { repo.logout() }, icon = R.drawable.ic_sign_out)
        Spacer(Modifier.height(22.dp))
        Txt("OpenSosacTV ${BuildConfig.VERSION_NAME} · neoficiální klient, nijak nespojený se Sosáčem ani Streamuj.tv.", T.small.copy(color = C.ink3))
    }
}

@Composable
private fun SettingRow(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        modifier
            .padding(vertical = 3.dp)
            .width(520.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(D.radiusLg))
            .background(if (focused) C.focus else Color(0x0FFFFFFF))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Txt(label, T.button, Modifier.weight(1f), color = if (focused) Color(0xFF0A0A0A) else C.ink)
        Txt(value, T.meta, color = if (focused) Color(0xFF3A3A3C) else C.ink2)
    }
}

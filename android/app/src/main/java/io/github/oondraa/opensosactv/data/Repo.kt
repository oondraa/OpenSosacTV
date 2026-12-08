package io.github.oondraa.opensosactv.data

import android.content.Context
import android.content.SharedPreferences
import io.github.oondraa.opensosactv.api.ApiError
import io.github.oondraa.opensosactv.api.Discovery
import io.github.oondraa.opensosactv.api.Kind
import io.github.oondraa.opensosactv.api.Normalize
import io.github.oondraa.opensosactv.api.Page
import io.github.oondraa.opensosactv.api.Season
import io.github.oondraa.opensosactv.api.Settings
import io.github.oondraa.opensosactv.api.SosacClient
import io.github.oondraa.opensosactv.api.StreamOptions
import io.github.oondraa.opensosactv.api.StreamVariant
import io.github.oondraa.opensosactv.api.StreamujClient
import io.github.oondraa.opensosactv.api.SubtitleTrack
import io.github.oondraa.opensosactv.api.Title
import io.github.oondraa.opensosactv.api.sosacPasswordHash
import io.github.oondraa.opensosactv.api.streamujPasswordHash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

/** Přihlášení a nastavení přehrávání. Ukládají se jen otisky hesel, jako na webu. */
data class Account(
    val sosacUser: String? = null,
    val sosacHash: String? = null,
    val streamujUser: String? = null,
    val streamujHash: String? = null,
    val vip: Boolean = false,
) {
    val sosacLoggedIn get() = !sosacUser.isNullOrEmpty() && !sosacHash.isNullOrEmpty()
    val hasStreamuj get() = !streamujUser.isNullOrEmpty() && !streamujHash.isNullOrEmpty()
    val loggedIn get() = sosacLoggedIn || hasStreamuj
    val name get() = streamujUser ?: sosacUser
}

data class PlayPrefs(
    val quality: String = "FHD",
    val languages: List<String> = listOf("CZ", "SK", "EN"),
    val autoSubtitles: Boolean = true,
    val location: Int = 1,
)

data class Row(
    val id: String,
    val title: String,
    val items: List<Title>,
    val wide: Boolean = false,
    /** Karta rovnou přehrává (Pokračovat, Nové epizody), jinak otevře detail. */
    val play: Boolean = false,
    val reasons: List<String>? = null,
)

data class Playback(
    val item: Title,
    val url: String,
    val variant: StreamVariant,
    val options: StreamOptions,
    val subtitle: SubtitleTrack?,
    val resumeAt: Int,
)

class Repo(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("osctv", Context.MODE_PRIVATE)

    private val _account = MutableStateFlow(loadAccount())
    val account: StateFlow<Account> = _account
    private val _play = MutableStateFlow(loadPlayPrefs())
    val playPrefs: StateFlow<PlayPrefs> = _play

    @Volatile private var settings: Settings? = null
    private val cache = ConcurrentHashMap<String, Pair<Long, Any>>()

    private fun loadAccount() = Account(
        prefs.getString("sosac_user", null), prefs.getString("sosac_hash", null),
        prefs.getString("streamuj_user", null), prefs.getString("streamuj_hash", null),
        prefs.getBoolean("vip", false),
    )

    private fun loadPlayPrefs() = PlayPrefs(
        quality = prefs.getString("quality", "FHD") ?: "FHD",
        languages = (prefs.getString("languages", "CZ,SK,EN") ?: "CZ,SK,EN").split(','),
        autoSubtitles = prefs.getBoolean("auto_subs", true),
        location = prefs.getInt("location", 1),
    )

    fun updatePlayPrefs(p: PlayPrefs) {
        prefs.edit().putString("quality", p.quality).putString("languages", p.languages.joinToString(","))
            .putBoolean("auto_subs", p.autoSubtitles).putInt("location", p.location).apply()
        _play.value = p
    }

    private suspend fun settings(): Settings = settings ?: withContext(Dispatchers.IO) { Discovery.settings() }.also { settings = it }

    private suspend fun sosac(): SosacClient {
        val a = _account.value
        return SosacClient(settings().sosacDomain, a.sosacUser, a.sosacHash)
    }

    private suspend fun streamuj(): StreamujClient {
        val a = _account.value
        return StreamujClient(settings().streamingProvider, a.streamujUser, a.streamujHash, _play.value.location)
    }

    /**
     * Jeden účet: Streamuj a Sosáč jsou propojené, stejné jméno a heslo platí pro oba.
     * Streamuj (VIP) pouští filmy, Sosáč drží seznam a rozkoukané. Stačí, když projde jeden.
     * Vrací zprávu pro uživatele, při neúspěchu hází ApiError.
     */
    suspend fun login(user: String, password: String): String = withContext(Dispatchers.IO) {
        val u = user.trim()
        val s = settings()
        val sHash = streamujPasswordHash(password)
        val streamAcc = runCatching { StreamujClient(s.streamingProvider, u, sHash).checkUser() }
        val sosacHash = sosacPasswordHash(u, password)
        val sosacOk = runCatching { SosacClient(s.sosacDomain, u, sosacHash).verify() }.isSuccess
        val acc = streamAcc.getOrNull()
        if (acc?.valid != true && !sosacOk) {
            throw ApiError("unauthorized", streamAcc.exceptionOrNull()?.message ?: "Špatné jméno nebo heslo.")
        }
        val e = prefs.edit()
        if (acc?.valid == true) e.putString("streamuj_user", u).putString("streamuj_hash", sHash).putBoolean("vip", acc.vip)
        if (sosacOk) e.putString("sosac_user", u).putString("sosac_hash", sosacHash)
        e.apply()
        _account.value = loadAccount()
        cache.clear()
        when {
            acc?.valid == true && acc.vip -> "Přihlášeno, VIP aktivní."
            acc?.valid == true -> "Přihlášeno, bez VIP se přehrají jen ukázky."
            else -> "Přihlášeno k Sosáči. Streamuj tenhle účet nezná, přehrají se jen ukázky."
        }
    }

    fun logout() {
        prefs.edit().remove("sosac_user").remove("sosac_hash").remove("streamuj_user").remove("streamuj_hash").remove("vip").apply()
        _account.value = Account()
        cache.clear()
    }

    // ---------------------------------------------------------------- seznamy

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: String, ttlMs: Long, load: suspend () -> T): T {
        val now = System.currentTimeMillis()
        cache[key]?.let { (t, v) -> if (now - t < ttlMs) return v as T }
        val v = load()
        cache[key] = now to v
        return v
    }

    private fun userKey() = _account.value.sosacUser ?: "anon"

    suspend fun movies(list: String, page: Int = 1): Page = cached("${userKey()}:m:$list:$page", ttl(list)) { io { sosac().movies(list, page) } }
    suspend fun serials(list: String, page: Int = 1): Page = cached("${userKey()}:s:$list:$page", ttl(list)) { io { sosac().serials(list, page) } }
    suspend fun episodes(list: String, page: Int = 1): Page = cached("${userKey()}:e:$list:$page", LIST_TTL) { io { sosac().episodes(list, page) } }
    suspend fun genre(kind: Kind, slug: String, page: Int = 1): Page = cached("${userKey()}:$kind:g:$slug:$page", LIST_TTL) { io { sosac().genre(kind, slug, page) } }
    suspend fun az(kind: Kind, letter: String, page: Int = 1): Page = cached("az:$kind:$letter:$page", LIST_TTL) { io { sosac().az(kind, letter, page) } }
    suspend fun search(kind: Kind, q: String): Page = io { sosac().search(kind, q) }

    private fun ttl(list: String) = if (list in SosacClient.PERSONAL) PERSONAL_TTL else LIST_TTL

    fun invalidatePersonal() {
        cache.keys.filter { k -> SosacClient.PERSONAL.any { k.contains(":$it:") } }.forEach { cache.remove(it) }
    }

    private suspend fun items(load: suspend () -> Page): List<Title> = try {
        load().items
    } catch (e: ApiError) {
        emptyList()
    }

    suspend fun movie(id: Long): Title = io { sosac().movie(id) }

    suspend fun serial(id: Long, known: Title?): Pair<Title, List<Season>> = io {
        if (known != null && known.kind == Kind.SERIAL) known to sosac().seasons(id, known.title) else sosac().serialOverview(id)
    }

    suspend fun setQueued(item: Title, queued: Boolean) {
        io { sosac().setQueued(item, queued) }
        invalidatePersonal()
    }

    suspend fun queueKeys(): Set<String> {
        if (!_account.value.sosacLoggedIn) return emptySet()
        return coroutineScope {
            listOf(async { items { movies("queue") } }, async { items { serials("queue") } }).awaitAll().flatten().map { it.key }.toSet()
        }
    }

    suspend fun saveWatchingTime(item: Title, seconds: Int) {
        if (!_account.value.sosacLoggedIn) return
        runCatching { io { sosac().saveWatchingTime(item, seconds) } }
        invalidatePersonal()
    }

    // ---------------------------------------------------------------- doporučení a Domů

    data class History(val finished: List<Title>, val unfinished: List<Title>, val queue: List<Title>)

    suspend fun history(): History {
        if (!_account.value.sosacLoggedIn) return History(emptyList(), emptyList(), emptyList())
        return coroutineScope {
            val r = listOf(
                async { items { movies("finished") } }, async { items { serials("finished") } },
                async { items { movies("unfinished") } }, async { items { serials("unfinished") } },
                async { items { movies("queue") } }, async { items { serials("queue") } },
            ).awaitAll()
            History(r[0] + r[1], r[2] + r[3], r[4] + r[5])
        }
    }

    data class Recos(val forYou: List<Recommend.Pick>, val bestNew: List<Recommend.Pick>, val personal: Boolean)

    suspend fun recommendations(h: History): Recos = coroutineScope {
        val signals = h.finished.map { Recommend.Signal(it, 1.0) } + h.unfinished.map { Recommend.Signal(it, 0.6) } + h.queue.map { Recommend.Signal(it, 0.8) }
        val exclude = (h.finished + h.unfinished + h.queue).map { it.key }.toSet()
        val taste = Recommend.buildTaste(signals)
        val slugs = Recommend.topGenres(taste).mapNotNull { Genres.slug(it) }.take(3)
        val jobs = mutableListOf(
            async { items { movies("news-top-rated") } }, async { items { movies("news-popular") } },
            async { items { movies("news-with-dubbing") } }, async { items { movies("last-added") } },
            async { items { movies("top-rated") } }, async { items { serials("news-top-rated") } },
            async { items { serials("news-popular") } }, async { items { serials("top-rated") } },
        )
        slugs.forEach { s -> jobs.add(async { items { genre(Kind.MOVIE, s) } }); jobs.add(async { items { genre(Kind.SERIAL, s) } }) }
        val pool = jobs.awaitAll().flatten()
        val forYou = Recommend.recommend(pool, taste, signals, exclude, 30)
        val shown = forYou.take(12).map { it.item.key }.toSet()
        val year = LocalDate.now().year
        val recent = pool.filter { (it.year ?: 0) >= year - 1 }
        val bestNew = Recommend.recommend(recent, Recommend.buildTaste(emptyList()), emptyList(), exclude + shown, 30, 0.62)
        Recos(forYou, bestNew, taste.size > 0)
    }

    suspend fun similar(item: Title): List<Title> = coroutineScope {
        val slug = item.genres.firstNotNullOfOrNull { Genres.slug(it) } ?: return@coroutineScope emptyList()
        val kind = if (item.kind == Kind.SERIAL) Kind.SERIAL else Kind.MOVIE
        val pages = listOf(async { items { genre(kind, slug, 1) } }, async { items { genre(kind, slug, 2) } }).awaitAll().flatten()
        val signals = listOf(Recommend.Signal(item, 1.0))
        Recommend.recommend(pages, Recommend.buildTaste(signals), signals, setOf(item.key), 20, 0.45).map { it.item }
    }

    /** Řady na Domů ve stejném pořadí jako web. */
    suspend fun homeRows(): List<Row> = coroutineScope {
        val logged = _account.value.sosacLoggedIn
        val topic = settings().currentTopic
        val history = async { history() }
        val reco = async { recommendations(history.await()) }
        val newEpisodes = async { items { episodes("last-added") } }
        val topicRow = async { if (topic != null) items { movies("current-topic") } else emptyList() }
        val dubbing = async { items { movies("news-with-dubbing") } }
        val popMovies = async { items { movies("popular") } }
        val popSerials = async { items { serials("popular") } }
        val top = async { items { movies("top-rated") } }
        val h = history.await()
        val r = reco.await()
        buildList {
            if (logged) {
                add(Row("continue-movies", "Pokračovat ve sledování", h.unfinished.filter { it.kind == Kind.MOVIE }, wide = true, play = true))
                add(Row("continue-serials", "Rozkoukané seriály", h.unfinished.filter { it.kind == Kind.SERIAL }, wide = true))
            }
            add(Row("for-you", if (r.personal) "Pro tebe" else "Doporučujeme", r.forYou.map { it.item }, reasons = r.forYou.map { it.reason }))
            add(Row("best-new", "Nejlépe hodnocené novinky", r.bestNew.map { it.item }, reasons = r.bestNew.map { it.reason }))
            add(Row("new-episodes", "Nové epizody", newEpisodes.await(), wide = true, play = true))
            if (logged) add(Row("queue", "Chci vidět", h.queue))
            if (topic != null) add(Row("topic", topic, topicRow.await()))
            add(Row("news-dubbing", "Novinky s dabingem", dubbing.await()))
            add(Row("popular-movies", "Populární filmy", popMovies.await()))
            add(Row("popular-serials", "Populární seriály", popSerials.await()))
            add(Row("top-movies", "Nejlépe hodnocené", top.await()))
        }.filter { it.items.isNotEmpty() }
    }

    // ---------------------------------------------------------------- přehrávání

    suspend fun preparePlayback(item: Title): Playback = io {
        val sosac = sosac()
        val fresh = if (sosac.isAuthenticated) runCatching {
            if (item.kind == Kind.MOVIE) sosac.movie(item.id) else sosac.episode(item.id)
        }.getOrDefault(item).let { f -> f.copy(serialTitle = f.serialTitle ?: item.serialTitle, serialId = f.serialId ?: item.serialId) } else item
        val streamId = fresh.streamId ?: item.streamId ?: throw ApiError("stream", "Titul nemá přiřazený stream.")
        val st = streamuj()
        val options = st.streamOptions(streamId)
        val p = _play.value
        val variant = StreamujClient.pickVariant(options.variants, p.languages, p.quality)
            ?: throw ApiError("stream", options.warning ?: "Žádný dostupný stream.")
        val url = st.resolve(variant)
        val sub = if (p.autoSubtitles) StreamujClient.pickSubtitle(options, variant, p.languages.first()) else null
        Playback(fresh, url, variant, options, sub, Normalize.resumePosition(fresh))
    }

    suspend fun resolve(variant: StreamVariant): String = io { streamuj().resolve(variant) }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        private const val LIST_TTL = 10 * 60 * 1000L
        private const val PERSONAL_TTL = 2 * 60 * 1000L
    }
}

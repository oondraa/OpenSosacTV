package io.github.oondraa.opensosactv.api

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** HTTP, Sosáč a Streamuj. Přepis src/api (sosac.ts, streamuj.ts) a kodi api.py. */
object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val SECRET = Regex("(password|pass|login|username)=[^&]*", RegexOption.IGNORE_CASE)
    fun redact(url: String) = url.replace(SECRET, "$1=***")

    fun text(url: String, method: String = "GET", body: String? = null, json: Boolean = false): String {
        val rb = body?.toRequestBody((if (json) "application/json" else "text/plain").toMediaType())
        val req = Request.Builder().url(url).header("User-Agent", "OpenSosacTV-AndroidTV/2")
            .method(method, if (method == "GET") null else (rb ?: "".toRequestBody(null))).build()
        try {
            client.newCall(req).execute().use { res ->
                if (res.code == 401) throw ApiError("unauthorized", "Neplatné přihlašovací údaje", 401)
                if (!res.isSuccessful) throw ApiError("http", "HTTP ${res.code} pro ${redact(url)}", res.code)
                return res.body?.string()?.trim() ?: ""
            }
        } catch (e: IOException) {
            throw ApiError("network", "Síťová chyba: ${e.message}")
        }
    }

    fun json(url: String): Any? {
        val t = text(url)
        return try {
            JSONTokener(t).nextValue()
        } catch (e: Exception) {
            throw ApiError("parse", "Neplatná odpověď z ${redact(url)}")
        }
    }
}

fun md5(text: String): String =
    MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

private const val AUTH_SALT = "EWs5yVD4QF2sshGm22EWVa"
private const val CLIENT_VERSION = "19"

/** md5(md5("jméno:heslo") + sůl). Čisté heslo se nikde neukládá. */
fun sosacPasswordHash(username: String, password: String) = md5(md5("$username:$password") + AUTH_SALT)
fun streamujPasswordHash(password: String) = md5(password)

object Discovery {
    private val HOST = Regex("^[a-z0-9.-]+\\.[a-z]{2,}$", RegexOption.IGNORE_CASE)

    fun settings(): Settings = try {
        val raw = Http.json("https://$DEFAULT_SOSAC_DOMAIN/settings") as? JSONObject ?: JSONObject()
        val topic = raw.optString("current_topic", "").takeIf { it.isNotEmpty() }?.split('|')?.last()
        val domain = raw.optString("domain", "")
        val provider = raw.optString("streaming_provider", "")
        Settings(
            sosacDomain = domain.takeIf { HOST.matches(it) } ?: DEFAULT_SOSAC_DOMAIN,
            streamingProvider = provider.takeIf { HOST.matches(it) } ?: DEFAULT_STREAMING_PROVIDER,
            currentTopic = topic,
        )
    } catch (e: ApiError) {
        Settings()
    }
}

class SosacClient(
    private val domain: String,
    val username: String?,
    private val passwordHash: String?,
    private val pageSize: Int = 40,
) {
    val isAuthenticated get() = !username.isNullOrEmpty() && !passwordHash.isNullOrEmpty()

    private fun url(path: String, params: Map<String, Any?> = emptyMap()): String {
        val b: HttpUrl.Builder = "https://$domain/$path".toHttpUrl().newBuilder()
        params.forEach { (k, v) -> if (v != null) b.addQueryParameter(k, v.toString()) }
        if (isAuthenticated) {
            b.addQueryParameter("username", username)
            b.addQueryParameter("password", passwordHash)
        }
        return b.build().toString()
    }

    private fun requireAuth(what: String) {
        if (!isAuthenticated) throw ApiError("unauthorized", "$what vyžaduje přihlášení k Sosáči")
    }

    private fun objects(raw: Any?): List<JSONObject> = when (raw) {
        is JSONArray -> (0 until raw.length()).mapNotNull { raw.optJSONObject(it) }
        is JSONObject -> raw.keys().asSequence().mapNotNull { raw.optJSONObject(it) }.toList()
        else -> emptyList()
    }

    private fun page(path: String, params: Map<String, Any?>, page: Int, map: (JSONObject) -> Title): Page {
        val items = objects(Http.json(url(path, params + mapOf("pocet" to pageSize, "stranka" to page))))
        return Page(items.map(map), page, items.size >= pageSize)
    }

    fun movies(list: String, page: Int = 1): Page {
        if (list in PERSONAL) requireAuth("Seznam")
        return page("movies/lists/$list", emptyMap(), page, Normalize::movie)
    }

    fun serials(list: String, page: Int = 1): Page {
        if (list in PERSONAL) requireAuth("Seznam")
        return page("serials/lists/$list", emptyMap(), page, Normalize::serial)
    }

    fun episodes(list: String, page: Int = 1): Page = page("episodes/lists/$list", emptyMap(), page) { Normalize.episode(it) }

    fun genre(kind: Kind, genre: String, page: Int = 1): Page =
        if (kind == Kind.SERIAL) page("serials/lists/by-genre", mapOf("g" to genre), page, Normalize::serial)
        else page("movies/lists/by-genre", mapOf("g" to genre), page, Normalize::movie)

    /** Abecední výpis. `letter` "0" = čísla a ostatní znaky. */
    fun az(kind: Kind, letter: String, page: Int = 1): Page =
        if (kind == Kind.SERIAL) page("serials/lists/a-z", mapOf("l" to letter.lowercase()), page, Normalize::serial)
        else page("movies/lists/a-z", mapOf("l" to letter.lowercase()), page, Normalize::movie)

    fun search(kind: Kind, query: String, page: Int = 1): Page =
        if (kind == Kind.SERIAL) page("serials/simple-search", mapOf("q" to query), page, Normalize::serial)
        else page("movies/simple-search", mapOf("q" to query), page, Normalize::movie)

    fun movie(id: Long): Title = Normalize.movie(Http.json(url("movies/$id")) as? JSONObject ?: throw ApiError("parse", "Film $id nenalezen"))

    fun episode(id: Long): Title = Normalize.episode(Http.json(url("episodes/$id")) as? JSONObject ?: throw ApiError("parse", "Epizoda $id nenalezena"))

    fun seasons(serialId: Long, serialTitle: String?): List<Season> = Normalize.serialDetail(serialId, Http.json(url("serials/$serialId")), serialTitle)

    /** Metadata seriálu přes jeho první epizodu (API nemá endpoint pro seriál). */
    fun serialOverview(serialId: Long): Pair<Title, List<Season>> {
        val detail = Http.json(url("serials/$serialId")) as? JSONObject ?: throw ApiError("http", "Seriál $serialId nenalezen")
        var first: Any? = null
        loop@ for (s in detail.keys()) {
            val eps = detail.optJSONObject(s) ?: continue
            for (e in eps.keys()) {
                first = eps.optJSONObject(e)?.opt("_id"); break@loop
            }
        }
        if (first == null) throw ApiError("http", "Seriál nemá žádné epizody")
        val raw = Http.json(url("episodes/$first")) as? JSONObject ?: throw ApiError("parse", "Seriál $serialId")
        listOf("ne", "ie", "s", "ep", "id", "l", "w", "dl").forEach { raw.remove(it) }
        raw.put("_id", serialId)
        val serial = Normalize.serial(raw)
        return serial to Normalize.serialDetail(serialId, detail, serial.title)
    }

    fun saveWatchingTime(item: Title, seconds: Int) {
        requireAuth("Ukládání pozice")
        val media = if (item.kind == Kind.MOVIE) "movies" else "episodes"
        Http.text(url("$media/${item.id}/watching-time", mapOf("d" to CLIENT_VERSION)), "POST", JSONObject().put("time", maxOf(0, seconds)).toString(), json = true)
    }

    fun setQueued(item: Title, queued: Boolean) {
        requireAuth("Fronta")
        val media = if (item.kind == Kind.MOVIE) "movies" else "serials"
        Http.text(url("$media/${item.id}/${if (queued) "into-queue" else "off-queue"}"), "POST", "")
    }

    fun verify() {
        requireAuth("Ověření")
        Http.json(url("movies/lists/queue", mapOf("pocet" to 1, "stranka" to 1)))
    }

    companion object {
        val PERSONAL = setOf("queue", "unfinished", "finished")
    }
}

class StreamujClient(
    private val provider: String,
    val username: String?,
    private val passwordHash: String?,
    private val location: Int = 1,
) {
    private fun api(params: Map<String, Any?>): String {
        val b = "https://$provider/json_api_player.php".toHttpUrl().newBuilder()
        params.forEach { (k, v) -> if (v != null) b.addQueryParameter(k, v.toString()) }
        return b.build().toString()
    }

    fun checkUser(): StreamujAccount {
        if (username.isNullOrEmpty() || passwordHash.isNullOrEmpty()) return StreamujAccount(false, false, 0, null, "Chybí účet Streamuj")
        val raw = Http.json(api(mapOf("action" to "check-user", "login" to username, "password" to passwordHash, "passwordinmd5" to 1))) as? JSONObject
            ?: JSONObject()
        val result = Normalize.toInt(raw.opt("result")) ?: 0
        return StreamujAccount(result == 1 || result == 2, result == 2, result, raw.optString("expiration", "").ifEmpty { null },
            raw.optString("errormessage", "").ifEmpty { null })
    }

    fun streamOptions(streamId: String): StreamOptions {
        val raw = Http.json(api(mapOf("action" to "get-video-links", "d" to CLIENT_VERSION, "link" to streamId,
            "login" to username, "password" to passwordHash, "location" to location))) as? JSONObject ?: JSONObject()
        val variants = ArrayList<StreamVariant>()
        val subs = ArrayList<SubtitleTrack>()
        raw.optJSONObject("URL")?.let { urls ->
            for (lang in urls.keys()) {
                val entries = urls.optJSONObject(lang) ?: continue
                for (key in entries.keys()) {
                    val v = entries.opt(key)
                    if (key == "subtitles") {
                        (v as? JSONObject)?.let { s -> s.keys().forEach { label -> (s.opt(label) as? String)?.let { subs.add(SubtitleTrack(lang, label, it)) } } }
                    } else if (v is String && v.isNotEmpty()) {
                        variants.add(StreamVariant(lang, key, v))
                    }
                }
            }
        }
        var warning = raw.optString("errormessage", "").ifEmpty { null }
        if (variants.isEmpty() && warning == null) warning = "Pro tento titul nejsou dostupné žádné streamy."
        if (username.isNullOrEmpty() && variants.isNotEmpty() && warning == null) warning = "Bez účtu Streamuj se přehraje jen ukázka."
        return StreamOptions(variants, subs, warning)
    }

    fun resolve(variant: StreamVariant): String {
        val text = Http.text(variant.resolveUrl)
        if (!text.matches(Regex("^https?://.*", RegexOption.IGNORE_CASE))) throw ApiError("parse", "Streamuj nevrátil adresu videa: ${text.take(160)}")
        return text
    }

    companion object {
        val QUALITIES = listOf("UHD", "FHD", "HD", "SD")

        /** Jazyk podle priority, v něm přesná kvalita, pak nejbližší horší, pak lepší. */
        fun pickVariant(variants: List<StreamVariant>, languages: List<String>, quality: String): StreamVariant? {
            if (variants.isEmpty()) return null
            val target = QUALITIES.indexOf(quality).takeIf { it >= 0 } ?: 1
            fun rank(q: String): Int {
                val i = QUALITIES.indexOf(q)
                if (i < 0) return 1000
                return if (i >= target) i - target else 100 + (target - i)
            }
            val langs = languages.map { it.uppercase() }.toMutableList()
            variants.forEach { if (it.language !in langs) langs.add(it.language) }
            for (lang in langs) {
                val c = variants.filter { it.language == lang }
                if (c.isNotEmpty()) return c.minBy { rank(it.quality) }
            }
            return variants.first()
        }

        /** Titulky jen když zvuk není v hlavním jazyce. */
        fun pickSubtitle(options: StreamOptions, variant: StreamVariant, primary: String): SubtitleTrack? {
            if (variant.language == primary.uppercase()) return null
            val pool = options.subtitles.filter { it.language == variant.language }.ifEmpty { options.subtitles }
            val want = primary.lowercase()
            return pool.firstOrNull { it.label.lowercase().let { l -> want in l || l.startsWith("cz") } } ?: pool.firstOrNull()
        }
    }
}

package io.github.oondraa.opensosactv.api

import org.json.JSONArray
import org.json.JSONObject

/** Převod surových odpovědí Sosáče na modely. Stejně jako src/api/normalize.ts. */
object Normalize {
    private val TITLE_PREFERENCE = listOf("cs", "sk", "en", "us", "uk")
    private val ORIGINAL_PREFERENCE = listOf("en", "us", "uk")
    private const val FINISHED_RATIO = 0.8

    fun names(raw: Any?): Map<String, List<String>> {
        if (raw !is JSONObject) return emptyMap()
        val out = LinkedHashMap<String, List<String>>()
        for (key in raw.keys()) {
            val values = strList(raw.opt(key))
            if (values.isNotEmpty()) out[key] = values
        }
        return out
    }

    fun pickName(names: Map<String, List<String>>, preference: List<String> = TITLE_PREFERENCE): String? {
        for (k in preference) names[k]?.firstOrNull()?.let { return it }
        return names.values.firstOrNull()?.firstOrNull()
    }

    private val DEFAULT_IMG = Regex("/defaultni[a-z]*\\.(jpg|png)$", RegexOption.IGNORE_CASE)

    fun secureUrl(raw: Any?): String? {
        val v = when (raw) {
            is JSONArray -> raw.optString(0, "")
            is String -> raw
            else -> ""
        }
        if (v.isBlank() || DEFAULT_IMG.containsMatchIn(v)) return null
        return v.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
    }

    private val CZ_DATE = Regex("^(\\d{1,2})\\.(\\d{1,2})\\.(\\d{4})$")

    fun parseCzDate(raw: Any?): String? {
        val m = CZ_DATE.matchEntire((raw as? String)?.trim() ?: return null) ?: return null
        val (d, mo, y) = m.destructured
        return "$y-${mo.padStart(2, '0')}-${d.padStart(2, '0')}"
    }

    fun parseLanguage(raw: String): LanguageTrack {
        val parts = raw.split('+')
        val audio = parts[0].ifEmpty { raw }
        val sub = if (parts.size > 1 && parts[1].endsWith("tit")) parts[1].dropLast(3).ifEmpty { null } else null
        return LanguageTrack(audio, sub, raw)
    }

    fun toInt(v: Any?): Int? = when (v) {
        null, JSONObject.NULL -> null
        is Number -> v.toInt()
        is String -> v.trim().toDoubleOrNull()?.toInt()
        else -> null
    }

    fun toLong(v: Any?): Long? = when (v) {
        null, JSONObject.NULL -> null
        is Number -> v.toLong()
        is String -> v.trim().toDoubleOrNull()?.toLong()
        else -> null
    }

    fun strList(v: Any?): List<String> = when (v) {
        is JSONArray -> (0 until v.length()).mapNotNull { (v.opt(it) as? String)?.takeIf(String::isNotEmpty) }
        is String -> if (v.isNotEmpty()) listOf(v) else emptyList()
        else -> emptyList()
    }

    fun watchState(position: Any?, duration: Int?): WatchState {
        val pos = (position as? Number)?.toInt()
        val progress = if (pos != null && duration != null && duration > 0) minOf(1.0, pos.toDouble() / duration) else 0.0
        return WatchState(pos, duration, progress, progress > FINISHED_RATIO)
    }

    private fun ratings(raw: JSONObject) = Ratings(
        csfd = toInt(raw.opt("c"))?.takeIf { it > 0 },
        csfdVotes = toInt(raw.opt("cp"))?.takeIf { it > 0 },
        imdb = toInt(raw.opt("m"))?.takeIf { it > 0 }?.let { it / 10.0 },
        imdbVotes = toInt(raw.opt("mp"))?.takeIf { it > 0 },
    )

    private fun str(raw: JSONObject, key: String): String? =
        raw.opt(key).let { if (it is String && it.isNotEmpty()) it else if (it is Number) it.toString() else null }

    private fun base(kind: Kind, raw: JSONObject, names: Map<String, List<String>>): Title {
        val id = toLong(raw.opt("_id")) ?: 0L
        val title = pickName(names) ?: "#$id"
        val original = pickName(names, ORIGINAL_PREFERENCE)
        val duration = toInt(raw.opt("dl"))
        val age = toInt(raw.opt("a"))
        val langs = raw.optJSONArray("d")?.let { a -> (0 until a.length()).mapNotNull { (a.opt(it) as? String)?.let(::parseLanguage) } } ?: emptyList()
        return Title(
            kind = kind,
            id = id,
            title = title,
            originalTitle = original?.takeIf { it != title },
            year = toInt(raw.opt("y")),
            description = str(raw, "p"),
            poster = secureUrl(raw.opt("i")),
            backdrop = secureUrl(raw.opt("b")),
            quality = str(raw, "q"),
            languages = langs,
            genres = strList(raw.opt("g")),
            countries = strList(raw.opt("o")),
            ratings = ratings(raw),
            ageRating = age?.takeIf { it != 99 && it != 0 },
            duration = duration,
            date = parseCzDate(raw.opt("r")),
            watch = watchState(raw.opt("w"), duration),
        )
    }

    fun movie(raw: JSONObject): Title = base(Kind.MOVIE, raw, names(raw.opt("n"))).copy(
        streamId = str(raw, "l"),
        directors = strList(raw.opt("s")),
        writers = strList(raw.opt("h")),
        cast = strList(raw.opt("f")),
    )

    fun serial(raw: JSONObject): Title = base(Kind.SERIAL, raw, names(raw.opt("n"))).copy(
        seasonCount = toInt(raw.opt("z")),
        episodeCount = toInt(raw.opt("v")),
        directors = strList(raw.opt("s")),
        writers = strList(raw.opt("h")),
        cast = strList(raw.opt("f")),
    )

    fun episodeCode(season: Int, episode: Int) = "S%02dE%02d".format(season, episode)

    fun episode(raw: JSONObject, serialId: Long? = null, serialTitle: String? = null): Title {
        val separate = raw.has("ne")
        val serialNames = if (separate) names(raw.opt("n")) else emptyMap()
        val episodeNames = names(if (separate) raw.opt("ne") else raw.opt("n"))
        val sTitle = pickName(serialNames) ?: serialTitle
        val season = toInt(raw.opt("s")) ?: 0
        val ep = toInt(raw.opt("ep")) ?: 0
        val epTitle = pickName(episodeNames) ?: "Epizoda $ep"
        val item = base(Kind.EPISODE, raw, if (separate) serialNames else episodeNames)
        return item.copy(
            title = if (sTitle != null) "$sTitle ${episodeCode(season, ep)}" else epTitle,
            streamId = str(raw, "l"),
            season = season,
            episode = ep,
            episodeTitle = epTitle,
            serialTitle = sTitle,
            serialId = toLong(raw.opt("id")) ?: serialId,
            thumbnail = secureUrl(raw.opt("ie")) ?: if (separate) null else item.poster,
        )
    }

    fun serialDetail(serialId: Long, raw: Any?, serialTitle: String?): List<Season> {
        if (raw !is JSONObject) return emptyList()
        val seasons = ArrayList<Season>()
        for (seasonKey in raw.keys()) {
            val number = seasonKey.toIntOrNull() ?: continue
            val eps = raw.optJSONObject(seasonKey) ?: continue
            val episodes = ArrayList<Title>()
            for (epKey in eps.keys()) {
                val ep = eps.optJSONObject(epKey) ?: continue
                if (!ep.has("s")) ep.put("s", number)
                if (ep.isNull("ep") || !ep.has("ep")) ep.put("ep", epKey.toIntOrNull() ?: 0)
                episodes.add(episode(ep, serialId, serialTitle))
            }
            episodes.sortBy { it.episode }
            seasons.add(Season(number, episodes))
        }
        seasons.sortBy { it.number }
        return seasons
    }

    /** První rozkoukaná epizoda, jinak první po poslední dokoukané. */
    fun continueEpisode(seasons: List<Season>): Title? {
        val eps = seasons.flatMap { it.episodes }
        eps.firstOrNull { (it.watch.position ?: 0) > 0 && !it.watch.finished }?.let { return it }
        val last = eps.indexOfLast { it.watch.finished }
        return eps.getOrNull(last + 1) ?: eps.firstOrNull()
    }

    fun nextEpisode(seasons: List<Season>, current: Title): Title? {
        val eps = seasons.flatMap { it.episodes }
        val i = eps.indexOfFirst { it.season == current.season && it.episode == current.episode }
        return if (i >= 0) eps.getOrNull(i + 1) else null
    }

    /** Neresumovat pod 10 s a ve posledních 60 s. */
    fun resumePosition(item: Title): Int {
        val pos = item.watch.position ?: 0
        val dur = item.duration ?: 0
        if (pos < 10 || (dur > 0 && pos > dur - 60)) return 0
        return pos
    }
}

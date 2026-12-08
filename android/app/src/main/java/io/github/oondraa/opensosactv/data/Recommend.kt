package io.github.oondraa.opensosactv.data

import io.github.oondraa.opensosactv.api.Title
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Doporučování. Přepis src/lib/recommend.ts (a kodi recommend.py), stejné váhy i pořadí.
 * Vkus = co uživatel dokoukal (váha 1), chce vidět (0.8) a rozkoukal (0.6).
 * Skóre = shoda s vkusem + hodnocení vyrovnané počtem hlasů + čerstvost.
 */
object Recommend {
    data class Signal(val item: Title, val weight: Double)
    class Taste(val genres: MutableMap<String, Double>, val people: MutableMap<String, Double>, val countries: MutableMap<String, Double>, var size: Int)
    data class Pick(val item: Title, val score: Double, val reason: String)
    private class Affinity(val value: Double, val genres: List<String>, val people: Double)

    private fun key(s: String) = s.trim().lowercase()
    private fun add(m: MutableMap<String, Double>, k: String, v: Double) { m[k] = (m[k] ?: 0.0) + v }

    private fun normalize(m: MutableMap<String, Double>) {
        val top = m.values.maxOrNull() ?: 0.0
        if (top > 0) for (k in m.keys.toList()) m[k] = m.getValue(k) / top
    }

    fun buildTaste(signals: List<Signal>): Taste {
        val t = Taste(HashMap(), HashMap(), HashMap(), 0)
        val seen = HashSet<String>()
        for (s in signals) {
            if (!seen.add(s.item.key)) continue
            t.size++
            val g = if (s.item.genres.isNotEmpty()) s.weight / sqrt(s.item.genres.size.toDouble()) else 0.0
            s.item.genres.forEach { add(t.genres, key(it), g) }
            (s.item.directors + s.item.cast.take(5)).forEach { add(t.people, key(it), s.weight) }
            s.item.countries.forEach { add(t.countries, key(it), s.weight * 0.5) }
        }
        normalize(t.genres); normalize(t.people); normalize(t.countries)
        return t
    }

    fun qualityScore(item: Title): Double {
        val prior = 0.6
        val m = 400.0
        val parts = ArrayList<Pair<Double, Double>>()
        item.ratings.csfd?.let { parts.add(it / 100.0 to (item.ratings.csfdVotes?.toDouble() ?: m)) }
        item.ratings.imdb?.let { parts.add(it / 10.0 to (item.ratings.imdbVotes?.toDouble() ?: m)) }
        if (parts.isEmpty()) return prior
        return parts.map { (x, v) -> (v * x + m * prior) / (v + m) }.average()
    }

    fun freshnessScore(item: Title, today: LocalDate = LocalDate.now()): Double {
        var age = item.year?.let { max(0, today.year - it).toDouble() } ?: 6.0
        item.date?.let {
            runCatching { LocalDate.parse(it) }.getOrNull()?.let { added ->
                val years = max(0.0, (today.toEpochDay() - added.toEpochDay()) / 365.0)
                age = min(age, years)
            }
        }
        return 1.0 / (1 + age / 3.0)
    }

    private fun affinity(item: Title, t: Taste): Affinity {
        val hits = item.genres.map { it to (t.genres[key(it)] ?: 0.0) }.sortedByDescending { it.second }
        val top = hits.take(2)
        val genre = if (top.isNotEmpty()) top.sumOf { it.second } / max(2, top.size) else 0.0
        var people = 0.0
        (item.directors + item.cast.take(8)).forEach { people = max(people, t.people[key(it)] ?: 0.0) }
        var country = 0.0
        item.countries.forEach { country = max(country, t.countries[key(it)] ?: 0.0) }
        return Affinity(min(1.0, genre * 0.75 + people * 0.2 + country * 0.05), hits.filter { it.second >= 0.35 }.map { it.first }, people)
    }

    private fun reason(item: Title, a: Affinity, quality: Double, fresh: Double, signals: List<Signal>): String {
        if (a.people >= 0.5) {
            for (p in item.directors + item.cast) {
                if (signals.any { p in it.item.directors || p in it.item.cast }) {
                    return if (p in item.directors) "Režie: $p" else "Hraje $p"
                }
            }
        }
        if (a.genres.isNotEmpty()) {
            val like = signals.filter { it.item.id != item.id && it.item.genres.any { g -> g in a.genres } }.maxByOrNull { it.weight }
            val genres = a.genres.take(2).joinToString(" a ")
            return if (like != null) "$genres, jako ${like.item.displayTitle}" else genres
        }
        if (fresh > 0.7 && quality > 0.7) return "Vysoce hodnocená novinka"
        if (quality > 0.78) return "Vysoké hodnocení"
        if (fresh > 0.7) return "Novinka"
        return item.genres.take(2).joinToString(", ")
    }

    fun recommend(
        candidates: List<Title>, taste: Taste, signals: List<Signal>,
        exclude: Set<String> = emptySet(), limit: Int = 30, minQuality: Double = 0.5,
    ): List<Pick> {
        val personal = taste.size > 0
        val trust = if (personal) min(1.0, 0.4 + taste.size / 20.0) else 0.0
        val wTaste = 0.55 * trust
        val wQuality = 0.3 + 0.35 * (1 - trust)
        val wFresh = 0.15 + 0.2 * (1 - trust)
        val out = LinkedHashMap<String, Pick>()
        for (item in candidates) {
            if (item.key in exclude || item.key in out) continue
            val quality = qualityScore(item)
            if (quality < minQuality) continue
            val fresh = freshnessScore(item)
            val a = if (personal) affinity(item, taste) else Affinity(0.0, emptyList(), 0.0)
            out[item.key] = Pick(item, wTaste * a.value + wQuality * quality + wFresh * fresh, reason(item, a, quality, fresh, signals))
        }
        val ranked = out.values.sortedByDescending { it.score }
        // Rozmanitost: každý další titul se stejným hlavním žánrem trochu ztrácí.
        val used = HashMap<String, Int>()
        return ranked.map { r ->
            val g = key(r.item.genres.firstOrNull() ?: "")
            val n = used[g] ?: 0
            used[g] = n + 1
            r.score * 0.94.pow(n) to r
        }.sortedByDescending { it.first }.take(limit).map { it.second }
    }

    fun topGenres(t: Taste, n: Int = 3): List<String> = t.genres.entries.sortedByDescending { it.value }.take(n).map { it.key }
}

object Genres {
    val LABELS = linkedMapOf(
        "action" to "Akční", "adventure" to "Dobrodružné", "animation" to "Animované", "biography" to "Životopisné",
        "cartoons" to "Kreslené", "comedy" to "Komedie", "crime" to "Krimi", "disaster" to "Katastrofické",
        "documentary" to "Dokumenty", "drama" to "Drama", "erotic" to "Erotické", "experimental" to "Experimentální",
        "fairytales" to "Pohádky", "family" to "Rodinné", "fantasy" to "Fantasy", "history" to "Historické",
        "horror" to "Horory", "imax" to "IMAX", "krimi" to "Kriminálky", "music" to "Hudební", "mystery" to "Mysteriózní",
        "psychological" to "Psychologické", "publicistic" to "Publicistika", "realitytv" to "Reality TV",
        "romance" to "Romantické", "sci-fi" to "Sci-fi", "sport" to "Sportovní", "talkshow" to "Talk show",
        "thriller" to "Thrillery", "war" to "Válečné", "western" to "Westerny",
    )
    private val BY_LABEL = LABELS.entries.associate { it.value.lowercase() to it.key }
    private val ALIASES = mapOf(
        "akční" to "action", "dobrodružný" to "adventure", "animovaný" to "animation", "životopisný" to "biography",
        "komedie" to "comedy", "krimi" to "crime", "dokumentární" to "documentary", "horor" to "horror",
        "rodinný" to "family", "historický" to "history", "hudební" to "music", "mysteriózní" to "mystery",
        "romantický" to "romance", "thriller" to "thriller", "válečný" to "war", "western" to "western", "pohádka" to "fairytales",
    )

    /** Český název žánru z API ("Krimi") → slug pro procházení ("crime"). */
    fun slug(name: String): String? {
        val k = name.trim().lowercase()
        if (k in LABELS) return k
        return BY_LABEL[k] ?: ALIASES[k]
    }

    /** Žánry nabízené v Procházet (jako na webu, bez okrajových). */
    val BROWSE = listOf("action", "comedy", "drama", "thriller", "crime", "horror", "sci-fi", "fantasy", "adventure",
        "animation", "family", "romance", "documentary", "war", "history", "mystery", "fairytales")
}

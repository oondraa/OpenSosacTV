package io.github.oondraa.opensosactv

import io.github.oondraa.opensosactv.api.Discovery
import io.github.oondraa.opensosactv.api.Kind
import io.github.oondraa.opensosactv.api.SosacClient
import io.github.oondraa.opensosactv.data.Recommend
import org.junit.Assume
import org.junit.Assert.assertTrue
import org.junit.Test

/** Naostro proti Sosáči. Spouští se jen s -Dlive=1 (síť). */
class LiveApiTest {
    @Test
    fun listsAndSerial() {
        Assume.assumeTrue(System.getProperty("live") == "1")
        val s = Discovery.settings()
        val c = SosacClient(s.sosacDomain, null, null)
        val movies = c.movies("popular").items
        assertTrue(movies.isNotEmpty())
        val m = movies.first()
        println("film: ${m.title} ${m.year} ${m.genres} csfd=${m.ratings.csfd} poster=${m.poster} stream=${m.streamId}")
        val serials = c.serials("popular").items
        val (serial, seasons) = c.serialOverview(serials.first().id)
        println("seriál: ${serial.title}, sérií ${seasons.size}, epizod ${seasons.sumOf { it.episodes.size }}")
        val eps = c.episodes("last-added").items
        println("epizoda: ${eps.first().serialTitle} ${eps.first().episodeTitle} thumb=${eps.first().thumbnail}")
        val g = c.genre(Kind.MOVIE, "comedy").items
        val picks = Recommend.recommend(g, Recommend.buildTaste(emptyList()), emptyList())
        println("doporučení: ${picks.take(3).map { it.item.title + " / " + it.reason }}")
    }
}

package io.github.oondraa.opensosactv.api

/** Stejné modely jako web (src/api/models.ts) a Kodi (api.py). */
enum class Kind { MOVIE, SERIAL, EPISODE }

data class LanguageTrack(val audio: String, val subtitles: String?, val raw: String)

data class Ratings(
    val csfd: Int? = null,
    val csfdVotes: Int? = null,
    val imdb: Double? = null,
    val imdbVotes: Int? = null,
)

data class WatchState(val position: Int?, val duration: Int?, val progress: Double, val finished: Boolean)

data class Title(
    val kind: Kind,
    val id: Long,
    val title: String,
    val originalTitle: String? = null,
    val year: Int? = null,
    val description: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val quality: String? = null,
    val languages: List<LanguageTrack> = emptyList(),
    val genres: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    val ratings: Ratings = Ratings(),
    val ageRating: Int? = null,
    val duration: Int? = null,
    val date: String? = null,
    val watch: WatchState = WatchState(null, null, 0.0, false),
    val streamId: String? = null,
    val directors: List<String> = emptyList(),
    val writers: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    // seriál
    val seasonCount: Int? = null,
    val episodeCount: Int? = null,
    // epizoda
    val season: Int = 0,
    val episode: Int = 0,
    val episodeTitle: String? = null,
    val serialTitle: String? = null,
    val serialId: Long? = null,
    val thumbnail: String? = null,
) {
    val key: String get() = "${kind.name}:$id"
    val isPlayable: Boolean get() = kind != Kind.SERIAL

    /** Název pro karty: u epizody název seriálu. */
    val displayTitle: String get() = if (kind == Kind.EPISODE) serialTitle ?: title else title
}

data class Season(val number: Int, val episodes: List<Title>)

data class Page(val items: List<Title>, val page: Int, val hasMore: Boolean)

data class Settings(
    val sosacDomain: String = DEFAULT_SOSAC_DOMAIN,
    val streamingProvider: String = DEFAULT_STREAMING_PROVIDER,
    val currentTopic: String? = null,
)

data class StreamVariant(val language: String, val quality: String, val resolveUrl: String)
data class SubtitleTrack(val language: String, val label: String, val url: String)
data class StreamOptions(val variants: List<StreamVariant>, val subtitles: List<SubtitleTrack>, val warning: String?)

data class StreamujAccount(val valid: Boolean, val vip: Boolean, val resultCode: Int, val expiration: String?, val message: String?)

class ApiError(val kind: String, message: String, val status: Int? = null) : Exception(message)

const val DEFAULT_SOSAC_DOMAIN = "kodi-api.sosac.to"
const val DEFAULT_STREAMING_PROVIDER = "www.streamuj.tv"

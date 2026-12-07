// what the provider knows about a show and its episodes, and how each one gets the id mochy keeps
package io.github.aimdi.podcasts

import java.security.MessageDigest
import java.util.Base64

/**
 * A podcast. [key] is "i" + its Apple Podcasts number, or "u" + a hash of its feed link for a show
 * someone added by RSS link.
 */
internal data class Show(
    val key: String,
    val title: String,
    val author: String = "",
    val artistId: Long? = null,
    val feedUrl: String? = null,
    val image: String? = null,
    val description: String? = null,
    val explicit: Boolean = false,
    val link: String? = null,
    /** one of apple's top-level podcast genres, when the directory said which */
    val genreId: Int? = null,
) {
    val itunesId: Long? get() = if (key.startsWith("i")) key.drop(1).toLongOrNull() else null
    val albumId: String get() = Ids.ShowPrefix + key
}

internal data class Episode(
    val id: String,
    val showKey: String,
    val title: String,
    val audioUrl: String,
    val mimeType: String = "audio/mpeg",
    val durationSec: Int? = null,
    val publishedMs: Long? = null,
    val image: String? = null,
    val description: String? = null,
    val explicit: Boolean = false,
    val link: String? = null,
)

/** a show with its episodes, newest first */
internal data class Feed(val show: Show, val episodes: List<Episode>)

internal object Ids {
    const val ShowPrefix = "pod_"
    const val ArtistPrefix = "podartist_"
    const val GenrePrefix = "podgenre_"

    // mochy only shows a line of "artists" under a song, so that line is where the show's name and the episode's day go.
    // each needs an id of its own: without one mochy files it as an artist typed in by hand and lists it in the library
    const val ShowArtistPrefix = "podshow_"
    const val DayArtistPrefix = "podday_"
    const val RelatedPrefix = "podrel_"

    fun showArtist(showKey: String): String = ShowArtistPrefix + showKey

    /** [stamp] is the day as yyyymmdd: one "artist" per show and day, since mochy keeps one name per id */
    fun dayArtist(showKey: String, stamp: String): String = "$DayArtistPrefix${stamp}_$showKey"

    /** the show behind either of those two ids */
    fun showKeyOfArtist(artistId: String): String? = when {
        artistId.startsWith(ShowArtistPrefix) -> artistId.removePrefix(ShowArtistPrefix)
        artistId.startsWith(DayArtistPrefix) -> artistId.removePrefix(DayArtistPrefix).substringAfter('_', "")
        else -> null
    }?.takeIf { it.length > 1 }

    // mochy only tells a source module the id of a song when it's 11 letters, digits, - or _ (the shape of a
    // youtube id), so an episode's id is exactly that: 5 for its show and 6 for the episode itself
    private val EpisodeShape = Regex("[A-Za-z0-9_-]{11}")
    private const val ShowChars = 5
    private const val EpisodeChars = 6

    fun isEpisodeId(id: String): Boolean = EpisodeShape.matches(id)

    fun showHash(showKey: String): String = hash("show:$showKey", ShowChars)

    fun showHashOf(episodeId: String): String = episodeId.take(ShowChars)

    /** [episodeKey] is the episode's guid from the feed, or its audio link when it has none */
    fun episodeId(showKey: String, episodeKey: String): String = showHash(showKey) + hash("ep:${episodeKey.trim()}", EpisodeChars)

    fun feedKey(feedUrl: String): String = "u" + hash("feed:${feedUrl.trim()}", 10)

    fun showKeyOf(albumId: String): String? = albumId.removePrefix(ShowPrefix).takeIf { albumId.startsWith(ShowPrefix) && it.length > 1 }

    private fun hash(text: String, chars: Int): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).take(chars)
    }
}

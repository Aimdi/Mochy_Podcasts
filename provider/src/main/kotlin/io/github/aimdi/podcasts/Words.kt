// the few words the module itself puts on screen, in the language mochy is set to
package io.github.aimdi.podcasts

import java.util.Locale

internal class Words private constructor(val locale: Locale, private val german: Boolean) {
    val newEpisodes get() = if (german) "Neue Folgen" else "New episodes"
    val newEpisodesPlaylist get() = if (german) "Podcasts: Neue Folgen" else "Podcasts: New episodes"
    val fromYourShows get() = if (german) "Aus deinen Podcasts" else "From shows you follow"
    val fromListened get() = if (german) "Aus Podcasts, die du hörst" else "From shows you listen to"
    fun fromShows(following: Boolean) = if (following) fromYourShows else fromListened
    val yourShows get() = if (german) "Deine Podcasts" else "Your shows"
    val topShows get() = if (german) "Top-Podcasts" else "Top shows"
    val podcasts get() = "Podcasts"
    val episodes get() = if (german) "Folgen" else "Episodes"
    val latestEpisodes get() = if (german) "Neueste Folgen" else "Latest episodes"
    val genres get() = if (german) "Podcast-Kategorien" else "Podcast genres"
    val podcast get() = "Podcast"
    val noAnswer get() = if (german) "Die Podcast-Suche antwortet gerade nicht" else "Podcast search isn't answering right now"
    val offline get() = if (german) "Mochy ist offline, die Podcast-Suche braucht Internet" else "Mochy is offline, podcast search needs the internet"
    val tooManyQuestions get() = if (german) "zu viele Anfragen, in einer Minute erneut versuchen" else "too many requests, try again in a minute"

    val listenNow get() = if (german) "Jetzt hören" else "Listen now"
    val follow get() = if (german) "Abonnieren" else "Follow"
    val unfollow get() = if (german) "Abbestellen" else "Unfollow"
    val tapToFollow get() = if (german) "Tippen zum Abonnieren · neue Folgen auf der Startseite" else "Tap to follow · new episodes on Home"
    val tapToUnfollow get() = if (german) "✓ Abonniert · tippen zum Abbestellen" else "✓ Following · tap to unfollow"
    val following get() = if (german) "✓ Abonniert" else "✓ Following"
    val playedLately get() = if (german) "Zuletzt gehört" else "Played lately"
    val popular get() = if (german) "Beliebt" else "Popular"
    val recentlyPlayed get() = if (german) "Zuletzt gehört" else "Recently played"
    val popularNow get() = if (german) "Gerade beliebt" else "Popular now"
    val newestOfTheChart get() = if (german) "Die neuesten Folgen der Top-Podcasts" else "The newest episodes of the top shows"
    val noAccount get() = if (german) "Kein Konto nötig" else "No account needed"

    fun topIn(genre: String) = if (german) "Top in $genre" else "Top in $genre"
    fun by(author: String) = if (german) "Podcast von $author" else "Podcast by $author"

    fun genre(genre: Genre): String = if (german) GermanGenres[genre.id] ?: genre.name else genre.name

    companion object {
        /** [hl] is mochy's language code, "de" or "de-DE" style */
        fun of(hl: String?): Words {
            val tag = hl?.trim().orEmpty().replace('_', '-')
            val locale = runCatching { Locale.forLanguageTag(tag) }.getOrNull()?.takeIf { it.language.isNotEmpty() } ?: Locale.ENGLISH
            return Words(locale, locale.language == "de")
        }

        private val GermanGenres = mapOf(
            1489 to "Nachrichten", 1303 to "Comedy", 1488 to "True Crime", 1324 to "Gesellschaft und Kultur",
            1318 to "Technologie", 1321 to "Wirtschaft", 1533 to "Wissenschaft", 1487 to "Geschichte",
            1512 to "Gesundheit und Fitness", 1545 to "Sport", 1304 to "Bildung", 1301 to "Kunst",
            1309 to "TV und Film", 1310 to "Musik", 1483 to "Fiktion", 1502 to "Freizeit",
            1305 to "Kinder und Familie", 1314 to "Religion und Spiritualität", 1511 to "Regierung",
        )
    }
}

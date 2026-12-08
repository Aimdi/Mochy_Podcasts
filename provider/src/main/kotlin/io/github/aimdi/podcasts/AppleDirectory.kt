// apple's public podcast directory: search, the top charts and looking a show up by its number. no key, no account
package io.github.aimdi.podcasts

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

internal data class Author(val id: Long, val name: String)

internal data class Genre(val id: Int, val name: String, val color: Long)

/** [get] fetches a link and gives back its text, or null when the answer wasn't a good one */
internal class AppleDirectory(private val get: (url: String) -> String?) {

    /** [country] null asks without one, which apple answers from its us storefront */
    fun searchShows(query: String, country: String?, limit: Int): List<Show> =
        results("$Base/search?media=podcast&entity=podcast&limit=$limit${inCountry(country)}&term=${Text.encode(query)}")
            .mapNotNull(::showOf)

    /** each episode comes with the show it belongs to, enough to list both */
    fun searchEpisodes(query: String, country: String?, limit: Int): List<Pair<Show, Episode>> =
        results("$Base/search?media=podcast&entity=podcastEpisode&limit=$limit${inCountry(country)}&term=${Text.encode(query)}")
            .mapNotNull { row -> showOfEpisode(row)?.let { show -> episodeOf(row, show)?.let { show to it } } }

    fun searchAuthors(query: String, country: String?, limit: Int): List<Author> =
        results("$Base/search?media=podcast&entity=podcastAuthor&limit=$limit${inCountry(country)}&term=${Text.encode(query)}")
            .mapNotNull { row ->
                val id = row.long("artistId") ?: return@mapNotNull null
                Author(id, row.text("artistName") ?: return@mapNotNull null)
            }

    private fun inCountry(country: String?) = if (country == null) "" else "&country=$country"

    fun show(itunesId: Long): Show? = results("$Base/lookup?id=$itunesId&entity=podcast").firstNotNullOfOrNull(::showOf)

    /** the newest episodes as the directory lists them, for a show whose own feed can't be read */
    fun episodes(itunesId: Long, limit: Int): Feed? {
        val rows = results("$Base/lookup?id=$itunesId&entity=podcastEpisode&limit=${limit.coerceIn(1, 200)}")
        val show = rows.firstNotNullOfOrNull(::showOf) ?: return null
        return Feed(show, rows.mapNotNull { episodeOf(it, show) }.distinctBy { it.id })
    }

    fun authorShows(artistId: Long): Pair<String?, List<Show>> {
        val rows = results("$Base/lookup?id=$artistId&entity=podcast&limit=100")
        val name = rows.firstOrNull { it.text("wrapperType") == "artist" }?.text("artistName")
        return name to rows.mapNotNull(::showOf)
    }

    /** the chart for a country, or for one genre in it */
    fun topShows(country: String, genreId: Int?, limit: Int): List<Show> {
        val genre = if (genreId != null) "/genre=$genreId" else ""
        // without explicit=true apple leaves every show marked explicit out, and many of the biggest ones are
        val chart = chartOf(parse(get("$Base/$country/rss/toppodcasts/limit=$limit$genre/explicit=true/json")), genreId)
        if (chart.isNotEmpty() || genreId != null) return chart
        // apple's newer chart service, which has no genres, for when the old one is quiet
        return newChart(parse(get("https://$ChartHost/api/v2/$country/podcasts/top/${limit.coerceIn(1, 100)}/podcasts.json")))
    }

    // {"feed":{"results":[{"id":"1200361736","name":…,"artistName":…,"artworkUrl100":…,"url":…,"genres":[{"genreId":"1489"}]}]}}
    private fun newChart(root: JsonObject?): List<Show> =
        root?.obj("feed")?.get("results").asObjects().mapNotNull { row ->
            val id = row.long("id") ?: return@mapNotNull null
            Show(
                key = "i$id",
                title = row.text("name") ?: return@mapNotNull null,
                author = row.text("artistName").orEmpty(),
                artistId = row.text("artistUrl")?.let(::artistIdIn),
                image = Text.artwork(row.text("artworkUrl100")),
                link = row.text("url")?.substringBefore('?'),
                genreId = genreIn(row["genres"].asObjects().mapNotNull { it.text("genreId") }),
            )
        }.distinctBy { it.key }

    private fun chartOf(root: JsonObject?, genreId: Int?): List<Show> {
        root ?: return emptyList()
        val feed = root["feed"] as? JsonObject ?: return emptyList()
        // a chart with a single show comes as one object instead of a list
        val entries = when (val entry = feed["entry"]) {
            is JsonArray -> entry.filterIsInstance<JsonObject>()
            is JsonObject -> listOf(entry)
            else -> emptyList()
        }
        return entries.mapNotNull { e ->
            val id = e.obj("id")?.obj("attributes")?.text("im:id")?.toLongOrNull() ?: return@mapNotNull null
            val artist = e.obj("im:artist")
            Show(
                key = "i$id",
                title = e.obj("im:name")?.text("label") ?: return@mapNotNull null,
                author = artist?.text("label").orEmpty(),
                artistId = artist?.obj("attributes")?.text("href")?.let(::artistIdIn),
                image = Text.artwork((e["im:image"] as? JsonArray)?.filterIsInstance<JsonObject>()?.lastOrNull()?.text("label")),
                description = Text.plain(e.obj("summary")?.text("label")),
                link = e.obj("id")?.text("label")?.substringBefore('?'),
                genreId = genreId ?: genreIn(listOfNotNull(e.obj("category")?.obj("attributes")?.text("im:id"))),
            )
        }.distinctBy { it.key }
    }

    private fun results(url: String): List<JsonObject> =
        (parse(get(url))?.get("results") as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    private fun parse(text: String?): JsonObject? =
        text?.let { runCatching { Lenient.parseToJsonElement(it) as? JsonObject }.getOrNull() }

    private fun showOf(row: JsonObject): Show? {
        if (row.text("kind") != "podcast" && row.text("wrapperType") != "track") return null
        if (row.text("kind") == "podcast-episode") return null
        val id = row.long("collectionId") ?: row.long("trackId") ?: return null
        return Show(
            key = "i$id",
            title = row.text("collectionName") ?: row.text("trackName") ?: return null,
            author = row.text("artistName").orEmpty(),
            artistId = row.long("artistId"),
            feedUrl = row.text("feedUrl")?.takeIf { it.startsWith("http") },
            image = Text.artwork(row.text("artworkUrl600") ?: row.text("artworkUrl100")),
            explicit = row.text("collectionExplicitness") == "explicit" || row.text("contentAdvisoryRating").equals("Explicit", true),
            link = row.text("collectionViewUrl")?.substringBefore('?'),
            genreId = genreIn((row["genreIds"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty())
                ?: Genres.firstOrNull { it.name.equals(row.text("primaryGenreName"), ignoreCase = true) }?.id,
        )
    }

    // the first of a show's genres that is one of the top-level ones the charts are split by
    private fun genreIn(ids: List<String>): Int? = ids.firstNotNullOfOrNull { id -> id.toIntOrNull()?.takeIf { n -> Genres.any { it.id == n } } }

    private fun showOfEpisode(row: JsonObject): Show? {
        if (row.text("kind") != "podcast-episode" && row.text("wrapperType") != "podcastEpisode") return null
        val id = row.long("collectionId") ?: return null
        return Show(
            key = "i$id",
            title = row.text("collectionName") ?: return null,
            // an episode row doesn't name the publisher, the show's own page fills that in later
            artistId = (row["artistIds"] as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.longOrNull },
            feedUrl = row.text("feedUrl")?.takeIf { it.startsWith("http") },
            image = Text.artwork(row.text("artworkUrl600") ?: row.text("artworkUrl160")),
            link = row.text("collectionViewUrl")?.substringBefore('?'),
        )
    }

    private fun episodeOf(row: JsonObject, show: Show): Episode? {
        if (row.text("kind") != "podcast-episode" && row.text("wrapperType") != "podcastEpisode") return null
        val audio = row.text("episodeUrl")?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        val type = when (row.text("episodeFileExtension")?.lowercase()) {
            "m4a", "aac" -> "audio/mp4"
            "mp4", "m4v", "mov" -> "video/mp4"
            "ogg", "opus" -> "audio/ogg"
            "mp3" -> "audio/mpeg"
            else -> null
        }
        return Episode(
            id = Ids.episodeId(show.key, row.text("episodeGuid")?.trim()?.takeIf { it.isNotEmpty() } ?: audio),
            showKey = show.key,
            title = row.text("trackName") ?: return null,
            audioUrl = audio,
            mimeType = Text.mimeType(type, audio),
            durationSec = row.long("trackTimeMillis")?.takeIf { it > 0 }?.let { (it / 1000).toInt() },
            publishedMs = Text.dateMillis(row.text("releaseDate")),
            image = Text.artwork(row.text("artworkUrl600") ?: row.text("artworkUrl160")) ?: show.image,
            description = Text.plain(row.text("description") ?: row.text("shortDescription")),
            explicit = row.text("contentAdvisoryRating").equals("Explicit", true),
            link = row.text("trackViewUrl")?.substringBefore("&uo="),
        )
    }

    companion object {
        const val Host = "itunes.apple.com"
        const val ChartHost = "rss.marketingtools.apple.com"
        private const val Base = "https://$Host"
        private val Lenient = Json { ignoreUnknownKeys = true; isLenient = true }

        private val ArtistLink = Regex("/(?:id)?(\\d{3,})(?:\\?|$)")
        private val ShowLink = Regex("(?:/id|[?&]id=)(\\d{3,})")

        fun artistIdIn(link: String): Long? = ArtistLink.find(link)?.groupValues?.get(1)?.toLongOrNull()

        /** the show's number out of an apple podcasts link, or the number on its own */
        fun showIdIn(link: String): Long? {
            val text = link.trim()
            text.toLongOrNull()?.let { return it.takeIf { n -> n > 0 } }
            if ("apple.com" !in text) return null
            return ShowLink.find(text)?.groupValues?.get(1)?.toLongOrNull()
        }

        /** apple's podcast genres, the ones its charts are split by */
        val Genres = listOf(
            Genre(1489, "News", 0xFFE5484D),
            Genre(1303, "Comedy", 0xFFF5A524),
            Genre(1488, "True Crime", 0xFF6E56CF),
            Genre(1324, "Society & Culture", 0xFF12A594),
            Genre(1318, "Technology", 0xFF3E63DD),
            Genre(1321, "Business", 0xFF30A46C),
            Genre(1533, "Science", 0xFF0091FF),
            Genre(1487, "History", 0xFFAD7F58),
            Genre(1512, "Health & Fitness", 0xFF46A758),
            Genre(1545, "Sports", 0xFFF76B15),
            Genre(1304, "Education", 0xFF7C66DC),
            Genre(1301, "Arts", 0xFFD6409F),
            Genre(1309, "TV & Film", 0xFFE54666),
            Genre(1310, "Music", 0xFFAB4ABA),
            Genre(1483, "Fiction", 0xFF8E4EC6),
            Genre(1502, "Leisure", 0xFF00A2C7),
            Genre(1305, "Kids & Family", 0xFFFFB224),
            Genre(1314, "Religion & Spirituality", 0xFF978365),
            Genre(1511, "Government", 0xFF8B8D98),
        )

        /** the storefronts offered in the module's settings; any other two-letter code still works through mochy's own region */
        val Countries = listOf(
            "us" to "United States", "gb" to "United Kingdom", "ca" to "Canada", "au" to "Australia",
            "de" to "Germany", "at" to "Austria", "ch" to "Switzerland", "fr" to "France", "es" to "Spain",
            "it" to "Italy", "nl" to "Netherlands", "be" to "Belgium", "se" to "Sweden", "no" to "Norway",
            "dk" to "Denmark", "fi" to "Finland", "pl" to "Poland", "pt" to "Portugal", "ie" to "Ireland",
            "br" to "Brazil", "mx" to "Mexico", "ar" to "Argentina", "in" to "India", "id" to "Indonesia",
            "jp" to "Japan", "kr" to "South Korea", "tr" to "Türkiye", "za" to "South Africa", "nz" to "New Zealand",
        )
    }
}

internal fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.takeIf { it.isNotBlank() }

internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }

internal fun JsonObject.bool(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonElement?.asObjects(): List<JsonObject> = (this as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

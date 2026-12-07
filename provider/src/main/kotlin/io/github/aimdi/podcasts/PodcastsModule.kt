// Mochy Podcasts: a catalog pack for Mochy Music (github.com/realidkroo/mochy-music) where shows are albums and episodes are songs.
// Search and charts come from Apple's public podcast directory, episodes from each show's own rss feed.
package io.github.aimdi.podcasts

import com.mochyy.mochymusic.module.CatalogModule
import com.mochyy.mochymusic.module.CatalogSessionConfig
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.FieldKind
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.ItemListModule
import com.mochyy.mochymusic.module.ItemProblem
import com.mochyy.mochymusic.module.ItemsAdded
import com.mochyy.mochymusic.module.MODULE_API_VERSION
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleField
import com.mochyy.mochymusic.module.ModuleFields
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.ModuleItem
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.AlbumPage
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.ArtistPage
import com.mochyy.mochymusic.module.catalog.ArtistSection
import com.mochyy.mochymusic.module.catalog.BackendAudioStream
import com.mochyy.mochymusic.module.catalog.BrowseEndpoint
import com.mochyy.mochymusic.module.catalog.BrowseResult
import com.mochyy.mochymusic.module.catalog.CatalogAlbumRef
import com.mochyy.mochymusic.module.catalog.CatalogArtistRef
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.ChartsPage
import com.mochyy.mochymusic.module.catalog.ExplorePage
import com.mochyy.mochymusic.module.catalog.HomePage
import com.mochyy.mochymusic.module.catalog.MediaInfo
import com.mochyy.mochymusic.module.catalog.MoodAndGenres
import com.mochyy.mochymusic.module.catalog.NextResult
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SearchResult
import com.mochyy.mochymusic.module.catalog.SearchSuggestions
import com.mochyy.mochymusic.module.catalog.SearchSummary
import com.mochyy.mochymusic.module.catalog.SearchSummaryPage
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

class PodcastsModule : CatalogModule, SourceModule, ModuleFields, ItemListModule {

    override val info = ModuleInfo(
        id = Id,
        name = "Podcasts",
        version = Version,
        description = "Search, browse and play podcasts. Shows are albums, episodes are songs.",
        apiVersion = MODULE_API_VERSION,
        sourceUrl = SourceUrl,
        author = "aimdi",
    )

    override val adds: Set<ModuleFeature> = setOf(ModuleFeature.Catalog, ModuleFeature.AudioSource)

    /** the clock, so a test can make an hour pass */
    internal var now: () -> Long = System::currentTimeMillis

    private var host: ModuleHost? = null
    private val directory = AppleDirectory(::getText)

    // what's been looked at lately. none of it is needed to play: an episode is found again from its show's feed
    private val shows = Remembered<String, Show>(600, 24 * Hour) { now() }
    private val feeds = Remembered<String, Feed>(8, 20 * Minute) { now() }
    private val episodes = Remembered<String, Episode>(800, 6 * Hour) { now() }
    private val charts = Remembered<String, List<Show>>(40, Hour) { now() }
    private val searches = Remembered<String, Any>(40, 10 * Minute) { now() }
    private val feedLocks = ConcurrentHashMap<String, Any>()
    private val saved = ConcurrentHashMap.newKeySet<String>()
    private val suggestionTimes = ArrayDeque<Long>()

    @Volatile private var subscriptions: List<Show> = emptyList()
    @Volatile private var region = "us"
    @Volatile private var offline = false
    @Volatile private var countryPick = Auto
    @Volatile private var episodeLimit = 300
    @Volatile private var oldestFirst = false

    // ---- the module itself ----

    override fun attach(host: ModuleHost) {
        this.host = host
        subscriptions = readSubscriptions(host)
    }

    override val fields: List<ModuleField> = listOf(
        ModuleField(
            id = FieldCountry,
            label = "Country",
            kind = FieldKind.Select,
            options = listOf(StreamOption(Auto, "Same as Mochy", "Follows the content region set in Mochy")) +
                AppleDirectory.Countries.map { (code, name) -> StreamOption(code, name, "") },
            default = Auto,
            description = "Whose charts you see, and which shows come first in search",
        ),
        ModuleField(
            id = FieldLimit,
            label = "Episodes per show",
            kind = FieldKind.Select,
            options = listOf(
                StreamOption("100", "100", "Opens fastest"),
                StreamOption("300", "300", ""),
                StreamOption("1000", "1000", ""),
                StreamOption("all", "All of them", "Shows with thousands of episodes take a moment to open"),
            ),
            default = "300",
            description = "How many episodes a show's page lists",
        ),
        ModuleField(
            id = FieldOrder,
            label = "Episode order",
            kind = FieldKind.Select,
            options = listOf(
                StreamOption("newest", "Newest first", ""),
                StreamOption("oldest", "Oldest first", "For stories you listen to from the start"),
            ),
            default = "newest",
        ),
    )

    override fun onFields(values: Map<String, String>) {
        val country = values[FieldCountry]?.trim()?.lowercase()?.takeIf { it == Auto || CountryCode.matches(it) } ?: Auto
        if (country != countryPick) {
            countryPick = country
            charts.clear()
            searches.clear()
        }
        episodeLimit = when (val pick = values[FieldLimit]?.trim()?.lowercase()) {
            "all" -> Int.MAX_VALUE
            else -> pick?.toIntOrNull()?.coerceIn(10, 5000) ?: 300
        }
        oldestFirst = values[FieldOrder]?.trim()?.lowercase() == "oldest"
    }

    override fun configureSession(config: CatalogSessionConfig) {
        offline = config.offline
        val gl = config.locale.gl.trim().lowercase().takeIf { CountryCode.matches(it) } ?: "us"
        if (gl != region) {
            region = gl
            if (countryPick == Auto) {
                charts.clear()
                searches.clear()
            }
        }
    }

    override fun trimMemory() {
        feeds.clear()
        searches.clear()
    }

    override fun forceRefreshStream(itemId: String) {
        episodes.remove(itemId)
        host?.storage?.get(ShowOfHash + Ids.showHashOf(itemId))?.let(feeds::remove)
    }

    private val country: String get() = if (countryPick == Auto) region else countryPick

    // ---- search ----

    override suspend fun searchSummary(query: String): SearchSummaryPage = io {
        val text = query.trim()
        if (text.isEmpty()) return@io SearchSummaryPage()
        // a show's link pasted into search opens that show, the same as searching for its name
        if (looksLikeLink(text)) {
            val show = showAt(text).getOrNull() ?: return@io SearchSummaryPage()
            val latest = runCatching { loadFeed(show.key) }.getOrNull()?.episodes.orEmpty().take(10)
            return@io SearchSummaryPage(
                listOfNotNull(
                    SearchSummary(SectionShows, listOf(albumOf(show))),
                    latest.takeIf { it.isNotEmpty() }?.let { SearchSummary(SectionEpisodes, it.map { episode -> songOf(episode, show) }) },
                ),
            )
        }
        val (foundShows, foundEpisodes) = coroutineScope {
            val a = async(Dispatchers.IO) { searchShows(text, FullSearchShows) }
            val b = async(Dispatchers.IO) { searchEpisodes(text, 25) }
            a.await() to b.await()
        }
        // mochy always heads the first section "Exact matches", whatever it's called here. so the shows named like what
        // was typed go there, and every other show sits under a heading of its own that does say Podcasts
        val words = text.lowercase()
        val exact = foundShows.filter { it.title.lowercase().startsWith(words) }.take(ExactMatches).ifEmpty { foundShows.take(1) }
        val others = foundShows - exact.toSet()
        SearchSummaryPage(
            listOfNotNull(
                exact.takeIf { it.isNotEmpty() }?.let { SearchSummary(SectionShows, it.map(::albumOf)) },
                others.takeIf { it.isNotEmpty() }?.let { SearchSummary(SectionShows, it.map(::albumOf)) },
                foundEpisodes.takeIf { it.isNotEmpty() }?.let { SearchSummary(SectionEpisodes, it.map { (show, episode) -> songOf(episode, show) }) },
            ),
        )
    }

    override suspend fun search(query: String, filter: SearchFilter): SearchResult = io {
        val text = query.trim()
        if (text.isEmpty()) return@io SearchResult()
        if (looksLikeLink(text)) {
            val show = showAt(text).getOrNull() ?: return@io SearchResult()
            return@io SearchResult(
                when (filter.value) {
                    SearchFilter.FILTER_ALBUM.value, SearchFilter.FILTER_FEATURED_PLAYLIST.value, SearchFilter.FILTER_COMMUNITY_PLAYLIST.value -> listOf(albumOf(show))
                    SearchFilter.FILTER_SONG.value -> runCatching { loadFeed(show.key) }.getOrNull()?.episodes.orEmpty().take(50).map { songOf(it, show) }
                    else -> emptyList()
                },
            )
        }
        val items: List<CatalogItem> = when (filter.value) {
            SearchFilter.FILTER_ALBUM.value -> searchShows(text, 50).map(::albumOf)
            SearchFilter.FILTER_ARTIST.value -> searchAuthors(text).map { ArtistItem(id = Ids.ArtistPrefix + it.id, title = it.name, channelId = Ids.ArtistPrefix + it.id) }
            // mochy's chips are made for music and a pack can't rename them. a podcast has no playlists, so rather than
            // an empty page those two chips list the shows as well
            SearchFilter.FILTER_FEATURED_PLAYLIST.value, SearchFilter.FILTER_COMMUNITY_PLAYLIST.value -> searchShows(text, 50).map(::albumOf)
            else -> searchEpisodes(text, 50).map { (show, episode) -> songOf(episode, show) }
        }
        SearchResult(items)
    }

    /**
     * shows while you type. the ones already at hand (followed, in the charts, seen lately) come first and cost nothing;
     * the directory is only asked from the third letter on, and not more often than it puts up with
     */
    override suspend fun searchSuggestions(query: String): SearchSuggestions = io {
        val text = query.trim()
        if (text.length < 2) return@io SearchSuggestions()
        if (looksLikeLink(text)) {
            // only apple's links here: reading a whole feed for every letter typed would be too much
            val show = AppleDirectory.showIdIn(text)?.let { id -> shows.get("i$id") ?: directory.show(id)?.let(::note) }
            return@io SearchSuggestions(recommendedItems = listOfNotNull(show).map(::albumOf))
        }
        val words = text.lowercase()
        val followed = subscriptions.map { shows.get(it.key) ?: it }
        val atHand = (followed + shows.values()).distinctBy { it.key }
            .filter { words in it.title.lowercase() }
            .sortedBy { if (it.title.lowercase().startsWith(words)) 0 else 1 }
        val found = if (text.length >= 3) runCatching { suggestedShows(text) }.getOrDefault(emptyList()) else emptyList()
        val all = (atHand.take(SuggestionsAtHand) + found).distinctBy { it.key }.take(SuggestionSize)
        SearchSuggestions(queries = all.map { it.title }.distinct().take(SuggestionQueries), recommendedItems = all.map(::albumOf))
    }

    // the same question the full search asks, so pressing enter after the suggestions costs no second request
    @Suppress("UNCHECKED_CAST")
    private fun suggestedShows(text: String): List<Show> {
        (searches.get("$country|shows|$FullSearchShows|${text.lowercase()}") as? List<Show>)?.let { return it }
        if (!mayAskForSuggestions()) return emptyList()
        return searchShows(text, FullSearchShows)
    }

    @Synchronized
    private fun mayAskForSuggestions(): Boolean {
        val time = now()
        while (suggestionTimes.isNotEmpty() && time - suggestionTimes.first() > Minute) suggestionTimes.removeFirst()
        if (suggestionTimes.size >= SuggestionsPerMinute) return false
        suggestionTimes.addLast(time)
        return true
    }

    private fun looksLikeLink(text: String): Boolean =
        ' ' !in text && (text.startsWith("http://") || text.startsWith("https://") || text.startsWith("feed://"))

    /** the show behind an apple podcasts link or a feed link */
    private fun showAt(link: String): Result<Show> {
        var text = link.trim()
        AppleDirectory.showIdIn(text)?.let { id ->
            val show = shows.get("i$id")?.takeIf { it.feedUrl != null } ?: directory.show(id)
                ?: return Result.failure(NoShow(if (offline) ItemProblem.Unreachable else ItemProblem.NothingFound))
            return Result.success(note(show))
        }
        if (text.startsWith("feed://")) text = "https://" + text.removePrefix("feed://")
        if (!text.startsWith("http://") && !text.startsWith("https://")) text = "https://$text"
        val key = Ids.feedKey(text)
        feeds.get(key)?.let { return Result.success(it.show) }
        val bytes = download(text) ?: return Result.failure(NoShow(ItemProblem.Unreachable))
        val feed = RssFeed.parse(bytes, key, text)?.takeIf { it.episodes.isNotEmpty() } ?: return Result.failure(NoShow(ItemProblem.NothingFound))
        feeds.put(key, feed)
        val show = note(feed.show)
        keep(show)
        return Result.success(show)
    }

    private class NoShow(val problem: ItemProblem) : Exception()

    private fun searchShows(query: String, limit: Int): List<Show> = searched("shows|$limit|$query") {
        directory.searchShows(query, country, limit).onEach(::note)
    }

    private fun searchEpisodes(query: String, limit: Int): List<Pair<Show, Episode>> = searched("episodes|$limit|$query") {
        directory.searchEpisodes(query, country, limit).map { (found, episode) ->
            // an episode in the results can be played straight away, so its show has to be findable again after a restart
            val show = note(found)
            keep(show)
            episodes.put(episode.id, episode)
            show to episode
        }
    }

    private fun searchAuthors(query: String): List<Author> = searched("authors|$query") { directory.searchAuthors(query, country, 20) }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> searched(key: String, load: () -> List<T>): List<T> {
        val full = "$country|${key.lowercase()}"
        (searches.get(full) as? List<T>)?.let { return it }
        // an empty answer is as likely a hiccup as a real nothing, so it isn't kept
        return load().also { if (it.isNotEmpty()) searches.put(full, it) }
    }

    // ---- home, charts and genres ----

    override suspend fun home(continuation: String?, params: String?): HomePage = io {
        if (continuation != null) return@io HomePage()
        val chips = AppleDirectory.Genres.map { genre ->
            HomePage.Chip(
                title = genre.name,
                endpoint = BrowseEndpoint(browseId = HomeId, params = GenreParam + genre.id),
                deselectEndPoint = BrowseEndpoint(browseId = HomeId),
            )
        }
        val picked = params?.removePrefix(GenreParam)?.toIntOrNull()?.let { id -> AppleDirectory.Genres.firstOrNull { it.id == id } }
        if (picked != null) {
            val top = topShows(picked.id)
            return@io HomePage(chips, listOfNotNull(shelf("Top in ${picked.name}", top, picked)))
        }

        val followed = subscriptions
        coroutineScope {
            val latest = async(Dispatchers.IO) { latestFromFollowed(followed) }
            val overall = async(Dispatchers.IO) { topShows(null) }
            val byGenre = HomeGenres.map { genre -> async(Dispatchers.IO) { genre to topShows(genre.id) } }
            val sections = ArrayList<HomePage.Section>()
            latest.await().takeIf { it.isNotEmpty() }?.let { songs ->
                sections += HomePage.Section(title = "New episodes", label = "From shows you follow", thumbnail = songs.first().thumbnail, items = songs)
            }
            if (followed.isNotEmpty()) {
                sections += HomePage.Section(title = "Your shows", items = followed.map { albumOf(shows.get(it.key) ?: it) })
            }
            shelf("Top shows", overall.await(), null)?.let { sections += it }
            byGenre.awaitAll().forEach { (genre, top) -> shelf(genre.name, top, genre)?.let { sections += it } }
            HomePage(chips, sections)
        }
    }

    private fun shelf(title: String, top: List<Show>, genre: Genre?): HomePage.Section? {
        if (top.isEmpty()) return null
        return HomePage.Section(
            title = title,
            label = if (genre == null) "Podcasts" else "Top podcasts",
            endpoint = genre?.let { BrowseEndpoint(browseId = Ids.GenrePrefix + it.id) },
            items = top.take(ShelfSize).map(::albumOf),
        )
    }

    // the newest episode of each followed show, newest first
    private suspend fun latestFromFollowed(followed: List<Show>): List<SongItem> = coroutineScope {
        followed.take(MaxFollowedOnHome).map { show ->
            async(Dispatchers.IO) { runCatching { loadFeed(show.key) }.getOrNull()?.let { feed -> feed.episodes.firstOrNull()?.let { feed.show to it } } }
        }.awaitAll().filterNotNull()
            .sortedByDescending { (_, episode) -> episode.publishedMs ?: 0L }
            .map { (show, episode) -> songOf(episode, show) }
    }

    private fun topShows(genreId: Int?): List<Show> {
        val key = "$country|${genreId ?: 0}"
        charts.get(key)?.let { return it }
        return directory.topShows(country, genreId, ChartSize).onEach(::note).also { if (it.isNotEmpty()) charts.put(key, it) }
    }

    override suspend fun explore(): ExplorePage = io {
        ExplorePage(newReleaseAlbums = topShows(null).take(ShelfSize).map(::albumOf), moodAndGenres = genreItems())
    }

    override suspend fun newReleaseAlbums(): List<AlbumItem> = io { topShows(null).map(::albumOf) }

    override suspend fun charts(continuation: String?): ChartsPage = io {
        if (continuation != null) return@io ChartsPage()
        val top = topShows(null).map(::albumOf)
        ChartsPage(if (top.isEmpty()) emptyList() else listOf(ChartsPage.ChartSection("Top shows", top, ChartsPage.ChartType.TOP)))
    }

    override suspend fun moodAndGenres(): List<MoodAndGenres> = listOf(MoodAndGenres("Podcast genres", genreItems()))

    private fun genreItems() = AppleDirectory.Genres.map { genre ->
        MoodAndGenres.Item(title = genre.name, stripeColor = genre.color, endpoint = BrowseEndpoint(browseId = Ids.GenrePrefix + genre.id))
    }

    override suspend fun browse(browseId: String, params: String?): BrowseResult = io {
        val genre = browseId.removePrefix(Ids.GenrePrefix).toIntOrNull()?.let { id -> AppleDirectory.Genres.firstOrNull { it.id == id } }
            ?: return@io BrowseResult()
        val top = topShows(genre.id).map(::albumOf)
        BrowseResult(genre.name, if (top.isEmpty()) emptyList() else listOf(BrowseResult.Item("Top shows", top)))
    }

    // ---- shows, their publishers and their episodes ----

    override suspend fun album(browseId: String, withSongs: Boolean): AlbumPage? = io {
        val key = Ids.showKeyOf(browseId) ?: return@io null
        val feed = loadFeed(key) ?: return@io null
        val listed = listed(feed)
        AlbumPage(
            album = albumOf(feed.show, Text.yearOf(feed.episodes.firstOrNull()?.publishedMs)),
            songs = if (withSongs) listed.map { songOf(it, feed.show) } else emptyList(),
            description = feed.show.description,
        )
    }

    override suspend fun albumSongs(playlistId: String): List<SongItem> = io {
        val feed = Ids.showKeyOf(playlistId)?.let(::loadFeed) ?: return@io emptyList()
        listed(feed).map { songOf(it, feed.show) }
    }

    // the episodes a show's page lists: only so many, in the order picked in the module's settings
    private fun listed(feed: Feed): List<Episode> {
        val some = feed.episodes.take(episodeLimit)
        return if (oldestFirst) some.asReversed() else some
    }

    override suspend fun artist(browseId: String): ArtistPage? = io {
        val artistId = browseId.removePrefix(Ids.ArtistPrefix).toLongOrNull()?.takeIf { browseId.startsWith(Ids.ArtistPrefix) } ?: return@io null
        val (name, theirs) = directory.authorShows(artistId)
        theirs.forEach(::note)
        val title = name ?: theirs.firstOrNull()?.author?.takeIf { it.isNotBlank() } ?: return@io null
        ArtistPage(
            artist = ArtistItem(id = browseId, title = title, thumbnail = theirs.firstOrNull()?.image, channelId = browseId),
            sections = if (theirs.isEmpty()) emptyList() else listOf(ArtistSection("Shows", theirs.map(::albumOf))),
        )
    }

    override suspend fun channelId(browseId: String): String? = browseId.takeIf { it.startsWith(Ids.ArtistPrefix) }

    override suspend fun mediaInfo(videoId: String): MediaInfo? = io {
        val (episode, show) = find(videoId) ?: return@io null
        MediaInfo(
            videoId = videoId,
            title = episode.title,
            author = show.title,
            authorThumbnail = show.image,
            description = episode.description,
            uploadDate = Text.isoDate(episode.publishedMs),
        )
    }

    override suspend fun queue(videoIds: List<String>?, playlistId: String?): List<SongItem> = io {
        val byId = videoIds.orEmpty().mapNotNull { id -> find(id)?.let { (episode, show) -> songOf(episode, show) } }
        if (byId.isNotEmpty() || playlistId == null) byId else albumSongsOf(playlistId)
    }

    private fun albumSongsOf(playlistId: String): List<SongItem> {
        val feed = Ids.showKeyOf(playlistId)?.let(::loadFeed) ?: return emptyList()
        return listed(feed).map { songOf(it, feed.show) }
    }

    /** what plays after an episode: the ones that came out after it, in the order they came out */
    override suspend fun next(endpoint: WatchEndpoint, continuation: String?): NextResult? = io {
        if (continuation != null) return@io NextResult(endpoint = endpoint)
        val id = endpoint.videoId
        if (id == null) {
            val songs = endpoint.playlistId?.let(::albumSongsOf).orEmpty()
            return@io NextResult(items = songs, currentIndex = if (songs.isEmpty()) null else 0, endpoint = endpoint)
        }
        val (episode, show) = find(id) ?: return@io null
        val feed = runCatching { loadFeed(episode.showKey) }.getOrNull()
        val at = feed?.episodes?.indexOfFirst { it.id == id } ?: -1
        val after = if (feed != null && at > 0) feed.episodes.subList(maxOf(0, at - UpNextSize), at).asReversed() else emptyList()
        NextResult(
            title = show.title,
            items = (listOf(episode) + after).map { songOf(it, feed?.show ?: show) },
            currentIndex = 0,
            endpoint = endpoint,
        )
    }

    // ---- playing ----

    override suspend fun resolveAudioStream(
        videoId: String,
        playlistId: String?,
        quality: String,
        networkMetered: Boolean,
        preferVideo: Boolean,
        preferStudio: Boolean,
        preferMp4: Boolean,
    ): BackendAudioStream? = io {
        val (episode, show) = find(videoId) ?: return@io null
        BackendAudioStream(
            streamUrl = episode.audioUrl,
            mimeType = episode.mimeType,
            durationSec = episode.durationSec,
            // an episode's link doesn't run out the way a signed one does
            expiresInSeconds = 12 * 3600,
            clientName = "podcast",
            title = episode.title,
            author = show.title,
            thumbnailUrl = episode.image ?: show.image,
        )
    }

    /**
     * Lets an episode saved to the library keep playing while another pack is the one behind Home and Search.
     * Only ids of shows this module has opened before are looked at; every other song is passed on at once, without a request.
     */
    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult = diagnose(track, picks) {}

    override suspend fun diagnose(track: TrackQuery, picks: Map<String, String>, report: (DiagnosticStep) -> Unit): ResolveResult = io {
        val step = "Find the episode"
        val id = track.videoId?.takeIf(Ids::isEpisodeId)
        if (id == null || !isKnown(id)) {
            report(DiagnosticStep(step, false, "Not a podcast episode"))
            return@io ResolveResult.NotFound("Not a podcast episode")
        }
        report(DiagnosticStep(step, null, "Reading the show's feed…"))
        val found = try {
            find(id)
        } catch (e: IOException) {
            report(DiagnosticStep(step, false, "The show's feed didn't answer"))
            return@io ResolveResult.Unavailable("The show's feed didn't answer")
        }
        if (found == null) {
            report(DiagnosticStep(step, false, "It's no longer in the show's feed"))
            return@io ResolveResult.NotFound("That episode is no longer in its show's feed")
        }
        val (episode, show) = found
        val codec = Text.codecLabel(episode.mimeType)
        report(DiagnosticStep(step, true, "${episode.title} · ${show.title}"))
        ResolveResult.Found(
            SourceStream(
                url = episode.audioUrl,
                format = StreamFormat.Progressive,
                sourceLabel = info.name,
                qualityLabel = codec,
                matched = MatchedTrack(
                    id = episode.id,
                    title = episode.title,
                    artist = show.title,
                    album = show.title,
                    durationMs = episode.durationSec?.let { it * 1000L },
                    confidence = 1f,
                ),
                codec = codec,
            ),
        )
    }

    private fun isKnown(episodeId: String): Boolean =
        episodes.get(episodeId) != null || host?.storage?.get(ShowOfHash + Ids.showHashOf(episodeId)) != null

    // an episode and its show from the episode's id alone, which is all mochy keeps of it
    private fun find(episodeId: String): Pair<Episode, Show>? {
        if (!Ids.isEpisodeId(episodeId)) return null
        episodes.get(episodeId)?.let { return it to showFor(it.showKey) }
        val key = host?.storage?.get(ShowOfHash + Ids.showHashOf(episodeId)) ?: return null
        val feed = loadFeed(key)
        feed?.episodes?.firstOrNull { it.id == episodeId }?.let { return it to feed.show }
        // found through search and named differently in the feed itself: the directory still lists it the way search did
        val itunesId = key.itunesId() ?: return null
        val listed = directory.episodes(itunesId, 200) ?: return null
        return listed.episodes.firstOrNull { it.id == episodeId }?.let {
            episodes.put(it.id, it)
            it to (feed?.show ?: note(listed.show))
        }
    }

    private fun showFor(key: String): Show =
        shows.get(key) ?: feeds.get(key)?.show ?: subscriptions.firstOrNull { it.key == key } ?: Show(key, "Podcast")

    // ---- feeds ----

    private fun loadFeed(key: String): Feed? {
        feeds.get(key)?.let { return it }
        // two screens asking for the same show at once share one download
        return synchronized(feedLocks.computeIfAbsent(key) { Any() }) {
            feeds.get(key) ?: readFeed(key)?.also { feed ->
                feeds.put(key, feed)
                val show = note(feed.show)
                keep(show)
                fillInFollowed(show)
                feed.episodes.take(RememberedPerFeed).forEach { episodes.put(it.id, it) }
            }
        }
    }

    private fun readFeed(key: String): Feed? {
        val itunesId = key.itunesId()
        var known = shows.get(key) ?: subscriptions.firstOrNull { it.key == key }
        var feedUrl = known?.feedUrl ?: host?.storage?.get(FeedOfShow + key)
        // charts name a show without saying where its feed is, and after a restart nothing but the feed link is left
        if (itunesId != null && (feedUrl == null || known == null)) {
            directory.show(itunesId)?.let { looked ->
                known = note(looked)
                feedUrl = looked.feedUrl ?: feedUrl
            }
        }
        var feed = feedUrl?.let { url -> download(url)?.let { RssFeed.parse(it, key, url, known) } }
        if ((feed == null || feed.episodes.isEmpty()) && itunesId != null) {
            // a feed that's gone, too big or not rss at all: the directory still lists the show's newest episodes
            directory.episodes(itunesId, 200)?.let { listed ->
                feed = Feed(merge(known ?: listed.show, listed.show), listed.episodes)
            }
        }
        return feed
    }

    private fun download(url: String): ByteArray? {
        if (offline) return null
        val h = host ?: return null
        val headers = mapOf("User-Agent" to UserAgent, "Accept" to "application/rss+xml, application/xml, text/xml, */*")
        return try {
            h.http(HttpRequest(url, headers = headers)).takeIf { it.ok }?.body
        } catch (e: Exception) {
            // mochy stops reading a huge answer; the start of the feed still has the newest episodes
            h.log("feed didn't load whole (${e.message}), asking for its first part")
            runCatching {
                h.http(HttpRequest(url, headers = headers + ("Range" to "bytes=0-${MaxFeedBytes - 1}")))
                    .takeIf { it.code == 206 }?.body
            }.getOrNull()
        }
    }

    private fun getText(url: String): String? {
        if (offline) return null
        val h = host ?: return null
        return try {
            val answer = h.http(HttpRequest(url, headers = mapOf("User-Agent" to UserAgent, "Accept" to "application/json")))
            if (answer.ok) answer.text else null.also { h.log("${AppleDirectory.Host} answered ${answer.code}") }
        } catch (e: Exception) {
            h.log("${AppleDirectory.Host} didn't answer: ${e.message}")
            null
        }
    }

    // ---- what's remembered ----

    /** keeps what was just learned about a show, without losing what an earlier answer knew and this one doesn't */
    private fun note(show: Show): Show {
        val merged = shows.get(show.key)?.let { merge(show, it) } ?: show
        shows.put(show.key, merged)
        return merged
    }

    private fun merge(fresh: Show, old: Show): Show = fresh.copy(
        title = fresh.title.ifBlank { old.title },
        author = fresh.author.ifBlank { old.author },
        artistId = fresh.artistId ?: old.artistId,
        feedUrl = fresh.feedUrl ?: old.feedUrl,
        image = fresh.image ?: old.image,
        description = fresh.description ?: old.description,
        explicit = fresh.explicit || old.explicit,
        link = fresh.link ?: old.link,
    )

    /** writes down which show an episode id belongs to, the one thing that has to outlive a restart for an episode to play again */
    private fun keep(show: Show) {
        val storage = host?.storage ?: return
        val mark = show.key + "|" + show.feedUrl.orEmpty()
        if (!saved.add(mark)) return
        runCatching {
            val hashKey = ShowOfHash + Ids.showHash(show.key)
            if (storage.get(hashKey) != show.key) storage.set(hashKey, show.key)
            val url = show.feedUrl
            if (url != null && storage.get(FeedOfShow + show.key) != url) storage.set(FeedOfShow + show.key, url)
        }
    }

    // ---- catalog items ----

    private fun albumOf(show: Show): AlbumItem = albumOf(show, null)

    private fun albumOf(show: Show, year: Int?): AlbumItem = AlbumItem(
        browseId = show.albumId,
        playlistId = show.albumId,
        title = show.title,
        artists = show.author.takeIf { it.isNotBlank() }?.let { listOf(CatalogArtistRef(it, show.artistId?.let { id -> Ids.ArtistPrefix + id })) },
        year = year,
        thumbnail = show.image.orEmpty(),
        explicit = show.explicit,
        description = show.description,
        externalShareUrl = show.link ?: show.feedUrl,
    )

    // the show is the "artist" of its episodes: under a title in a list, the show's name says more than its publisher's
    private fun songOf(episode: Episode, show: Show): SongItem = SongItem(
        id = episode.id,
        title = episode.title,
        artists = listOf(CatalogArtistRef(show.title)),
        album = CatalogAlbumRef(show.title, show.albumId),
        duration = episode.durationSec,
        thumbnail = episode.image ?: show.image.orEmpty(),
        explicit = episode.explicit,
        endpoint = WatchEndpoint(videoId = episode.id),
        externalShareUrl = episode.link ?: show.link ?: episode.audioUrl,
    )

    // ---- shows you follow ----

    override val itemsLabel = "Shows you follow"
    override val itemsAbout =
        "Type a show's name to follow it, or paste its Apple Podcasts or RSS feed link. Saving a show from its own page follows it too. " +
            "New episodes of the shows here get their own row on Home. Moving from another podcast app? Export its OPML file and add that."

    override val items: List<ModuleItem>
        get() = subscriptions.map { show ->
            ModuleItem(id = show.key, name = show.title, detail = show.author.ifBlank { show.feedUrl.orEmpty() }, icon = show.image, working = null)
        }

    /** a show's link, or simply its name: the best match in the directory is the one that gets followed */
    override suspend fun addLink(link: String): ItemsAdded = io {
        val text = link.trim()
        if (text.isEmpty()) return@io ItemsAdded.Problem(ItemProblem.NotALink)
        val surelyALink = looksLikeLink(text) || "apple.com" in text
        // "feeds.example/show.xml" and a bare apple number are links too, but so might be a show called "Mr.Something" or "1984"
        val maybeALink = surelyALink || text.toLongOrNull() != null || (' ' !in text && LooksLikeHost.containsMatchIn(text))
        val linked = if (maybeALink) showAt(text) else null
        val show = linked?.getOrNull() ?: run {
            if (surelyALink) return@io ItemsAdded.Problem((linked?.exceptionOrNull() as? NoShow)?.problem ?: ItemProblem.Unreachable)
            if (offline) return@io ItemsAdded.Problem(ItemProblem.Unreachable)
            val found = searchShows(text, FullSearchShows)
            val words = text.lowercase()
            // the show called exactly that, before whatever the directory happens to rank first
            found.firstOrNull { it.title.lowercase() == words } ?: found.firstOrNull()
                ?: return@io ItemsAdded.Problem((linked?.exceptionOrNull() as? NoShow)?.problem ?: ItemProblem.NothingFound)
        }
        follow(listOf(show))
        ItemsAdded.Added(listOf(show.title))
    }

    /** the save button on a show's page: saving a show follows it, taking it out of the library unfollows it */
    override suspend fun likePlaylist(playlistId: String, like: Boolean): Boolean = io {
        if (!playlistId.startsWith(Ids.ShowPrefix)) return@io false
        val key = playlistId.removePrefix(Ids.ShowPrefix)
        if (!like) {
            removeItem(key)
            return@io true
        }
        val show = shows.get(key) ?: subscriptions.firstOrNull { it.key == key } ?: runCatching { loadFeed(key) }.getOrNull()?.show ?: return@io false
        follow(listOf(show))
        true
    }

    /** an opml export from another podcast app, as it is or inside a zip */
    override suspend fun addZip(fileName: String, bytes: ByteArray): ItemsAdded = io {
        if (bytes.size > MaxOpmlBytes) return@io ItemsAdded.Problem(ItemProblem.TooBig)
        val isZip = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        val opml = if (isZip) opmlInZip(bytes) ?: return@io ItemsAdded.Problem(ItemProblem.NothingFound) else bytes
        val outlines = Opml.parse(opml, MaxFollowed)
        if (outlines.isEmpty()) return@io ItemsAdded.Problem(if (isZip) ItemProblem.NothingFound else ItemProblem.NotAZip)
        val added = outlines.map { Show(key = Ids.feedKey(it.feedUrl), title = it.title, feedUrl = it.feedUrl) }
        follow(added)
        ItemsAdded.Added(added.map { it.title })
    }

    private fun opmlInZip(bytes: ByteArray): ByteArray? = runCatching {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            repeat(MaxZipEntries) {
                val entry = zip.nextEntry ?: return@use null
                val name = entry.name.lowercase()
                if (!entry.isDirectory && (name.endsWith(".opml") || name.endsWith(".xml"))) {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = zip.read(buffer)
                        if (read < 0) break
                        // a small zip can unpack into something enormous
                        if (out.size() + read > MaxOpmlBytes) return@use null
                        out.write(buffer, 0, read)
                    }
                    return@use out.toByteArray()
                }
            }
            null
        }
    }.getOrNull()

    override fun removeItem(id: String) {
        val left = subscriptions.filter { it.key != id }
        if (left.size != subscriptions.size) saveSubscriptions(left)
    }

    @Synchronized
    private fun follow(added: List<Show>) {
        val byKey = LinkedHashMap<String, Show>()
        subscriptions.forEach { byKey[it.key] = it }
        added.forEach { show ->
            byKey[show.key] = byKey[show.key]?.let { merge(show, it) } ?: show
            keep(show)
        }
        saveSubscriptions(byKey.values.take(MaxFollowed))
    }

    // a show that came in through an opml file is only a name and a link until its feed has been read once
    @Synchronized
    private fun fillInFollowed(show: Show) {
        val current = subscriptions
        val at = current.indexOfFirst { it.key == show.key }
        if (at < 0) return
        val old = current[at]
        if (old.image != null && old.author.isNotBlank()) return
        val filled = merge(old, show).copy(description = null)
        if (filled != old) saveSubscriptions(current.toMutableList().also { it[at] = filled })
    }

    @Synchronized
    private fun saveSubscriptions(list: List<Show>) {
        subscriptions = list
        val json = JsonArray(
            list.map { show ->
                buildJsonObject {
                    put("key", show.key)
                    put("title", show.title)
                    put("author", show.author)
                    show.artistId?.let { put("artistId", it) }
                    show.feedUrl?.let { put("feedUrl", it) }
                    show.image?.let { put("image", it) }
                    show.link?.let { put("link", it) }
                }
            },
        )
        runCatching { host?.storage?.set(FollowedKey, json.toString()) }
    }

    private fun readSubscriptions(host: ModuleHost): List<Show> = runCatching {
        val text = host.storage.get(FollowedKey) ?: return@runCatching emptyList()
        (Json.parseToJsonElement(text) as? JsonArray).asObjects().mapNotNull { o: JsonObject ->
            Show(
                key = o.text("key") ?: return@mapNotNull null,
                title = o.text("title") ?: return@mapNotNull null,
                author = o.text("author").orEmpty(),
                artistId = o.long("artistId"),
                feedUrl = o.text("feedUrl"),
                image = o.text("image"),
                link = o.text("link"),
            )
        }
    }.getOrDefault(emptyList())

    private fun String.itunesId(): Long? = if (startsWith("i")) drop(1).toLongOrNull() else null

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        /** the same id as the provider in pack/pack.json: mochy turns a community pack away when the two differ */
        const val Id = "aimdi.podcasts"
        const val Version = "1.1.1"
        const val SourceUrl = "https://github.com/aimdi/mochy_podcasts"

        private const val UserAgent = "MochyPodcasts/$Version"
        private const val Auto = "auto"
        private const val FieldCountry = "country"
        private const val FieldLimit = "episodes"
        private const val FieldOrder = "order"

        private const val HomeId = "podhome"
        private const val GenreParam = "genre:"

        // storage: which show an episode id's first five letters stand for, where a show's feed is, and the followed shows
        private const val ShowOfHash = "s."
        private const val FeedOfShow = "f."
        private const val FollowedKey = "followed"

        private const val Minute = 60_000L
        private const val Hour = 60 * Minute
        // apple's search answers about twenty questions a minute; typing gets part of that, the rest stays for real searches
        private const val SuggestionsPerMinute = 10
        private const val SuggestionSize = 8
        private const val SuggestionsAtHand = 4
        private const val SuggestionQueries = 5
        private const val FullSearchShows = 20
        private const val ExactMatches = 3
        private const val SectionShows = "Podcasts"
        private const val SectionEpisodes = "Episodes"
        private val LooksLikeHost = Regex("^[^/\\s]+\\.[A-Za-z]{2,}(/|$)")
        private const val ChartSize = 50
        private const val ShelfSize = 20
        private const val UpNextSize = 25
        private const val RememberedPerFeed = 60
        private const val MaxFollowed = 300
        private const val MaxFollowedOnHome = 10
        private const val MaxFeedBytes = 8 * 1024 * 1024
        private const val MaxOpmlBytes = 5 * 1024 * 1024
        private const val MaxZipEntries = 50

        private val CountryCode = Regex("[a-z]{2}")
        private val HomeGenres = listOf(1489, 1303, 1488, 1318, 1324).mapNotNull { id -> AppleDirectory.Genres.firstOrNull { it.id == id } }
    }
}

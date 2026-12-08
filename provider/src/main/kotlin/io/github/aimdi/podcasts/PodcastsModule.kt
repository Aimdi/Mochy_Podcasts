// Mochy Podcasts: podcasts for Mochy Music (github.com/realidkroo/mochy-music). Next to the music catalog it's a "service":
// its own search source and shelves under Home, with episodes played straight from each show's rss feed. It can also be
// the whole catalog instead, where shows are albums and episodes are songs.
// Search and charts come from Apple's public podcast directory, episodes from each show's own rss feed.
package io.github.aimdi.podcasts

import com.mochyy.mochymusic.module.CatalogModule
import com.mochyy.mochymusic.module.CatalogSessionConfig
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.FieldKind
import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.IntegrationCategory
import com.mochyy.mochymusic.module.IntegrationHistoryEntry
import com.mochyy.mochymusic.module.IntegrationArtist
import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.IntegrationPlaylist
import com.mochyy.mochymusic.module.IntegrationProfile
import com.mochyy.mochymusic.module.IntegrationSearchResult
import com.mochyy.mochymusic.module.IntegrationShelf
import com.mochyy.mochymusic.module.IntegrationTrack
import com.mochyy.mochymusic.module.ItemListModule
import com.mochyy.mochymusic.module.ItemProblem
import com.mochyy.mochymusic.module.ItemsAdded
import com.mochyy.mochymusic.module.MODULE_API_VERSION
import com.mochyy.mochymusic.module.MatchedTrack
import com.mochyy.mochymusic.module.MetadataModule
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ModuleField
import com.mochyy.mochymusic.module.ModuleFields
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleInfo
import com.mochyy.mochymusic.module.ModuleItem
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.ServiceIntegrationModule
import com.mochyy.mochymusic.module.SourceModule
import com.mochyy.mochymusic.module.SourceStream
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.StreamOption
import com.mochyy.mochymusic.module.TrackMetadata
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
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.PlaylistPage
import com.mochyy.mochymusic.module.catalog.RelatedPage
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SearchResult
import com.mochyy.mochymusic.module.catalog.SearchSuggestions
import com.mochyy.mochymusic.module.catalog.SearchSummary
import com.mochyy.mochymusic.module.catalog.SearchSummaryPage
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

class PodcastsModule : CatalogModule, ServiceIntegrationModule, SourceModule, MetadataModule, ModuleFields, ItemListModule {

    override val info = ModuleInfo(
        id = Id,
        name = "Podcasts",
        version = Version,
        description = "Search, follow and play podcasts, next to your music.",
        apiVersion = MODULE_API_VERSION,
        sourceUrl = SourceUrl,
        author = "aimdi",
    )

    override val adds: Set<ModuleFeature> =
        setOf(ModuleFeature.Catalog, ModuleFeature.AudioSource, ModuleFeature.Integration, ModuleFeature.Metadata)

    /**
     * What makes Podcasts usable next to YouTube Music: Mochy only ever uses one catalog, but every service with
     * Search becomes a chip in search, and every one with MadeForYou adds its shelves under Home. LinkCopy lets
     * sharing an episode give the episode's own link instead of a YouTube one, once Podcasts is above the catalog under Share.
     * Recommendations puts it in the queue's list after the catalog: when an episode ends, YouTube has no radio for it,
     * and Mochy asks Podcasts what comes next instead.
     */
    override val integrationCapabilities: Set<IntegrationCapability> =
        setOf(IntegrationCapability.Search, IntegrationCapability.MadeForYou, IntegrationCapability.LinkCopy, IntegrationCapability.Recommendations)

    /** the clock, so a test can make an hour pass */
    internal var now: () -> Long = System::currentTimeMillis

    private var host: ModuleHost? = null
    private val directory = AppleDirectory(::getText)
    private val openDirectories = OpenDirectories(::getText)

    // the last time a directory didn't answer, and what it said: shown in place of a bare "no results"
    @Volatile private var troubleAt = 0L
    @Volatile private var trouble = ""
    @Volatile private var appleRestsUntil = 0L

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
    // only the catalog in use hears mochy's language and region; next to another catalog the phone's own are used
    @Volatile private var region = Locale.getDefault().country.lowercase().takeIf { CountryCode.matches(it) } ?: "us"
    @Volatile private var offline = false
    @Volatile private var countryPick = Auto
    @Volatile private var episodeLimit = 100
    @Volatile private var oldestFirst = false
    @Volatile private var showDays = true
    @Volatile private var words = Words.of(Locale.getDefault().toLanguageTag())

    // ---- the module itself ----

    override fun attach(host: ModuleHost) {
        this.host = host
        subscriptions = readSubscriptions(host)
        readNames(host)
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
                StreamOption("50", "50", "Opens fastest"),
                StreamOption("100", "100", ""),
                StreamOption("300", "300", "Mochy takes a moment to open a show this long"),
                StreamOption("1000", "1000", ""),
                StreamOption("all", "All of them", "Shows with thousands of episodes take a moment to open"),
            ),
            default = "100",
            description = "How many episodes a show's page lists. Mochy rewrites the whole list each time a show is opened, so shorter is quicker",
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
        ModuleField(
            id = FieldDays,
            label = "Show each episode's date",
            kind = FieldKind.Toggle,
            default = "true",
            description = "Mochy has no line for a date, so it goes where a song's artist is shown. Turn this off if you scrobble what you play",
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
            else -> pick?.toIntOrNull()?.coerceIn(10, 5000) ?: 100
        }
        oldestFirst = values[FieldOrder]?.trim()?.lowercase() == "oldest"
        showDays = values[FieldDays]?.trim()?.lowercase() != "false"
    }

    override fun configureSession(config: CatalogSessionConfig) {
        offline = config.offline
        words = Words.of(config.locale.hl)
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
                    SearchSummary(words.podcasts, listOf(albumOf(show))),
                    latest.takeIf { it.isNotEmpty() }?.let { SearchSummary(words.episodes, it.map { episode -> songOf(episode, show) }) },
                ),
            )
        }
        val began = now()
        val (foundShows, foundEpisodes) = coroutineScope {
            val a = async(Dispatchers.IO) { searchShows(text, FullSearchShows) }
            val b = async(Dispatchers.IO) { searchEpisodes(text, 25) }
            a.await() to b.await()
        }
        // mochy always heads the first section "Exact matches", whatever it's called here. so the shows named like what
        // was typed go there, and every other show sits under a heading of its own that does say Podcasts
        if (foundShows.isEmpty() && foundEpisodes.isEmpty()) {
            return@io SearchSummaryPage(listOfNotNull(whyNothing(began)?.let { SearchSummary(words.podcasts, listOf(it)) }))
        }
        val typed = text.lowercase()
        val exact = foundShows.filter { it.title.lowercase().startsWith(typed) }.take(ExactMatches).ifEmpty { foundShows.take(1) }
        val others = foundShows - exact.toSet()
        SearchSummaryPage(
            listOfNotNull(
                exact.takeIf { it.isNotEmpty() }?.let { SearchSummary(words.podcasts, it.map(::albumOf)) },
                others.takeIf { it.isNotEmpty() }?.let { SearchSummary(words.podcasts, it.map(::albumOf)) },
                foundEpisodes.takeIf { it.isNotEmpty() }?.let { SearchSummary(words.episodes, it.map { (show, episode) -> songOf(episode, show) }) },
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
        val began = now()
        val items: List<CatalogItem> = when (filter.value) {
            SearchFilter.FILTER_ALBUM.value -> searchShows(text, 50).map(::albumOf)
            SearchFilter.FILTER_ARTIST.value -> searchAuthors(text).map { ArtistItem(id = Ids.ArtistPrefix + it.id, title = it.name, channelId = Ids.ArtistPrefix + it.id) }
            // mochy's chips are made for music and a pack can't rename them. a podcast has no playlists, so rather than
            // an empty page those two chips list the shows as well
            SearchFilter.FILTER_FEATURED_PLAYLIST.value, SearchFilter.FILTER_COMMUNITY_PLAYLIST.value ->
                (if (subscriptions.isEmpty()) emptyList() else listOf(newEpisodesPlaylist(null))) + searchShows(text, 50).map(::albumOf)
            else -> searchEpisodes(text, 50).map { (show, episode) -> songOf(episode, show) }
        }
        SearchResult(items.ifEmpty { listOfNotNull(whyNothing(began)) })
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
        val all = showsWhileTyping(text)
        SearchSuggestions(queries = all.map { it.title }.distinct().take(SuggestionQueries), recommendedItems = all.map(::albumOf))
    }

    /** shows for a few letters: the ones at hand cost nothing, the directory is asked from the third letter, a few times a minute */
    private fun showsWhileTyping(text: String): List<Show> {
        val words = text.lowercase()
        val followed = subscriptions.map { shows.get(it.key) ?: it }
        val atHand = (followed + shows.values()).distinctBy { it.key }
            .filter { words in it.title.lowercase() }
            .sortedBy { if (it.title.lowercase().startsWith(words)) 0 else 1 }
        val found = if (text.length >= 3) runCatching { suggestedShows(text) }.getOrDefault(emptyList()) else emptyList()
        return (atHand.take(SuggestionsAtHand) + found).distinctBy { it.key }.take(SuggestionSize)
    }

    // the same question the full search asks, so pressing enter after the suggestions costs no second request
    @Suppress("UNCHECKED_CAST")
    private fun suggestedShows(text: String): List<Show> {
        (searches.get("$country|shows|$FullSearchShows|${text.lowercase()}") as? List<Show>)?.let { return it }
        if (appleResting() || !mayAskForSuggestions()) return emptyList()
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

    /**
     * Apple's directory first, in the listener's country. If it says no to the country it's asked again without one,
     * and if it has nothing or isn't answering at all, two open directories are asked instead.
     */
    private fun searchShows(query: String, limit: Int): List<Show> = searched("shows|$limit|$query") {
        val began = now()
        var found = directory.searchShows(query, country, limit)
        if (found.isEmpty() && failedSince(began) && !appleResting()) found = directory.searchShows(query, null, limit)
        if (found.isEmpty()) found = openDirectories.searchShows(query, limit)
        found.map(::note)
    }

    private fun searchEpisodes(query: String, limit: Int): List<Pair<Show, Episode>> = searched("episodes|$limit|$query") {
        val began = now()
        var found = directory.searchEpisodes(query, country, limit)
        if (found.isEmpty() && failedSince(began) && !appleResting()) found = directory.searchEpisodes(query, null, limit)
        found.map { (listed, episode) ->
            // an episode in the results can be played straight away, so its show has to be findable again after a restart
            val show = note(listed)
            keep(show)
            episodes.put(episode.id, episode)
            show to episode
        }
    }

    private fun searchAuthors(query: String): List<Author> = searched("authors|$query") { directory.searchAuthors(query, country, 20) }

    private fun failedSince(time: Long) = troubleAt >= time

    private fun appleResting() = now() < appleRestsUntil

    /**
     * What a search that found nothing shows when the reason is a directory that didn't answer: one row that says so.
     * "No results" alone can't be told apart from a show that doesn't exist.
     */
    private fun whyNothing(began: Long): AlbumItem? {
        if (!failedSince(began) && !offline) return null
        return AlbumItem(
            browseId = Ids.ShowPrefix + "help",
            playlistId = Ids.ShowPrefix + "help",
            title = if (offline) words.offline else words.noAnswer,
            artists = listOf(CatalogArtistRef(if (offline) words.podcast else trouble.ifBlank { words.podcast })),
            thumbnail = "",
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> searched(key: String, load: () -> List<T>): List<T> {
        val full = "$country|${key.lowercase()}"
        (searches.get(full) as? List<T>)?.let { return it }
        // an empty answer is as likely a hiccup as a real nothing, so it isn't kept
        return load().also { if (it.isNotEmpty()) searches.put(full, it) }
    }

    // ---- home, charts and genres ----

    /**
     * Mochy puts rows of its own first, then the first row from here, then the rest. So the first one is the one that
     * matters most: what's new in the shows you follow, or the chart for someone who follows nothing yet.
     */
    override suspend fun home(continuation: String?, params: String?): HomePage = io {
        if (continuation != null) return@io HomePage()
        val followed = subscriptions
        val listenedTo = homeShows()
        coroutineScope {
            val latest = async(Dispatchers.IO) { latestFromFollowed(listenedTo) }
            val overall = async(Dispatchers.IO) { topShows(null) }
            val byGenre = homeGenres(listenedTo).map { genre -> async(Dispatchers.IO) { genre to topShows(genre.id) } }
            val sections = ArrayList<HomePage.Section>()
            latest.await().takeIf { it.isNotEmpty() }?.let { songs ->
                sections += HomePage.Section(title = words.newEpisodes, label = words.fromShows(followed.isNotEmpty()), thumbnail = songs.first().thumbnail, items = songs)
            }
            if (followed.isNotEmpty()) {
                // mochy's own look keeps this one behind the big card at the top of home, its other looks show it as a row
                val yours: List<CatalogItem> = listOf(newEpisodesPlaylist(latest.await().firstOrNull()?.thumbnail)) + followed.map { albumOf(shows.get(it.key) ?: it) }
                sections += HomePage.Section(title = words.yourShows, items = yours, isSpeedDial = true)
            }
            shelf(words.topShows, overall.await(), null)?.let { sections += it }
            byGenre.awaitAll().forEach { (genre, top) -> shelf(words.genre(genre), top, genre)?.let { sections += it } }
            HomePage(sections = sections)
        }
    }

    // the genres of the shows you follow come first, then the ones most people listen to
    private fun homeGenres(followed: List<Show>): List<Genre> {
        val yours = followed.mapNotNull { (shows.get(it.key) ?: it).genreId }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.mapNotNull { (id, _) -> AppleDirectory.Genres.firstOrNull { it.id == id } }
        return (yours + HomeGenres).distinct().take(HomeGenreShelves)
    }

    // ---- a playlist that is always what's new ----

    /**
     * Mochy's Library has no place for podcasts and a pack can't add one. What it does keep is saved playlists, and it
     * reads a saved playlist again from the catalog each time it's opened. So "new episodes of the shows you follow" is
     * offered as a playlist: saved once, it sits under Library > Playlists and is never out of date.
     */
    override suspend fun playlist(playlistId: String): PlaylistPage? = io {
        if (playlistId != NewEpisodesPlaylist) return@io null
        val songs = latestFromFollowed(homeShows(), perShow = PerShowInPlaylist, days = PlaylistDays, limit = PlaylistSize)
        PlaylistPage(playlist = newEpisodesPlaylist(songs.firstOrNull()?.thumbnail, songs.size), songs = songs)
    }

    private fun newEpisodesPlaylist(thumbnail: String?, count: Int? = null) = PlaylistItem(
        id = NewEpisodesPlaylist,
        title = words.newEpisodesPlaylist,
        author = CatalogArtistRef(info.name),
        songCountText = count?.let { "$it ${words.episodes}" },
        thumbnail = thumbnail,
        playEndpoint = WatchEndpoint(playlistId = NewEpisodesPlaylist),
    )

    private fun shelf(title: String, top: List<Show>, genre: Genre?): HomePage.Section? {
        if (top.isEmpty()) return null
        return HomePage.Section(
            title = title,
            label = if (genre == null) words.podcasts else words.topShows,
            endpoint = genre?.let { BrowseEndpoint(browseId = Ids.GenrePrefix + it.id) },
            items = top.take(ShelfSize).map(::albumOf),
        )
    }

    private suspend fun latestFromFollowed(
        followed: List<Show>,
        perShow: Int = PerShowOnHome,
        days: Long = NewEpisodeDays,
        limit: Int = NewEpisodesOnHome,
    ): List<SongItem> = latest(followed, perShow, days, limit).map { (show, episode) -> songOf(episode, show) }

    // what came out lately in the shows you follow, newest first, and never one show filling the whole row
    private suspend fun latest(
        followed: List<Show>,
        perShow: Int,
        days: Long,
        limit: Int,
    ): List<Pair<Show, Episode>> = coroutineScope {
        val loaded = followed.take(MaxFollowedOnHome).map { show ->
            async(Dispatchers.IO) { runCatching { loadFeed(show.key) }.getOrNull() }
        }.awaitAll().filterNotNull()
        val since = now() - days * 24 * Hour
        val recent = loaded.flatMap { feed ->
            feed.episodes.take(perShow).filter { (it.publishedMs ?: 0L) >= since }.map { feed.show to it }
        }
        // a quiet month still shows where each show stands: mochy hides a row of fewer than four, so older ones fill it up
        val picked = if (recent.size >= FullRow) recent else (recent + loaded.flatMap { feed -> feed.episodes.take(perShow).map { feed.show to it } }).distinctBy { it.second.id }
        picked.sortedByDescending { (_, episode) -> episode.publishedMs ?: 0L }.take(limit)
    }

    private fun topShows(genreId: Int?): List<Show> {
        val key = "$country|${genreId ?: 0}"
        charts.get(key)?.let { return it }
        return directory.topShows(country, genreId, ChartSize).onEach(::note).also { if (it.isNotEmpty()) charts.put(key, it) }
    }

    // shows a listener of this one might like: the chart of its genre, or the overall one when its genre isn't known
    private fun similarTo(show: Show): List<Show> =
        runCatching { topShows(show.genreId) }.getOrDefault(emptyList()).filter { it.key != show.key }.take(SimilarShows)

    override suspend fun explore(): ExplorePage = io {
        ExplorePage(newReleaseAlbums = topShows(null).take(ShelfSize).map(::albumOf), moodAndGenres = genreItems())
    }

    override suspend fun newReleaseAlbums(): List<AlbumItem> = io { topShows(null).map(::albumOf) }

    // mochy turns the chart into a row called "All-time hits" that shows each card's artist instead of its title.
    // for shows that is a row of publishers' names under the wrong heading, and Home lists the top shows anyway
    override suspend fun charts(continuation: String?): ChartsPage = ChartsPage()

    override suspend fun moodAndGenres(): List<MoodAndGenres> = listOf(MoodAndGenres(words.genres, genreItems()))

    private fun genreItems() = AppleDirectory.Genres.map { genre ->
        MoodAndGenres.Item(title = words.genre(genre), stripeColor = genre.color, endpoint = BrowseEndpoint(browseId = Ids.GenrePrefix + genre.id))
    }

    override suspend fun browse(browseId: String, params: String?): BrowseResult = io {
        val genre = browseId.removePrefix(Ids.GenrePrefix).toIntOrNull()?.let { id -> AppleDirectory.Genres.firstOrNull { it.id == id } }
            ?: return@io BrowseResult()
        val top = topShows(genre.id).map(::albumOf)
        BrowseResult(words.genre(genre), if (top.isEmpty()) emptyList() else listOf(BrowseResult.Item(words.topShows, top)))
    }

    // ---- shows, their publishers and their episodes ----

    override suspend fun album(browseId: String, withSongs: Boolean): AlbumPage? = io {
        val key = Ids.showKeyOf(browseId) ?: return@io null
        val feed = loadFeed(key) ?: return@io null
        val show = feed.show
        AlbumPage(
            album = albumOf(show, Text.yearOf(feed.episodes.firstOrNull()?.publishedMs)),
            songs = if (withSongs) listed(feed).map { songOf(it, show, inShow = true) } else emptyList(),
            releasesForYou = if (withSongs) similarTo(show).map(::albumOf) else emptyList(),
            // never empty: without a description mochy asks its music sources for one by name and keeps whatever comes back
            description = about(show),
        )
    }

    private fun about(show: Show): String =
        show.description?.takeIf { it.isNotBlank() } ?: show.author.takeIf { it.isNotBlank() }?.let(words::by) ?: words.podcast

    override suspend fun albumSongs(playlistId: String): List<SongItem> = io { albumSongsOf(playlistId) }

    // the episodes a show's page lists: only so many, in the order picked in the module's settings
    private fun listed(feed: Feed): List<Episode> {
        val some = feed.episodes.take(episodeLimit)
        return if (oldestFirst) some.asReversed() else some
    }

    /**
     * Two kinds of "artist". A publisher, whose page lists their shows. And a show itself, which is what stands in the
     * artist's place under each episode: tapping it there opens the show's newest episodes.
     */
    override suspend fun artist(browseId: String): ArtistPage? = io {
        Ids.showKeyOfArtist(browseId)?.let { key -> return@io showAsArtist(browseId, key) }
        val artistId = browseId.removePrefix(Ids.ArtistPrefix).toLongOrNull()?.takeIf { browseId.startsWith(Ids.ArtistPrefix) } ?: return@io null
        val (name, theirs) = directory.authorShows(artistId)
        val noted = theirs.map(::note)
        val title = name ?: noted.firstOrNull()?.author?.takeIf { it.isNotBlank() } ?: return@io null
        ArtistPage(
            artist = ArtistItem(id = browseId, title = title, thumbnail = noted.firstOrNull()?.image, channelId = browseId, externalShareUrl = noted.firstOrNull()?.link),
            sections = if (noted.isEmpty()) emptyList() else listOf(ArtistSection(words.podcasts, noted.map(::albumOf))),
            description = if (noted.isEmpty()) null else noted.joinToString(" · ") { it.title },
        )
    }

    private fun showAsArtist(browseId: String, key: String): ArtistPage? {
        val feed = loadFeed(key) ?: return null
        val show = feed.show
        val others = similarTo(show)
        return ArtistPage(
            artist = ArtistItem(
                id = browseId,
                title = show.title,
                thumbnail = show.image,
                channelId = Ids.showArtist(key),
                externalShareUrl = show.link ?: show.feedUrl,
            ),
            sections = listOfNotNull(
                ArtistSection(words.latestEpisodes, feed.episodes.take(ShowArtistEpisodes).map { songOf(it, show, inShow = true) }),
                ArtistSection(words.podcasts, (listOf(show) + others).map(::albumOf)),
            ),
            description = about(show),
            subscribed = subscriptions.any { it.key == key },
        )
    }

    override suspend fun channelId(browseId: String): String? = when {
        browseId.startsWith(Ids.ArtistPrefix) -> browseId
        else -> Ids.showKeyOfArtist(browseId)?.let(Ids::showArtist)
    }

    /** following the show from the page that stands in for its artist */
    override suspend fun subscribeChannel(channelId: String, subscribe: Boolean): Boolean {
        val key = Ids.showKeyOfArtist(channelId) ?: return false
        return likePlaylist(Ids.ShowPrefix + key, subscribe)
    }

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
        return listed(feed).map { songOf(it, feed.show, inShow = true) }
    }

    /**
     * What plays after an episode: the ones that came out after it, in the order they came out. After a show's newest
     * episode it's the newest of the other shows you follow, and only then older episodes of the same show.
     * Mochy asks this for every single episode it plays, so nothing here goes to the network except the show's own feed.
     */
    override suspend fun next(endpoint: WatchEndpoint, continuation: String?): NextResult? = io {
        if (continuation != null) return@io NextResult(endpoint = endpoint)
        val id = endpoint.videoId
        if (id == null) {
            val songs = if (endpoint.playlistId == NewEpisodesPlaylist) playlist(NewEpisodesPlaylist)?.songs.orEmpty() else endpoint.playlistId?.let(::albumSongsOf).orEmpty()
            return@io NextResult(items = songs, currentIndex = if (songs.isEmpty()) null else 0, endpoint = endpoint)
        }
        val (episode, itsShow, after) = upNext(id) ?: return@io null
        NextResult(
            title = itsShow.title,
            items = (listOf(itsShow to episode) + after).distinctBy { it.second.id }.map { (from, it) -> songOf(it, from, inShow = true) },
            currentIndex = 0,
            relatedEndpoint = BrowseEndpoint(browseId = Ids.RelatedPrefix + id),
            endpoint = endpoint,
        )
    }

    private data class UpNext(val episode: Episode, val show: Show, val after: List<Pair<Show, Episode>>)

    private fun upNext(id: String): UpNext? {
        val (episode, show) = find(id) ?: return null
        val feed = runCatching { loadFeed(episode.showKey) }.getOrNull()
        val itsShow = feed?.show ?: show
        val at = feed?.episodes?.indexOfFirst { it.id == id } ?: -1
        val newer = if (feed != null && at > 0) feed.episodes.subList(maxOf(0, at - UpNextSize), at).asReversed() else emptyList()
        val after = newer.map { itsShow to it }.ifEmpty {
            val elsewhere = newestElsewhere(itsShow.key)
            val older = if (feed != null && at >= 0) feed.episodes.drop(at + 1).take(OlderUpNext) else emptyList()
            elsewhere + older.map { itsShow to it }
        }
        return UpNext(episode, itsShow, after)
    }

    // the newest episode of each other followed show whose feed is already at hand, newest first
    private fun newestElsewhere(exceptShow: String): List<Pair<Show, Episode>> =
        subscriptions.asSequence().filter { it.key != exceptShow }
            .mapNotNull { feeds.get(it.key) }
            .mapNotNull { feed -> feed.episodes.firstOrNull()?.let { feed.show to it } }
            .sortedByDescending { (_, episode) -> episode.publishedMs ?: 0L }
            .take(UpNextSize).toList()

    /**
     * Mochy builds several of Home's rows ("because you listened to", its daily picks) and fills an endless queue from
     * what's related to the episodes you played: more of that show, and the shows people who like it listen to too.
     */
    override suspend fun related(endpoint: BrowseEndpoint): RelatedPage? = io {
        val id = endpoint.browseId.removePrefix(Ids.RelatedPrefix).takeIf { endpoint.browseId.startsWith(Ids.RelatedPrefix) } ?: return@io null
        val (episode, show) = find(id) ?: return@io null
        val feed = runCatching { loadFeed(episode.showKey) }.getOrNull()
        val itsShow = feed?.show ?: show
        val more = feed?.episodes.orEmpty().filter { it.id != id }.take(RelatedEpisodes).map { itsShow to it }
        val elsewhere = newestElsewhere(itsShow.key).take(RelatedEpisodes)
        RelatedPage(
            songs = (more + elsewhere).map { (from, it) -> songOf(it, from) },
            albums = similarTo(itsShow).map(::albumOf),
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
        played.played(episode, show)
        BackendAudioStream(
            streamUrl = playable(episode.audioUrl, forDownloadToo = true),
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
     * Plays an episode wherever it was found. Next to the music catalog Mochy plays a service's episode by asking each
     * source in turn with only its title, show and length; as the catalog it hands over the episode's own id.
     * Only shows this module has handed out before are looked at: every other song is passed on at once, without a request.
     */
    override suspend fun resolve(track: TrackQuery, picks: Map<String, String>): ResolveResult = diagnose(track, picks) {}

    override suspend fun diagnose(track: TrackQuery, picks: Map<String, String>, report: (DiagnosticStep) -> Unit): ResolveResult = io {
        val step = "Find the episode"
        val id = track.videoId?.takeIf(Ids::isEpisodeId)?.takeIf(::isKnown)
        val showKey = if (id == null) showNamedIn(track) else null
        if (id == null && showKey == null) {
            report(DiagnosticStep(step, false, "Not a podcast episode"))
            return@io ResolveResult.NotFound("Not a podcast episode")
        }
        report(DiagnosticStep(step, null, "Reading the show's feed…"))
        val found = try {
            if (id != null) find(id) else findByTitle(showKey!!, track)
        } catch (e: IOException) {
            report(DiagnosticStep(step, false, "The show's feed didn't answer"))
            return@io ResolveResult.Unavailable("The show's feed didn't answer")
        }
        if (found == null) {
            report(DiagnosticStep(step, false, "It's no longer in the show's feed"))
            return@io ResolveResult.NotFound("That episode is no longer in its show's feed")
        }
        val (episode, show) = found
        played.played(episode, show)
        val codec = Text.codecLabel(episode.mimeType)
        report(DiagnosticStep(step, true, "${episode.title} · ${show.title}"))
        ResolveResult.Found(
            SourceStream(
                url = playable(episode.audioUrl, forDownloadToo = false),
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

    /**
     * What the player's "about" sheet says of an episode: its show notes and what the show is, the day it came out,
     * the show's topic, the show (as the album) and its publisher (as the label). Mochy asks this of every song whose
     * about sheet is opened; a song that isn't an episode handed out here gets no answer, without a request.
     */
    override suspend fun metadata(track: TrackQuery): TrackMetadata? = io {
        val id = track.videoId?.takeIf(Ids::isEpisodeId)?.takeIf(::isKnown)
        val showKey = if (id == null) showNamedIn(track) ?: return@io null else null
        val (episode, show) = runCatching { if (id != null) find(id) else findByTitle(showKey!!, track) }.getOrNull() ?: return@io null
        // an episode written down before a restart has no notes with it: they're in the feed
        val feed = if (episode.description == null || show.description == null) runCatching { loadFeed(show.key) }.getOrNull() else null
        val notes = episode.description ?: feed?.episodes?.firstOrNull { it.id == episode.id }?.description
        val about = (show.description ?: feed?.show?.description)?.let { "${show.title}: $it" }
        val genreId = show.genreId ?: shows.get(show.key)?.genreId ?: feed?.show?.genreId
        TrackMetadata(
            album = show.title,
            releaseDate = Text.isoDate(episode.publishedMs),
            genres = listOfNotNull(AppleDirectory.Genres.firstOrNull { it.id == genreId }?.let(words::genre), words.podcast),
            label = show.author.ifBlank { feed?.show?.author.orEmpty() }.ifBlank { null },
            about = listOfNotNull(notes, about).distinct().joinToString("\n\n").take(AboutChars).ifBlank { null },
        )
    }

    /**
     * An episode's link the way mochy's player can open it. Mochy refuses plain http, and nearly every podcast host
     * answers https as well. And when saving a song for offline mochy adds "&range=…" to the link, which only gives a
     * working link if there's a "?" in it already.
     */
    private fun playable(url: String, forDownloadToo: Boolean): String {
        val secure = Text.secureAudio(url)
        return if (forDownloadToo && '?' !in secure && '#' !in secure) "$secure?from=mochy" else secure
    }

    // the show a song's album (or artist) names, when that's a show whose episodes were handed out here
    private fun showNamedIn(track: TrackQuery): String? =
        (listOfNotNull(track.album) + track.artists + track.artists.joinToString(" "))
            .flatMap { listOf(it, it.substringBeforeLast(DaySeparator)) }
            .firstNotNullOfOrNull { names[Text.nameKey(it)] }

    // the episode with this title in the show's feed; of two with one title the one as long as the song, else the newest
    private fun findByTitle(showKey: String, track: TrackQuery): Pair<Episode, Show>? {
        // an episode handed out before plays from what was written down then, unless its show's feed is at hand anyway
        if (feeds.get(showKey) == null) {
            memo.find(showKey, track.title, track.durationMs?.div(1000))?.let { kept ->
                episodes.put(kept.episode.id, kept.episode)
                return kept.episode to (shows.get(showKey) ?: Show(showKey, kept.showTitle))
            }
        }
        val feed = loadFeed(showKey) ?: return null
        val title = Text.nameKey(track.title)
        val same = feed.episodes.filter { Text.nameKey(it.title) == title }
        val seconds = track.durationMs?.div(1000)
        val episode = same.firstOrNull { e -> seconds != null && e.durationSec?.let { kotlin.math.abs(it - seconds) <= 3 } == true }
            ?: same.firstOrNull()
            ?: return null
        episodes.put(episode.id, episode)
        return episode to feed.show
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
        shows.get(key) ?: feeds.get(key)?.show ?: subscriptions.firstOrNull { it.key == key } ?: Show(key, Unnamed)

    /**
     * The shows Home's new episodes come from: the ones you follow, or, until you follow any, the ones you've been
     * listening to. So Home has your shows on it without a trip to the settings first.
     */
    private fun homeShows(): List<Show> = subscriptions.ifEmpty {
        played.recent(MaxPlayedLooked).distinctBy { it.showKey }.take(ListenedOnHome).map(::showOfPlay)
    }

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

    // mochy doesn't open plain http links at all, so a feed listed with one is asked for over https first
    private fun download(url: String): ByteArray? {
        val secure = Text.https(url)
        return downloadFrom(secure) ?: if (secure != url) downloadFrom(url) else null
    }

    private fun downloadFrom(url: String): ByteArray? {
        if (offline) return null
        val h = host ?: return null
        val headers = mapOf("User-Agent" to UserAgent, "Accept" to "application/rss+xml, application/xml, text/xml, */*")
        // a feed known to be over mochy's limit is asked for its first part straight away, rather than 10 MB in vain first
        if (url in bigFeeds()) firstPart(h, url, headers)?.let { return it }
        return try {
            h.http(HttpRequest(url, headers = headers)).takeIf { it.ok }?.body
        } catch (e: Exception) {
            // mochy stops reading an answer over 10 MB ("response too big"); the start of the feed still has the newest
            // episodes. any other trouble (a timeout, a server that's down) isn't made to wait twice
            if (e.message?.contains("too big", ignoreCase = true) != true) {
                h.log("feed didn't load: ${e.message}")
                return null
            }
            h.log("feed is over 10 MB, asking for its first part")
            firstPart(h, url, headers)?.also { part -> if (part.size >= MaxFeedBytes) noteBigFeed(url) }
        }
    }

    private fun firstPart(h: ModuleHost, url: String, headers: Map<String, String>): ByteArray? = runCatching {
        h.http(HttpRequest(url, headers = headers + ("Range" to "bytes=0-${MaxFeedBytes - 1}"))).takeIf { it.code == 206 }?.body
    }.getOrNull()

    @Volatile private var bigFeedList: List<String>? = null

    private fun bigFeeds(): List<String> =
        bigFeedList ?: host?.storage?.get(BigFeedsKey).orEmpty().lines().filter { it.isNotBlank() }.also { bigFeedList = it }

    @Synchronized
    private fun noteBigFeed(url: String) {
        val list = (bigFeeds() - url + url).takeLast(MaxBigFeeds)
        bigFeedList = list
        host?.storage?.set(BigFeedsKey, list.joinToString("\n"))
    }

    private fun getText(url: String): String? {
        if (offline) return null
        val h = host ?: return null
        val site = url.substringAfter("://").substringBefore('/')
        val apple = site == AppleDirectory.Host
        // apple answers about twenty questions a minute and then refuses for a while: asking on only makes that longer
        if (apple && appleResting()) return null.also { noteTrouble("$site: ${words.tooManyQuestions}") }
        return try {
            val answer = h.http(HttpRequest(url, headers = mapOf("User-Agent" to UserAgent, "Accept" to "application/json")))
            if (answer.ok) {
                answer.text
            } else {
                if (apple && (answer.code == 403 || answer.code == 429)) appleRestsUntil = now() + AppleRest
                noteTrouble("$site: HTTP ${answer.code}")
                null
            }
        } catch (e: Exception) {
            noteTrouble("$site: ${e.message ?: e.javaClass.simpleName}")
            null
        }
    }

    private fun noteTrouble(what: String) {
        trouble = what.take(120)
        troubleAt = now()
        host?.log(what)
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
        genreId = fresh.genreId ?: old.genreId,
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

    /**
     * The line under an episode's title is all mochy shows of it. In a show's own list that line is the day the episode
     * came out; everywhere else, where episodes of many shows sit together, it's the show's name and then the day.
     */
    private fun songOf(episode: Episode, show: Show, inShow: Boolean = false): SongItem {
        rememberName(show)
        val showRef = CatalogArtistRef(show.title, Ids.showArtist(show.key))
        val day = episode.publishedMs?.takeIf { showDays }?.let { ms ->
            CatalogArtistRef(Days.label(ms, words.locale, now()), Ids.dayArtist(show.key, Days.stamp(ms)))
        }
        return SongItem(
            id = episode.id,
            title = episode.title,
            artists = when {
                day == null -> listOf(showRef)
                inShow -> listOf(day)
                else -> listOf(showRef, day)
            },
            album = CatalogAlbumRef(show.title, show.albumId),
            duration = episode.durationSec,
            thumbnail = episode.image ?: show.image.orEmpty(),
            explicit = episode.explicit,
            endpoint = WatchEndpoint(videoId = episode.id),
            externalShareUrl = episode.link ?: show.link ?: episode.audioUrl,
        )
    }

    // ---- next to the music catalog: a service with its own search and shelves ----

    override fun profile(): IntegrationProfile =
        IntegrationProfile(displayName = info.name, planLabel = words.noAccount, profileUrl = SourceUrl)

    /**
     * Search with Podcasts picked above the results. Mochy lists a service's answer as songs, artists and albums:
     * episodes are the songs, shows the albums. A show named exactly like what was typed also comes as an "artist",
     * so it gets the big card on top, which plays its newest episodes, and its own newest episodes head the songs.
     * Tapping a show in the list searches for it by name and publisher, which lands right here again.
     */
    override suspend fun search(query: String, limit: Int): IntegrationSearchResult = io {
        val text = query.trim()
        if (text.isEmpty()) return@io IntegrationSearchResult()
        if (looksLikeLink(text)) {
            val show = showAt(text).getOrNull() ?: return@io IntegrationSearchResult()
            return@io IntegrationSearchResult(
                tracks = newestOf(show, limit).map { (from, episode) -> trackOf(episode, from) },
                albums = listOf(showAlbum(show)),
                artists = listOf(showArtist(show)),
            ).also { saveNames() }
        }
        commandIn(text)?.let { (follow, name) -> return@io followFromSearch(follow, name, limit).distinct() }
        listNamed(text)?.let { list -> return@io listPage(list, limit).distinct() }
        genreNamed(text)?.let { genre -> return@io genrePage(genre, limit).distinct() }
        if (limit <= TypingLimit) return@io whileTyping(text).distinct()
        val began = now()
        coroutineScope {
            // the same question the catalog's search asks, so the answers are shared
            val episodeSearch = async(Dispatchers.IO) { searchEpisodes(text, 25) }
            val searched = searchShows(text, FullSearchShows)
            val typed = Text.nameKey(text)
            fun isNamed(show: Show) = Text.nameKey(show.title) == typed || Text.nameKey(show.title + show.author) == typed
            // tapping a show in the list searches its name and publisher, which the directory doesn't always know as one
            // phrase: a show followed or seen lately is recognised by it all the same
            val known = if (searched.any(::isNamed)) null else (subscriptions + shows.values()).firstOrNull(::isNamed)
            val foundShows = listOfNotNull(known) + searched
            val named = foundShows.firstOrNull(::isNamed)
            // the shows' own newest episodes are fetched while the episode search is still out
            val ownSearch = async {
                if (named != null) {
                    showPage(named)
                } else {
                    // no show called exactly that: the newest episode of each of the few shows whose name has the words in
                    // it comes first, so "handelsblatt" starts with today's briefing rather than an old episode that mentions it
                    // the best of them brings a few more, so its latest are there without tapping it (a tap starts a new
                    // search, which mochy opens on its first source again); each show's newest still comes first
                    val leaders = foundShows.filter { typed.isNotEmpty() && typed in Text.nameKey(it.title) }.take(LeadingShows)
                    val newest = leaders.mapIndexed { i, show -> async { quickNewest(show, if (i == 0) TopLeaderEpisodes else 1) } }.awaitAll()
                    newest.map { it.take(1) }.flatten() + newest.firstOrNull().orEmpty().drop(1)
                }
            }
            val foundEpisodes = episodeSearch.await()
            if (foundShows.isEmpty() && foundEpisodes.isEmpty()) {
                ownSearch.cancel()
                return@coroutineScope IntegrationSearchResult(
                    albums = listOfNotNull(whyNothing(began)?.let { IntegrationAlbum(id = it.browseId, name = it.title, artist = it.artists?.firstOrNull()?.name.orEmpty()) }),
                )
            }
            val own = ownSearch.await()
            val tracks = (own + foundEpisodes).distinctBy { it.second.id }.take(maxOf(limit, own.size))
            IntegrationSearchResult(
                tracks = tracks.map { (show, episode) -> trackOf(episode, show) },
                albums = (listOfNotNull(named) + foundShows).distinctBy { it.key }.map(::showAlbum),
                artists = named?.let { listOf(showArtist(it), followRow(it)) }.orEmpty(),
            ).distinct().also { saveNames() }
        }
    }

    /** Mochy keys every row of a search by its id and stops at a second row with the same one: each id comes once */
    private fun IntegrationSearchResult.distinct(): IntegrationSearchResult = copy(
        tracks = tracks.distinctBy { it.id ?: (it.title + it.artist) },
        albums = albums.distinctBy { it.id },
        artists = artists.distinctBy { it.id },
        playlists = playlists.distinctBy { it.id },
    )

    // ---- following from search ----

    /**
     * The row under a show's episodes that follows it, or lets go of it. Mochy lists it with the artists, and a tap on
     * an artist searches its name: so the row's name is the command, and [search] carries it out when it comes back.
     * The mark in front keeps it apart from anything typed ("follow the money" is a search like any other).
     */
    private fun followRow(show: Show): IntegrationArtist {
        val followed = subscriptions.any { it.key == show.key }
        return IntegrationArtist(
            id = FollowRow + show.key,
            name = if (followed) "$UnfollowMark ${words.unfollow} ${show.title}" else "$FollowMark ${words.follow} ${show.title}",
            genres = listOf(if (followed) words.tapToUnfollow else words.tapToFollow),
            artworkUrl = show.image,
            shareUrl = show.link ?: show.feedUrl,
        )
    }

    /** whether to follow (or unfollow), and the show's name, when [text] is one of [followRow]'s names */
    private fun commandIn(text: String): Pair<Boolean, String>? {
        val follow = when {
            text.startsWith(FollowMark) -> true
            text.startsWith(UnfollowMark) -> false
            else -> return null
        }
        // the word after the mark, in whichever language the row was written
        val name = text.drop(1).trim().substringAfter(' ', "").trim()
        return if (name.isEmpty()) null else follow to name
    }

    private suspend fun followFromSearch(follow: Boolean, name: String, limit: Int): IntegrationSearchResult {
        val typed = Text.nameKey(name)
        val show = names[typed]?.let { key ->
            shows.get(key) ?: subscriptions.firstOrNull { it.key == key } ?: runCatching { loadFeed(key) }.getOrNull()?.show
        } ?: subscriptions.firstOrNull { Text.nameKey(it.title) == typed }
            ?: runCatching { searchShows(name, FullSearchShows) }.getOrDefault(emptyList()).firstOrNull { Text.nameKey(it.title) == typed }
            ?: return IntegrationSearchResult()
        // mochy also runs a small search for every letter typed and for pictures: only a search that was sent acts
        if (limit > TypingLimit) {
            if (follow) follow(listOf(show)) else removeItem(show.key)
        }
        val episodes = if (limit > TypingLimit) showPage(show) else emptyList()
        return IntegrationSearchResult(
            tracks = episodes.map { (from, episode) -> trackOf(episode, from) },
            albums = listOf(showAlbum(show)),
            artists = listOf(followRow(show)),
        ).also { saveNames() }
    }

    // ---- the lists: new episodes, recently played, popular now ----

    /** the list a tile of the search page's grid opens, by the name it searches */
    private fun listNamed(text: String): String? {
        val typed = Text.nameKey(text)
        return ListNames.entries.firstOrNull { (_, names) -> names.any { Text.nameKey(it) == typed } }?.key
    }

    private suspend fun listPage(list: String, limit: Int): IntegrationSearchResult {
        val yours = homeShows()
        // a tile's picture: no feeds are read for it
        if (limit <= TypingLimit) {
            val covers = when (list) {
                PopularPlaylist -> charts.get("$country|0").orEmpty()
                else -> yours.map { shows.get(it.key) ?: it }
            }
            return IntegrationSearchResult(albums = covers.take(limit).map(::showAlbum))
        }
        val tracks = playlistTracks(IntegrationPlaylist(id = list, name = list))
        val from = when (list) {
            PopularPlaylist -> runCatching { topShows(null) }.getOrDefault(emptyList()).take(PopularShows)
            else -> yours.map { shows.get(it.key) ?: it }
        }
        return IntegrationSearchResult(tracks = tracks, albums = from.filter { it.title != Unnamed }.map(::showAlbum)).also { saveNames() }
    }

    /**
     * A show's page, as search gives it when the show is named: every episode the settings allow, in their order.
     * Mochy lists ten of them under "All" and the whole list under "Music". It's also what a tap on a show leads to,
     * since a tap searches the show's name and publisher.
     */
    private suspend fun showPage(show: Show): List<Pair<Show, Episode>> {
        val all = quickNewest(show, episodeLimit.coerceAtMost(ShowPageEpisodes))
        return if (oldestFirst) all.asReversed() else all
    }

    private fun genreNamed(text: String): Genre? {
        val typed = Text.nameKey(text).takeIf { it.isNotEmpty() } ?: return null
        return AppleDirectory.Genres.firstOrNull { Text.nameKey(it.name) == typed || Text.nameKey(words.genre(it)) == typed }
    }

    /**
     * A genre tile from the grid on Mochy's search page: the genre's chart as albums, with the newest episode of the
     * first few shows as songs. Mochy asks the same with a small limit for each tile's pictures; that gets the shows
     * only, from one chart request that's then kept for an hour.
     */
    /**
     * A genre's page: its chart's shows, and the newest episode of the first few. Mochy also asks each tile of its
     * genre grid for a picture with a small search, and takes two covers from it: that gets a few shows and no episodes.
     */
    private suspend fun genrePage(genre: Genre, limit: Int): IntegrationSearchResult = coroutineScope {
        val withEpisodes = limit > TypingLimit
        val began = now()
        val top = runCatching { topShows(genre.id) }.getOrDefault(emptyList())
        if (top.isEmpty()) {
            return@coroutineScope IntegrationSearchResult(
                albums = listOfNotNull(whyNothing(began)?.let { IntegrationAlbum(id = it.browseId, name = it.title, artist = it.artists?.firstOrNull()?.name.orEmpty()) }),
            )
        }
        val newest = if (!withEpisodes) emptyList() else top.take(GenreEpisodes).map { show ->
            async { runCatching { quickNewest(show, 1) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten().sortedByDescending { (_, episode) -> episode.publishedMs ?: 0L }
        IntegrationSearchResult(
            tracks = newest.map { (show, episode) -> trackOf(episode, show) },
            albums = (if (withEpisodes) top else top.take(limit)).map(::showAlbum),
        ).also { saveNames() }
    }

    /**
     * Podcast genres for the grid on Mochy's search page, which shows the genres of the service search opens on. So
     * they're there with Podcasts first in search: a tile searches the genre's name, which gives its chart.
     */
    override suspend fun categories(): List<IntegrationCategory> {
        val lists = playlists(10).map { list ->
            IntegrationCategory(
                id = list.id,
                title = list.name,
                subtitle = words.listenNow,
                colorHex = ListColors[list.id],
                artworkUrl = list.artworkUrl,
                query = list.name,
            )
        }
        // your shows as a grid of covers, the way a podcast app opens: a tile searches the show's name, which is its page
        val followed = subscriptions.map { shows.get(it.key) ?: it }
        val listened = played.recent(MaxPlayedLooked).distinctBy { it.showKey }
            .filter { play -> followed.none { it.key == play.showKey } }.map(::showOfPlay)
        val yours = (followed + listened).filter { it.title != Unnamed }.distinctBy { Text.nameKey(it.title) }.take(ShowTiles).map { show ->
            rememberName(show)
            IntegrationCategory(
                id = Ids.ShowPrefix + show.key,
                title = show.title,
                subtitle = words.yourShows,
                colorHex = ShowTileColor,
                artworkUrl = show.image,
                query = show.title,
            )
        }
        val genres = AppleDirectory.Genres.map { genre ->
            IntegrationCategory(
                id = Ids.GenrePrefix + genre.id,
                title = words.genre(genre),
                subtitle = words.genres,
                colorHex = genre.color,
                artworkUrl = charts.get("$country|${genre.id}")?.firstNotNullOfOrNull { it.image },
                query = words.genre(genre),
            )
        }
        return (lists + yours + genres).also { saveNames() }
    }

    /**
     * With Podcasts first in search, mochy asks for suggestions with a full search on every letter typed (with a small
     * limit, which is how it's told apart). Apple answers about twenty questions a minute, so a full search per letter
     * would have it refusing before enter is pressed. While typing only shows are looked up, as the catalog's
     * suggestions do, and the newest episode of a show whose feed is already in.
     */
    private fun whileTyping(text: String): IntegrationSearchResult {
        if (text.length < 2) return IntegrationSearchResult()
        val found = showsWhileTyping(text)
        val typed = Text.nameKey(text)
        val named = found.firstOrNull { Text.nameKey(it.title) == typed }
        val tracks = found.take(2).mapNotNull { show -> feeds.get(show.key)?.let { feed -> feed.episodes.firstOrNull()?.let { trackOf(it, feed.show) } } }
        return IntegrationSearchResult(tracks = tracks, albums = found.map(::showAlbum), artists = listOfNotNull(named?.let(::showArtist)))
    }

    /**
     * The shelves Podcasts adds under Home: what's new in the shows you follow, and a row of popular shows, from the
     * genre you follow most or the overall chart. Mochy shows a row only once it has at least four episodes for it.
     */
    override suspend fun personalizedShelves(): List<IntegrationShelf> = io {
        val followed = homeShows()
        val shelves = ArrayList<IntegrationShelf>()
        if (followed.isNotEmpty()) {
            shelves += IntegrationShelf(
                id = "followed",
                title = words.newEpisodes,
                playlists = listOf(IntegrationPlaylist(id = NewEpisodesPlaylist, name = words.newEpisodes, ownerName = info.name)),
            )
        }
        val genre = if (followed.isEmpty()) null else homeGenres(followed).firstOrNull()
        val keys = followed.map { it.key }.toSet()
        val top = runCatching { topShows(genre?.id) }.getOrDefault(emptyList()).filter { it.key !in keys }.take(HomeShows)
        if (top.isNotEmpty()) {
            shelves += IntegrationShelf(
                id = "top",
                title = genre?.let { words.topIn(words.genre(it)) } ?: words.topShows,
                // mochy fills this row with the first three of each show's albumTracks: marked, so those are the newest
                // whatever order the show's own page is set to
                albums = top.map { showAlbum(it).copy(id = NewestOf + it.key) },
            )
        }
        shelves
    }

    // ---- Podcasts' own page in Mochy: a podcast library ----

    /**
     * Podcasts' own page (Settings > Modules > Podcasts > Open integration) has a Playlists and an Albums tab, and a
     * tap on either kind opens its episodes. Playlists: what's new in your shows, what you played lately, and what's
     * popular now. Asked each time Home loads, so this only lists them; their episodes are looked up when one is opened.
     */
    override suspend fun playlists(limit: Int): List<IntegrationPlaylist> {
        val yours = homeShows()
        val lists = ArrayList<IntegrationPlaylist>()
        if (yours.isNotEmpty()) {
            lists += IntegrationPlaylist(
                id = NewEpisodesPlaylist,
                name = words.newEpisodes,
                description = words.fromShows(subscriptions.isNotEmpty()),
                ownerName = info.name,
                artworkUrl = yours.firstNotNullOfOrNull { (shows.get(it.key) ?: it).image },
            )
        }
        val recent = played.recent(1).firstOrNull()
        if (recent != null) {
            lists += IntegrationPlaylist(
                id = PlayedPlaylist,
                name = words.recentlyPlayed,
                ownerName = info.name,
                artworkUrl = (episodes.get(recent.episodeId)?.image) ?: showFor(recent.showKey).image,
            )
        }
        lists += IntegrationPlaylist(
            id = PopularPlaylist,
            name = words.popularNow,
            description = words.newestOfTheChart,
            ownerName = info.name,
            artworkUrl = charts.get("$country|0")?.firstNotNullOfOrNull { it.image },
        )
        return lists.take(limit.coerceAtLeast(1))
    }

    /**
     * The Albums tab: the shows you follow, then the ones you've been listening to, and while that's only a few,
     * popular shows to start from. Each says which it is in the line under it.
     */
    override suspend fun savedAlbums(limit: Int): List<IntegrationAlbum> = io {
        val followed = subscriptions.map { shows.get(it.key) ?: it }
        val listened = played.recent(MaxPlayedLooked).distinctBy { it.showKey }
            .filter { play -> followed.none { it.key == play.showKey } }
            .map(::showOfPlay).filter { it.title != Unnamed }
        val yours = followed.map { showAlbum(it) } + listened.map { showAlbum(it).copy(releaseYear = words.playedLately) }
        val more = if (yours.size >= LibraryShows) emptyList() else {
            runCatching { topShows(null) }.getOrDefault(emptyList())
                .filter { show -> yours.none { it.id == show.key } }
                .take(LibraryShows * 2 - yours.size)
                .map { show -> showAlbum(show).copy(releaseYear = listOfNotNull(words.popular, showNote(show)).joinToString(" · ")) }
        }
        (yours + more).take(limit.coerceAtLeast(1)).also { saveNames() }
    }

    /** a show you listened to, as well as it's known: from this session, else from what was written down with the play */
    private fun showOfPlay(play: PlayedLog.Play): Show {
        val known = showFor(play.showKey)
        if (known.title != Unnamed) return known
        val title = play.showTitle ?: memo.find(play.showKey, play.title, null)?.showTitle ?: return known
        return Show(play.showKey, title, author = play.showAuthor.orEmpty(), image = play.showImage)
    }

    override suspend fun playlistTracks(playlist: IntegrationPlaylist): List<IntegrationTrack> = io {
        when (playlist.id) {
            NewEpisodesPlaylist -> {
                // with only a show or two followed, each may give more than three, or the row would be too short to show
                val yours = homeShows()
                val perShow = maxOf(PerShowOnHome, NewEpisodesOnHome / 2 / yours.size.coerceAtLeast(1))
                latest(yours, perShow, NewEpisodeDays, NewEpisodesOnHome).map { (show, episode) -> trackOf(episode, show) }
            }
            PlayedPlaylist -> listeningHistory(PlayedLogSize).map { it.track }
            PopularPlaylist -> coroutineScope {
                val top = runCatching { topShows(null) }.getOrDefault(emptyList()).take(PopularShows)
                top.map { show -> async { runCatching { quickNewest(show, 1) }.getOrDefault(emptyList()) } }.awaitAll().flatten()
                    .map { (show, episode) -> trackOf(episode, show) }
            }
            else -> emptyList()
        }.also { saveNames() }
    }

    /**
     * A show's episodes, for its row in the Albums tab and for Home's popular row: every one the settings allow, in
     * their order. Home's row is marked and gets the newest.
     */
    override suspend fun albumTracks(album: IntegrationAlbum): List<IntegrationTrack> = io {
        if (album.id.startsWith(NewestOf)) {
            return@io newestOf(showFor(album.id.removePrefix(NewestOf)), PerShowOnHome).map { (show, episode) -> trackOf(episode, show) }.also { saveNames() }
        }
        val feed = loadFeed(album.id) ?: return@io emptyList()
        val some = feed.episodes.take(episodeLimit.coerceAtMost(ShowPageEpisodes))
        (if (oldestFirst) some.asReversed() else some).map { trackOf(it, feed.show) }.also { saveNames() }
    }

    /**
     * The episodes played lately. Mochy builds Home's "Because you like" row and its daily picks from a service's
     * history, so these bring more of the shows you're listening to onto Home. Mochy keeps its own history of what
     * it played; Podcasts doesn't say it has a history to sync, so nothing is counted twice.
     */
    override suspend fun listeningHistory(limit: Int): List<IntegrationHistoryEntry> = io {
        played.recent(limit).mapNotNull { play ->
            val episode = episodes.get(play.episodeId) ?: memo.find(play.showKey, play.title, null)?.episode ?: return@mapNotNull null
            val show = shows.get(play.showKey) ?: feeds.get(play.showKey)?.show
                ?: subscriptions.firstOrNull { it.key == play.showKey }
                ?: memo.find(play.showKey, play.title, null)?.let { Show(play.showKey, it.showTitle) }
                ?: return@mapNotNull null
            IntegrationHistoryEntry(track = trackOf(episode, show), playedAtMs = play.atMs, contextName = show.title)
        }.also { saveNames() }
    }

    /**
     * What a radio started from search plays. From a show (the big card on top): its newest episodes. From an
     * episode: the ones that came out after it, then the newest of the other shows you follow, then older ones.
     */
    override suspend fun recommendations(seedTracks: List<String>, seedArtists: List<String>, limit: Int): List<IntegrationTrack> = io {
        // nothing to start from (Home's daily picks for someone new): the newest episode of each show followed
        if (seedTracks.isEmpty() && seedArtists.isEmpty()) {
            // up next after a song that isn't an episode: nothing, so the music goes on with music
            if (now() - notAnEpisodeAt < NotAnEpisodeWindowMs) return@io emptyList()
            return@io latest(homeShows().take(MaxFollowedOnHome), 1, NewEpisodeDays, limit)
                .map { (show, episode) -> trackOf(episode, show) }.also { saveNames() }
        }
        val fromShows = seedArtists.flatMap { key -> runCatching { newestOf(showFor(key.removePrefix(FollowRow)), limit) }.getOrDefault(emptyList()) }
        // up next names its seed by the end of the link matchTrackLink gave, so that's looked up as well as an episode's id
        val seeds = seedTracks.map { linkSeeds[it] ?: it }
        val fromEpisodes = seeds.flatMap { id -> runCatching { upNext(id)?.after }.getOrNull().orEmpty() }
        (fromShows + fromEpisodes).distinctBy { it.second.id }.filter { it.second.id !in seeds }.take(limit)
            .map { (show, episode) -> trackOf(episode, show) }.also { saveNames() }
    }

    override fun shareUrlFor(kind: String, id: String): String? = when (kind) {
        "album", "artist" -> showFor(id).let { it.link ?: it.feedUrl }
        else -> episodes.get(id)?.let { it.link ?: Text.https(it.audioUrl) }
    }

    /**
     * The link Mochy copies when an episode is shared: the episode's own page, else its show's, else the audio itself.
     * Mochy asks this of every song shared, so anything that isn't an episode of a show handed out here gets null at once
     * and the next source in the Share list (YouTube Music) makes the link.
     */
    override suspend fun matchTrackLink(title: String, artists: List<String>, album: String?, durationMs: Long?, isrc: String?): String? = io {
        val track = TrackQuery(title, artists, album = album, durationMs = durationMs)
        val key = showNamedIn(track) ?: run {
            notAnEpisodeAt = now()
            return@io null
        }
        val (episode, show) = runCatching { findByTitle(key, track) }.getOrNull() ?: return@io null
        val link = episode.link ?: show.link ?: Text.https(episode.audioUrl)
        idInLink(link)?.let { linkSeeds[it] = episode.id }
        link
    }

    /**
     * When the time a song that isn't an episode was matched. Up next asks for a link first and then for what comes
     * after it; for a song Podcasts doesn't know that second question comes with no seed, the same as Home's daily
     * picks. Answered with new episodes, podcasts would pile into a queue of music.
     */
    @Volatile private var notAnEpisodeAt = 0L

    // what Mochy reads as a track's id in a link: apple's ?i=, else the link's last part. kept to find the episode again
    private val linkSeeds = ConcurrentHashMap<String, String>()

    private fun idInLink(url: String): String? =
        Regex("[?&]i=([^&#]+)").find(url)?.groupValues?.get(1)
            ?: url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }

    // downloads that outlast the search that started them, so the feed is ready once the show is tapped
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** how long a search waits for a show's own feed before taking the directory's short list instead */
    internal var feedWaitMs = FeedWaitMs

    /**
     * The newest episodes of a show without keeping search waiting: some feeds are many megabytes and take a while on
     * a phone. When the feed isn't in after a few seconds, apple's directory lists the same newest episodes in a few
     * kilobytes, and the feed goes on loading for when the show is opened.
     */
    private suspend fun quickNewest(show: Show, count: Int): List<Pair<Show, Episode>> {
        feeds.get(show.key)?.let { feed -> return feed.episodes.take(count).map { feed.show to it } }
        val whole = background.async { runCatching { newestOf(show, count) }.getOrNull().orEmpty() }
        withTimeoutOrNull(feedWaitMs) { whole.await() }?.let { return it }
        // a show added by its feed link has no directory entry, so its feed gets a little longer
        val id = show.itunesId ?: return withTimeoutOrNull(feedWaitMs * 2) { whole.await() }.orEmpty()
        val listed = runCatching { directory.episodes(id, count) }.getOrNull()
        return listed?.episodes.orEmpty().take(count).map { episode ->
            episodes.put(episode.id, episode)
            showFor(show.key).let { if (it.title == "Podcast") show else it } to episode
        }
    }

    private fun newestOf(show: Show, count: Int): List<Pair<Show, Episode>> {
        val feed = loadFeed(show.key) ?: return emptyList()
        return feed.episodes.take(count).map { feed.show to it }
    }

    /**
     * An episode the way Mochy shows a service's song: the show is its artist. That's also all Mochy hands back when
     * it's played, so the show's name is written down here, to find the episode again by its title.
     *
     * There's no album on purpose. Mochy turns a service song's album into a "View album" row in the player and the
     * song menus, and that opens Mochy's own album page, which asks YouTube about the show and stays blank.
     */
    private fun trackOf(episode: Episode, show: Show): IntegrationTrack {
        rememberName(show)
        memo.put(show, episode)
        episodes.put(episode.id, episode)
        return IntegrationTrack(
            id = episode.id,
            title = episode.title,
            artist = episodeLine(episode, show),
            album = null,
            durationMs = episode.durationSec?.let { it * 1000L },
            artworkUrl = episode.image ?: show.image,
            shareUrl = episode.link ?: show.link ?: Text.https(episode.audioUrl),
            sourceId = episode.id,
        )
    }

    /**
     * The one line mochy shows under a service's song is its artist, so that's where an episode says what it is:
     * its show, and the day it came out, as a podcast app lists them. Mochy cuts an artist only at "," "&" "feat." and
     * "ft.", so the show's name stays whole, and [showNamedIn] reads the show back from it when the episode is played.
     */
    private fun episodeLine(episode: Episode, show: Show): String {
        val day = episode.publishedMs?.takeIf { showDays }?.let { Days.label(it, words.locale, now()) } ?: return show.title
        return show.title + DaySeparator + day
    }

    // mochy writes a show's row as "publisher · year": the year's place says whether it's followed, or else its topic.
    // a tap only searches name and publisher, so this never gets in the way of finding the show again
    private fun showAlbum(show: Show) = IntegrationAlbum(
        id = show.key,
        name = show.title,
        artist = show.author,
        releaseYear = showNote(show),
        artworkUrl = show.image,
        shareUrl = show.link ?: show.feedUrl,
    )

    private fun showNote(show: Show): String? {
        if (subscriptions.any { it.key == show.key }) return words.following
        val genreId = show.genreId ?: shows.get(show.key)?.genreId ?: return null
        return AppleDirectory.Genres.firstOrNull { it.id == genreId }?.let(words::genre)
    }

    private fun showArtist(show: Show) = IntegrationArtist(
        id = show.key,
        name = show.title,
        genres = listOfNotNull(show.author.takeIf { it.isNotBlank() }),
        artworkUrl = show.image,
        shareUrl = show.link ?: show.feedUrl,
    )

    // shows by name, for playing an episode Mochy only knows by title and show. kept as one line per show, newest last
    private val names = ConcurrentHashMap<String, String>()
    private val played = PlayedLog(load = { host?.storage?.get(PlayedKey) }, store = { host?.storage?.set(PlayedKey, it) }, now = { now() })

    private val memo = EpisodeMemo(load = { host?.storage?.get(MemoKey) }, store = { host?.storage?.set(MemoKey, it) })
    private val nameOrder = ArrayDeque<String>()
    @Volatile private var namesChanged = false

    private fun readNames(host: ModuleHost) {
        val saved = runCatching { host.storage.get(NamesKey) }.getOrNull() ?: return
        synchronized(nameOrder) {
            saved.lineSequence().mapNotNull { line -> line.split('\t').takeIf { it.size == 2 } }.forEach { (name, key) ->
                if (names.put(name, key) == null) nameOrder.addLast(name)
            }
        }
    }

    private fun rememberName(show: Show) {
        val name = Text.nameKey(show.title).takeIf { it.isNotEmpty() } ?: return
        if (names[name] == show.key) return
        keep(show)
        synchronized(nameOrder) {
            if (names.put(name, show.key) == null) nameOrder.addLast(name)
            while (nameOrder.size > MaxNames) names.remove(nameOrder.removeFirst())
            namesChanged = true
        }
    }

    private fun saveNames() {
        memo.save()
        if (!namesChanged) return
        val text = synchronized(nameOrder) {
            namesChanged = false
            nameOrder.joinToString("\n") { "$it\t${names[it]}" }
        }
        runCatching { host?.storage?.set(NamesKey, text) }
    }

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
        if (old.image != null && old.author.isNotBlank() && (old.genreId != null || show.genreId == null)) return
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
                    show.genreId?.let { put("genre", it) }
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
                genreId = o.long("genre")?.toInt(),
            )
        }
    }.getOrDefault(emptyList())

    private fun String.itunesId(): Long? = if (startsWith("i")) drop(1).toLongOrNull() else null

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        /**
         * The same id as the provider in pack/pack.json: mochy turns a community pack away when the two differ.
         * It was "aimdi.podcasts" up to 1.5.7. Mochy 10.1, when it first sets up its search and home stacks after an
         * update, marks every module already installed as seen without putting it in them, and never places a seen one
         * later. A Podcasts installed before that update never got a search chip or a row on Home, whatever version of
         * the pack came after. Under a new id Mochy meets it as new and places it everywhere it fits.
         */
        const val Id = "aimdi.mochypodcasts"
        const val Version = "1.9.0"
        const val SourceUrl = "https://github.com/aimdi/mochy_podcasts"

        private const val UserAgent = "MochyPodcasts/$Version"
        private const val Auto = "auto"
        private const val FieldCountry = "country"
        private const val FieldLimit = "episodes"
        private const val FieldOrder = "order"
        private const val FieldDays = "days"
        private const val DaySeparator = " · "
        private const val FollowRow = "follow:"
        private const val FollowMark = "＋"
        private const val UnfollowMark = "✕"
        private const val ShowTiles = 40
        private const val ShowTileColor = 0xFF7C5CFFL
        private val ListColors = mapOf(NewEpisodesPlaylist to 0xFF1DB954L, PlayedPlaylist to 0xFF3B82F6L, PopularPlaylist to 0xFFE5484DL)
        // the lists by every name a tile may have searched them by, whichever language the app was in then
        private val ListNames = mapOf(
            NewEpisodesPlaylist to listOf("New episodes", "Neue Folgen"),
            PlayedPlaylist to listOf("Recently played", "Zuletzt gehört"),
            PopularPlaylist to listOf("Popular now", "Gerade beliebt"),
        )
        private const val AboutChars = 5000


        // storage: which show an episode id's first five letters stand for, where a show's feed is, and the followed shows
        private const val ShowOfHash = "s."
        private const val FeedOfShow = "f."
        private const val FollowedKey = "followed"
        private const val NamesKey = "names"
        private const val MemoKey = "episodes"
        private const val BigFeedsKey = "bigfeeds"
        private const val PlayedKey = "played"
        private const val MaxBigFeeds = 50
        private const val MaxNames = 400

        private const val Minute = 60_000L
        private const val Hour = 60 * Minute
        // apple's search answers about twenty questions a minute; typing gets part of that, the rest stays for real searches
        private const val SuggestionsPerMinute = 6
        private const val AppleRest = Minute
        private const val SuggestionSize = 8
        private const val SuggestionsAtHand = 4
        private const val SuggestionQueries = 5
        private const val FullSearchShows = 20
        private const val ExactMatches = 3
        private val LooksLikeHost = Regex("^[^/\\s]+\\.[A-Za-z]{2,}(/|$)")
        private const val ChartSize = 50
        private const val HomeGenreShelves = 6
        const val NewEpisodesPlaylist = "podnew"
        const val PlayedPlaylist = "podplayed"
        const val PopularPlaylist = "podpopular"
        private const val NewestOf = "newest:"
        private const val Unnamed = "Podcast"
        private const val LibraryShows = 6
        private const val PopularShows = 12
        private const val PlayedLogSize = 50
        private const val GenreEpisodes = 8
        private const val ShowPageEpisodes = 500
        private const val PerShowInPlaylist = 10
        private const val PlaylistDays = 60L
        private const val PlaylistSize = 100
        private const val NewEpisodeDays = 30L
        private const val PerShowOnHome = 3
        private const val NewEpisodesOnHome = 24
        private const val SimilarShows = 12
        private const val ShowArtistEpisodes = 12
        private const val OlderUpNext = 10
        private const val RelatedEpisodes = 10
        private const val ShelfSize = 20
        private const val HomeShows = 4
        private const val LeadingShows = 3
        private const val ListenedOnHome = 5
        private const val NotAnEpisodeWindowMs = 5_000L
        private const val MaxPlayedLooked = 50
        private const val TopLeaderEpisodes = 3
        private const val FeedWaitMs = 4_000L
        // mochy's suggestions ask for 8, its search page for 25 and its genre pages for 6
        private const val TypingLimit = 8
        private const val FullRow = 4
        private const val UpNextSize = 25
        private const val RememberedPerFeed = 60
        private const val MaxFollowed = 300
        private const val MaxFollowedOnHome = 20
        private const val MaxFeedBytes = 8 * 1024 * 1024
        private const val MaxOpmlBytes = 5 * 1024 * 1024
        private const val MaxZipEntries = 50

        private val CountryCode = Regex("[a-z]{2}")
        private val HomeGenres = listOf(1489, 1303, 1488, 1318, 1324).mapNotNull { id -> AppleDirectory.Genres.firstOrNull { it.id == id } }
    }
}

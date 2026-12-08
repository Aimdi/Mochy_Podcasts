package io.github.aimdi.podcasts

import com.mochyy.mochymusic.module.CatalogSessionConfig
import com.mochyy.mochymusic.module.DiagnosticStep
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.ItemProblem
import com.mochyy.mochymusic.module.ItemsAdded
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.StreamFormat
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.ArtistItem
import com.mochyy.mochymusic.module.catalog.CatalogLocale
import com.mochyy.mochymusic.module.catalog.PlaylistItem
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PodcastsModuleTest {

    // the module starts in the phone's language until mochy tells it its own; these tests are written in english
    private fun module(host: FakeHost = FakeHost.withDirectory()): Pair<PodcastsModule, FakeHost> {
        java.util.Locale.setDefault(java.util.Locale.US)
        return PodcastsModule().also { it.attach(host) } to host
    }

    private val kelp = Ids.episodeId("i1500000001", "tidepool-0004")
    private val lowTide = Ids.episodeId("i1500000001", "tidepool-0001")

    // ---- search ----

    @Test
    fun searchListsShowsAsAlbumsAndEpisodesAsSongs() = runBlocking {
        val (module, _) = module()
        val page = module.searchSummary("tidepool")
        // the show named like what was typed, then the other podcasts under a heading that says so, then episodes
        assertEquals(listOf("Podcasts", "Podcasts", "Episodes"), page.summaries.map { it.title })

        val show = page.summaries[0].items.first() as AlbumItem
        assertEquals("Tidepool Radio", show.title)
        assertEquals(FakeHost.ShowAlbum, show.browseId)
        assertEquals(show.browseId, show.playlistId)
        assertEquals("Harbor Audio", show.artists!!.single().name)
        assertEquals("podartist_900100", show.artists!!.single().id)
        assertTrue(show.thumbnail.endsWith("/600x600bb.jpg"))
        assertEquals("https://podcasts.apple.com/us/podcast/tidepool-radio/id1500000001", show.shareLink)
        assertTrue((page.summaries[1].items.single() as AlbumItem).explicit)

        val episode = page.summaries[2].items.first() as SongItem
        assertEquals(kelp, episode.id)
        assertEquals("Kelp Forests at Night", episode.title)
        // among episodes of many shows, the line under the title names the show and then the day
        assertEquals(listOf("Tidepool Radio", "3 Jun 2025"), episode.artists.map { it.name })
        assertEquals(listOf("podshow_i1500000001", "podday_20250603_i1500000001"), episode.artists.map { it.id })
        assertEquals(FakeHost.ShowAlbum, episode.album!!.id)
        assertEquals(3723, episode.duration)
        assertTrue(episode.explicit)
        assertEquals(kelp, episode.endpoint!!.videoId)
    }

    @Test
    fun aFilteredSearchGivesOnlyThatKind() = runBlocking {
        val (module, _) = module()
        assertTrue(module.search("tidepool", SearchFilter.FILTER_SONG).items.all { it is SongItem })
        assertTrue(module.search("tidepool", SearchFilter.FILTER_ALBUM).items.all { it is AlbumItem })
        val author = module.search("harbor", SearchFilter.FILTER_ARTIST).items.single() as ArtistItem
        assertEquals("podartist_900100", author.id)
        // no chip leaves the page empty: the two playlist chips list the podcasts too
        assertTrue(module.search("tidepool", SearchFilter.FILTER_COMMUNITY_PLAYLIST).items.all { it is AlbumItem })
        assertEquals(2, module.search("tidepool", SearchFilter.FILTER_FEATURED_PLAYLIST).items.size)
        assertTrue(module.search("   ", SearchFilter.FILTER_SONG).items.isEmpty())
    }

    @Test
    fun theSameSearchTwiceAsksTheDirectoryOnce() = runBlocking {
        val (module, host) = module()
        module.searchSummary("tidepool")
        val before = host.asked.size
        module.searchSummary("Tidepool ")
        assertEquals(before, host.asked.size)
    }

    @Test
    fun typingShowsMatchingShowsStraightAway() = runBlocking {
        val (module, host) = module()
        // one or two letters ask nothing
        assertTrue(module.searchSuggestions("t").recommendedItems.isEmpty())
        module.searchSuggestions("ti")
        assertTrue(host.asked.isEmpty())

        val typed = module.searchSuggestions("tide")
        assertEquals(listOf("Tidepool Radio", "Tide Tables After Dark"), typed.queries)
        assertEquals(FakeHost.ShowAlbum, (typed.recommendedItems.first() as AlbumItem).browseId)
        assertEquals(1, host.asked.size)

        // the same letters again, and then the full search for them, ask nothing new about shows
        module.searchSuggestions("tide")
        module.searchSummary("tide")
        assertEquals(1, host.asked.count { "entity=podcast&" in it })
    }

    @Test
    fun showsAlreadyAtHandAreSuggestedWithoutAsking() = runBlocking {
        val (module, host) = module()
        module.addLink("https://feeds.example/tidepool.xml")
        val before = host.asked.size
        val typed = module.searchSuggestions("ra")
        assertEquals(listOf("Tidepool Radio"), typed.queries)
        assertEquals(before, host.asked.size)
    }

    @Test
    fun fastTypingDoesNotUseUpTheDirectory() = runBlocking {
        val (module, host) = module()
        var time = 1_000_000L
        module.now = { time }
        repeat(30) { module.searchSuggestions("tidepool number $it") }
        assertEquals(6, host.asked.size)
        // a minute later there's room again
        time += 61_000
        module.searchSuggestions("tidepool later")
        assertEquals(7, host.asked.size)
    }

    @Test
    fun aLinkPastedIntoSearchFindsItsShow() = runBlocking {
        val (module, _) = module()
        val byFeed = module.searchSummary("https://feeds.example/tidepool.xml")
        assertEquals(listOf("Podcasts", "Episodes"), byFeed.summaries.map { it.title })
        assertEquals("Tidepool Radio", byFeed.summaries[0].items.single().title)
        assertEquals(4, byFeed.summaries[1].items.size)

        val byApple = module.searchSuggestions("https://podcasts.apple.com/us/podcast/tidepool-radio/id1500000001")
        assertEquals(FakeHost.ShowAlbum, (byApple.recommendedItems.single() as AlbumItem).browseId)
        assertTrue(module.searchSummary("https://gone.example/feed.xml").summaries.isEmpty())
    }

    // ---- a show's page ----

    @Test
    fun aShowFromTheChartsOpensWithItsEpisodes() = runBlocking {
        val (module, host) = module()
        val top = module.newReleaseAlbums()
        assertEquals(listOf("Tidepool Radio", "Tide Tables After Dark", "The Morning Ferry"), top.map { it.title })
        assertTrue(top.first().thumbnail.endsWith("/600x600bb.jpg"))

        val page = module.album(top.first().browseId)!!
        assertEquals("Tidepool Radio", page.album.title)
        assertEquals(2025, page.album.year)
        assertEquals("Stories from the shoreline & beyond.\n\nNew every Tuesday.", page.description)
        // the directory's picture, not the feed's 3000 pixel one
        assertTrue(page.album.thumbnail.contains("mzstatic.com"))
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates", "Low Tide"), page.songs.map { it.title })
        assertEquals("https://img.example/ep4.jpg", page.songs[0].thumbnail)
        assertEquals(page.album.thumbnail, page.songs[1].thumbnail)
        // the chart doesn't say where the feed is, so the show was looked up once, then its feed read once
        assertEquals(1, host.asked.count { "/lookup?id=1500000001" in it })
        assertEquals(1, host.asked.count { it == FakeHost.Feed })

        module.album(top.first().browseId)
        assertEquals(1, host.asked.count { it == FakeHost.Feed })
    }

    @Test
    fun theSettingsDecideHowManyEpisodesAndInWhichOrder() = runBlocking {
        val (module, _) = module()
        module.onFields(mapOf("episodes" to "100", "order" to "oldest"))
        assertEquals("Low Tide", module.album(FakeHost.ShowAlbum)!!.songs.first().title)
        module.onFields(mapOf("episodes" to "10", "order" to "newest"))
        assertEquals("Kelp Forests at Night", module.albumSongs(FakeHost.ShowAlbum).first().title)
        module.onFields(mapOf("episodes" to "all"))
        assertEquals(4, module.album(FakeHost.ShowAlbum)!!.songs.size)
        assertTrue(module.album(FakeHost.ShowAlbum, withSongs = false)!!.songs.isEmpty())
    }

    @Test
    fun anythingThatIsNotAShowIsNotAnAlbum() = runBlocking {
        val (module, host) = module()
        assertNull(module.album("MPREb_4pL8gzRtw1p"))
        assertNull(module.album("pod_"))
        assertNull(module.artist("UCxxxxxxxxxxxxxxxxxxxxxx"))
        assertTrue(host.asked.isEmpty())
    }

    @Test
    fun aPublishersPageListsTheirShows() = runBlocking {
        val (module, _) = module()
        val page = module.artist("podartist_900100")!!
        assertEquals("Harbor Audio", page.artist.title)
        assertEquals("Podcasts", page.sections.single().title)
        assertEquals(FakeHost.ShowAlbum, (page.sections.single().items.single() as AlbumItem).browseId)
    }

    // ---- playing ----

    @Test
    fun anEpisodePlaysFromItsOwnLink() = runBlocking {
        val (module, _) = module()
        module.album(FakeHost.ShowAlbum)
        val stream = module.resolveAudioStream(kelp)!!
        assertEquals("https://cdn.example/tidepool/4.mp3?source=feed", stream.streamUrl)
        assertEquals("audio/mpeg", stream.mimeType)
        assertEquals(3723, stream.durationSec)
        assertEquals("Kelp Forests at Night", stream.title)
        assertEquals("Tidepool Radio", stream.author)
    }

    @Test
    fun anEpisodeStillPlaysAfterARestart() = runBlocking {
        val saved = HashMap<String, String>()
        val (first, _) = module(FakeHost.withDirectory(saved))
        first.album(FakeHost.ShowAlbum)

        // a new module with nothing in memory, only what mochy kept for it
        val (second, host) = module(FakeHost.withDirectory(saved))
        val stream = second.resolveAudioStream(lowTide)!!
        assertEquals("https://cdn.example/tidepool/1.mp3?from=mochy", stream.streamUrl)
        assertEquals("Tidepool Radio", stream.author)
        assertTrue(host.asked.contains(FakeHost.Feed))
    }

    @Test
    fun anEpisodeFoundBySearchPlaysWithoutReadingTheFeed() = runBlocking {
        val (module, host) = module()
        module.searchSummary("kelp")
        val stream = module.resolveAudioStream(kelp)!!
        assertEquals("https://cdn.example/tidepool/4.mp3?source=search", stream.streamUrl)
        assertFalse(host.asked.contains(FakeHost.Feed))
    }

    @Test
    fun anEpisodeOnlyTheDirectoryKnowsStillPlaysAfterARestart() = runBlocking {
        val saved = HashMap<String, String>()
        val (first, _) = module(FakeHost.withDirectory(saved))
        val bonus = (first.search("bonus", SearchFilter.FILTER_SONG).items[1] as SongItem).id

        val (second, _) = module(FakeHost.withDirectory(saved))
        assertEquals("https://cdn.example/tidepool/bonus.m4a?from=mochy", second.resolveAudioStream(bonus)!!.streamUrl)
    }

    @Test
    fun aSongFromAnotherCatalogIsPassedOnWithoutARequest() = runBlocking {
        val (module, host) = module()
        module.album(FakeHost.ShowAlbum)
        val before = host.asked.size
        val result = module.resolve(TrackQuery("Espresso", listOf("Sabrina Carpenter"), videoId = "eVli-tstM5E"), emptyMap())
        assertTrue(result is ResolveResult.NotFound)
        assertTrue(module.resolve(TrackQuery("A local file", listOf("Someone")), emptyMap()) is ResolveResult.NotFound)
        assertNull(module.resolveAudioStream("eVli-tstM5E"))
        assertEquals(before, host.asked.size)
    }

    @Test
    fun aSavedEpisodePlaysAsASourceWhileAnotherCatalogIsActive() = runBlocking {
        val (module, _) = module()
        module.album(FakeHost.ShowAlbum)
        val steps = ArrayList<DiagnosticStep>()
        val result = module.diagnose(TrackQuery("Low Tide", listOf("Tidepool Radio"), videoId = lowTide), emptyMap()) { steps += it }
        val stream = (result as ResolveResult.Found).stream
        assertEquals("https://cdn.example/tidepool/1.mp3", stream.url)
        assertEquals(StreamFormat.Progressive, stream.format)
        assertEquals("MP3", stream.codec)
        assertEquals(1f, stream.matched.confidence)
        assertEquals(true, steps.last().ok)
    }

    @Test
    fun whatPlaysNextIsWhatCameOutNext() = runBlocking {
        val (module, _) = module()
        module.album(FakeHost.ShowAlbum)
        val next = module.next(WatchEndpoint(videoId = lowTide))!!
        assertEquals(listOf("Low Tide", "Barnacles & Other Roommates", "The Limpet's Commute", "Kelp Forests at Night"), next.items.map { it.title })
        assertEquals(0, next.currentIndex)
        assertEquals("Tidepool Radio", next.title)
        assertEquals(WatchEndpoint(videoId = lowTide), next.endpoint)
        // in the player the line under the title is the day, the show's name is the album next to it
        assertEquals(listOf("13 May 2025"), next.items.first().artists.map { it.name })
        assertEquals("Tidepool Radio", next.items.first().album!!.name)
        // nothing came out after the newest episode and no other show is followed, so it goes on with the older ones
        assertEquals(
            listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates", "Low Tide"),
            module.next(WatchEndpoint(videoId = kelp))!!.items.map { it.title },
        )
        assertNull(module.next(WatchEndpoint(videoId = "eVli-tstM5E")))
        assertEquals(4, module.next(WatchEndpoint(playlistId = FakeHost.ShowAlbum))!!.items.size)
    }

    @Test
    fun anEpisodesNotesAreItsInfo() = runBlocking {
        val (module, _) = module()
        module.album(FakeHost.ShowAlbum)
        val info = module.mediaInfo(kelp)!!
        assertEquals("Tidepool Radio", info.author)
        assertEquals("We dive after dark.\nBring a torch – and a friend.", info.description)
        assertEquals("2025-06-03", info.uploadDate)
        assertEquals(listOf("Kelp Forests at Night"), module.queue(listOf(kelp, "eVli-tstM5E")).map { it.title })
    }

    // ---- feeds that misbehave ----

    @Test
    fun aFeedTooBigForMochyIsReadFromItsFirstPart() = runBlocking {
        val host = FakeHost.withDirectory()
        val whole = String(FakeHost.resource("feed_tidepool.xml"), Charsets.UTF_8)
        host.routes.add(0, { r: com.mochyy.mochymusic.module.HttpRequest -> r.url == FakeHost.Feed } to { r ->
            if (r.headers["Range"] == null) throw IOException("response too big")
            HttpResponse(206, whole.substring(0, whole.indexOf("<title>Low Tide</title>")).toByteArray())
        })
        val (module, _) = module(host)
        assertEquals(3, module.album(FakeHost.ShowAlbum)!!.songs.size)
    }

    @Test
    fun aShowWhoseFeedIsGoneStillListsWhatTheDirectoryHas() = runBlocking {
        val host = FakeHost.withDirectory()
        host.routes.add(0, { r: com.mochyy.mochymusic.module.HttpRequest -> r.url == FakeHost.Feed } to { _ -> HttpResponse(410, ByteArray(0)) })
        val (module, _) = module(host)
        val page = module.album(FakeHost.ShowAlbum)!!
        assertEquals("Tidepool Radio", page.album.title)
        assertEquals(listOf("Kelp Forests at Night", "Only the directory calls it this"), page.songs.map { it.title })
        assertEquals(kelp, page.songs.first().id)
    }

    @Test
    fun aDirectoryThatDoesNotAnswerGivesEmptyPagesNotErrors() = runBlocking {
        val host = FakeHost()
        host.on("itunes.apple.com") { throw IOException("no network") }
        val (module, _) = module(host)
        // one row that says why, rather than a bare "no results" that looks like the show doesn't exist
        val why = module.searchSummary("tidepool").summaries.single().items.single() as AlbumItem
        assertEquals("Podcast search isn't answering right now", why.title)
        assertEquals("Podcast search isn't answering right now", module.search("tidepool", 20).albums.single().name)
        assertTrue(module.home().sections.isEmpty())
        assertNull(module.album(FakeHost.ShowAlbum))
        assertTrue(host.logs.isNotEmpty())
    }

    @Test
    fun offlineNothingIsAsked() = runBlocking {
        val (module, host) = module()
        module.configureSession(CatalogSessionConfig(offline = true))
        assertTrue(module.home().sections.isEmpty())
        assertNull(module.album(FakeHost.ShowAlbum))
        assertTrue(host.asked.isEmpty())
    }

    // ---- what mochy shows of an episode, and where a tap on it leads ----

    @Test
    fun aShowsOwnListSaysWhenEachEpisodeCameOut() = runBlocking {
        val (module, _) = module()
        val page = module.album(FakeHost.ShowAlbum)!!
        assertEquals(listOf("3 Jun 2025"), page.songs.first().artists.map { it.name })
        assertEquals("Tidepool Radio", page.songs.first().album!!.name)
        // two episodes of one show never share a day's id, or mochy would give both the same name
        assertEquals(page.songs.size, page.songs.map { it.artists.single().id }.distinct().size)
        assertFalse(page.description.isNullOrBlank())
        // the shows listed with it are other ones from the chart of its genre
        assertTrue(page.releasesForYou.isNotEmpty())
        assertTrue(page.releasesForYou.none { it.browseId == FakeHost.ShowAlbum })

        // with dates turned off the line is the show's name again
        module.onFields(mapOf("days" to "false"))
        assertEquals(listOf("Tidepool Radio"), module.album(FakeHost.ShowAlbum)!!.songs.first().artists.map { it.name })
    }

    @Test
    fun aShowWithNothingToSayAboutItselfStillHasALine() = runBlocking {
        val host = FakeHost()
        host.on("https://bare.example/feed.xml") {
            HttpResponse(
                200,
                """<rss version="2.0"><channel><title>Bare</title><item><title>One</title><guid>1</guid>
                   <enclosure url="http://cdn.example/one.mp3" type="audio/mpeg"/></item></channel></rss>""".toByteArray(),
            )
        }
        val (module, _) = module(host)
        // the feed was given with plain http, which mochy doesn't open: it's asked for over https
        assertEquals(ItemsAdded.Added(listOf("Bare")), module.addLink("http://bare.example/feed.xml"))
        assertEquals("https://bare.example/feed.xml", host.asked.first())
        val page = module.album("pod_" + module.items.single().id)!!
        assertEquals("Podcast", page.description)
        // and so is the episode itself
        assertEquals("https://cdn.example/one.mp3?from=mochy", module.resolveAudioStream(page.songs.single().id)!!.streamUrl)
    }

    @Test
    fun tappingTheLineUnderAnEpisodeOpensItsShow() = runBlocking {
        val (module, _) = module()
        val song = module.album(FakeHost.ShowAlbum)!!.songs.first()
        val day = song.artists.single().id!!
        val page = module.artist(day)!!
        assertEquals("Tidepool Radio", page.artist.title)
        assertEquals(day, page.artist.id)
        assertEquals(listOf("Latest episodes", "Podcasts"), page.sections.map { it.title })
        assertEquals(song.id, page.sections[0].items.first().id)
        assertEquals(FakeHost.ShowAlbum, (page.sections[1].items.first() as AlbumItem).browseId)
        assertEquals(false, page.subscribed)

        // following from that page follows the show
        val channel = module.channelId(day)!!
        assertEquals("podshow_i1500000001", channel)
        assertTrue(module.subscribeChannel(channel, true))
        assertEquals(listOf("Tidepool Radio"), module.items.map { it.name })
        assertEquals(true, module.artist(channel)!!.subscribed)
        assertTrue(module.subscribeChannel(channel, false))
        assertTrue(module.items.isEmpty())
        assertFalse(module.subscribeChannel("podartist_900100", true))
    }

    @Test
    fun whatIsRelatedToAnEpisodeIsMoreOfItsShow() = runBlocking {
        val (module, _) = module()
        module.album(FakeHost.ShowAlbum)
        val next = module.next(WatchEndpoint(videoId = kelp))!!
        val related = module.related(next.relatedEndpoint!!)!!
        assertEquals(3, related.songs.size)
        assertTrue(related.songs.none { it.id == kelp })
        assertEquals("Tidepool Radio", related.songs.first().artists.first().name)
        assertTrue(related.albums.isNotEmpty())
        assertNull(module.related(com.mochyy.mochymusic.module.catalog.BrowseEndpoint("MPREb_whatever")))
    }

    @Test
    fun theWordsFollowMochysLanguage() = runBlocking {
        val (module, _) = module()
        module.configureSession(CatalogSessionConfig(locale = CatalogLocale("DE", "de")))
        val home = module.home()
        assertEquals("Top-Podcasts", home.sections.first().title)
        assertEquals("Nachrichten", home.sections[1].title)
        assertEquals("Folgen", module.searchSummary("tidepool").summaries.last().title)
    }

    // ---- home ----

    @Test
    fun homeIsChartsAndGenres() = runBlocking {
        val (module, host) = module()
        val home = module.home()
        assertEquals(listOf("Top shows", "News", "Comedy", "True Crime", "Technology", "Society & Culture"), home.sections.take(6).map { it.title })
        assertTrue(home.sections.all { section -> section.items.all { it is AlbumItem } })
        // a chart of one show comes in another shape
        assertEquals(listOf("The Morning Ferry"), home.sections[1].items.map { it.title })
        assertEquals("podgenre_1489", home.sections[1].endpoint!!.browseId)
        // mochy never draws chips, so none are sent
        assertNull(home.chips)

        val asked = host.asked.size
        module.home()
        assertEquals(asked, host.asked.size)
        assertTrue(module.home(continuation = "more").sections.isEmpty())
    }

    @Test
    fun homeStartsWithWhatIsNewInYourShows() = runBlocking {
        val (module, _) = module()
        module.addLink("tidepool")
        var time = Text.dateMillis("Thu, 05 Jun 2025 09:00:00 GMT")!!
        module.now = { time }
        val home = module.home()
        assertEquals(listOf("New episodes", "Your shows", "Top shows"), home.sections.take(3).map { it.title })
        // up to three of a show's episodes from the last month, newest first
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates"), home.sections[0].items.map { it.title })
        assertEquals(listOf("Tidepool Radio", "3 Jun"), (home.sections[0].items.first() as SongItem).artists.map { it.name })
        assertTrue(home.sections[1].isSpeedDial)
        // the genre of a show you follow gets its shelf before the usual ones
        assertEquals("Science", home.sections[3].title)

        // after a quiet year the row still says where the show stands, with enough episodes that mochy shows it
        time += 400L * 24 * 3600 * 1000
        module.trimMemory()
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates"), module.home().sections[0].items.map { it.title })
    }

    @Test
    fun newEpisodesAreAPlaylistThatCanBeSavedToTheLibrary() = runBlocking {
        val (module, _) = module()
        module.now = { Text.dateMillis("Thu, 05 Jun 2025 09:00:00 GMT")!! }
        // nothing followed, nothing to list, and no tile for it
        assertTrue(module.playlist("podnew")!!.songs.isEmpty())
        assertTrue(module.search("tide", SearchFilter.FILTER_COMMUNITY_PLAYLIST).items.none { it is PlaylistItem })

        module.addLink("tidepool")
        val page = module.playlist("podnew")!!
        assertEquals("Podcasts: New episodes", page.playlist.title)
        assertEquals(4, page.songs.size)
        assertEquals("Kelp Forests at Night", page.songs.first().title)
        // mochy only keeps a saved playlist up to date when it came whole
        assertNull(page.continuation)
        assertNull(page.songsContinuation)
        assertFalse(page.playlist.isEditable)

        // it's the first tile among your shows on Home, and under the Playlist chip in search
        val yours = module.home().sections.first { it.isSpeedDial }.items
        assertEquals("podnew", yours.first().id)
        assertTrue(yours[1] is AlbumItem)
        assertEquals("podnew", module.search("anything", SearchFilter.FILTER_COMMUNITY_PLAYLIST).items.first().id)
        assertEquals(4, module.next(WatchEndpoint(playlistId = "podnew"))!!.items.size)
        assertNull(module.playlist("PLsomethingElse"))
    }

    @Test
    fun aGenreOpensItsChart() = runBlocking {
        val (module, host) = module()
        val browsed = module.browse("podgenre_1303", null)
        assertTrue(host.asked.any { it.endsWith("/us/rss/toppodcasts/limit=50/genre=1303/explicit=true/json") })
        assertEquals("Comedy", browsed.title)
        assertEquals(3, browsed.items.single().items.size)
        assertTrue(module.browse("FEmusic_moods_and_genres_category", null).items.isEmpty())
        assertEquals(AppleDirectory.Genres.size, module.moodAndGenres().single().items.size)
        assertEquals(3, module.explore().newReleaseAlbums.size)
        // mochy would turn a chart into a row of publishers' names called "All-time hits"
        assertTrue(module.charts().sections.isEmpty())
    }

    @Test
    fun whenTheOldChartIsQuietTheNewOneFillsIn() = runBlocking {
        val host = FakeHost().apply {
            on("/rss/toppodcasts/") { HttpResponse(200, "{\"feed\":{}}".toByteArray()) }
            on("rss.marketingtools.apple.com/api/v2/us/podcasts/top/") {
                HttpResponse(
                    200,
                    ("{\"feed\":{\"results\":[{\"id\":\"1500000001\",\"name\":\"Tidepool Radio\",\"artistName\":\"Harbor Audio\"," +
                        "\"artworkUrl100\":\"https://is1-ssl.mzstatic.com/image/thumb/a/100x100bb.png\"," +
                        "\"url\":\"https://podcasts.apple.com/us/podcast/tidepool-radio/id1500000001\"," +
                        "\"genres\":[{\"genreId\":\"1533\",\"name\":\"Science\"}]}]}}").toByteArray(),
                )
            }
        }
        val (module, _) = module(host)
        val chart = module.newReleaseAlbums()
        assertEquals(listOf("Tidepool Radio"), chart.map { it.title })
        assertEquals(FakeHost.ShowAlbum, chart.single().browseId)
        assertTrue(chart.single().thumbnail.endsWith("/600x600bb.jpg"))
    }

    @Test
    fun theCountryComesFromMochyUnlessOneIsPicked() = runBlocking {
        val (module, host) = module()
        module.configureSession(CatalogSessionConfig(locale = CatalogLocale("DE", "de")))
        module.newReleaseAlbums()
        assertTrue(host.asked.last().contains("/de/rss/toppodcasts/"))
        module.onFields(mapOf("country" to "jp"))
        module.newReleaseAlbums()
        assertTrue(host.asked.last().contains("/jp/rss/toppodcasts/"))
        module.searchSummary("tidepool")
        assertTrue(host.asked.takeLast(2).all { "country=jp" in it })
        // something that isn't a country never ends up in a link
        module.onFields(mapOf("country" to "../../x"))
        module.newReleaseAlbums()
        assertTrue(host.asked.last().contains("/de/rss/toppodcasts/"))
    }

    @Test
    fun whatYouPlayIsTheServicesHistoryForHome() = runBlocking {
        val saved = HashMap<String, String>()
        val (module, _) = module(FakeHost.withDirectory(saved))
        assertTrue(module.listeningHistory(16).isEmpty())
        val found = module.search("tidepool radio", 25).tracks
        // mochy plays two episodes by their titles, the way it does next to the music catalog
        for (t in listOf(found[2], found[0])) {
            val r = module.resolve(TrackQuery(t.title, mochyArtists(t.artist), t.album, t.durationMs), emptyMap())
            assertTrue(r is ResolveResult.Found)
        }
        // a song that isn't an episode isn't written down
        module.resolve(TrackQuery("Bohemian Rhapsody", listOf("Queen"), "A Night at the Opera", 354_000), emptyMap())
        val history = module.listeningHistory(16)
        assertEquals(listOf(found[0].title, found[2].title), history.map { it.track.title })
        assertEquals("Tidepool Radio", history.first().track.artist.substringBefore(" · "))
        assertNotNull(history.first().playedAtMs)
        // it's kept over a restart, and what home asks next for it is the rest of the show
        val (again, _) = module(FakeHost.withDirectory(saved))
        val later = again.listeningHistory(16)
        assertEquals(history.map { it.track.id }, later.map { it.track.id })
        assertTrue(again.recommendations(listOfNotNull(later.first().track.id), emptyList(), 14).isNotEmpty())
    }

    @Test
    fun homesDailyPicksWithNoSeedAreTheNewestOfTheShowsFollowed() = runBlocking {
        val (module, _) = module()
        assertTrue(module.recommendations(emptyList(), emptyList(), 12).isEmpty())
        module.addLink("https://podcasts.apple.com/us/podcast/tidepool-radio/id1500000001")
        assertEquals(listOf("Kelp Forests at Night"), module.recommendations(emptyList(), emptyList(), 12).map { it.title })
    }

    // ---- shows you follow ----

    @Test
    fun followingAShowByItsApplePodcastsLink() = runBlocking {
        val saved = HashMap<String, String>()
        val (module, _) = module(FakeHost.withDirectory(saved))
        val added = module.addLink("https://podcasts.apple.com/us/podcast/tidepool-radio/id1500000001")
        assertEquals(ItemsAdded.Added(listOf("Tidepool Radio")), added)
        val item = module.items.single()
        assertEquals("i1500000001", item.id)
        assertEquals("Harbor Audio", item.detail)
        assertNotNull(item.icon)

        val home = module.home()
        assertEquals(listOf("New episodes", "Your shows", "Top shows"), home.sections.take(3).map { it.title })
        assertEquals("Kelp Forests at Night", home.sections[0].items.first().title)

        // it's still followed after a restart, and gone once removed
        val (again, _) = module(FakeHost.withDirectory(saved))
        assertEquals(listOf("Tidepool Radio"), again.items.map { it.name })
        again.removeItem("i1500000001")
        assertTrue(again.items.isEmpty())
        assertTrue(module(FakeHost.withDirectory(saved)).first.items.isEmpty())
    }

    @Test
    fun followingAShowByItsFeedLink() = runBlocking {
        val (module, _) = module()
        assertEquals(ItemsAdded.Added(listOf("Tidepool Radio")), module.addLink("feeds.example/tidepool.xml"))
        val item = module.items.single()
        assertTrue(item.id.startsWith("u"))
        val page = module.album("pod_" + item.id)!!
        assertEquals(4, page.songs.size)
        assertEquals("https://img.example/tidepool-3000.jpg", page.album.thumbnail)
        // the same link again doesn't follow it twice
        module.addLink("https://feeds.example/tidepool.xml")
        assertEquals(1, module.items.size)
        assertNotNull(module.resolveAudioStream(page.songs.last().id))
    }

    @Test
    fun savingAShowFromItsPageFollowsIt() = runBlocking {
        val saved = HashMap<String, String>()
        val (module, _) = module(FakeHost.withDirectory(saved))
        module.searchSummary("tidepool")
        assertTrue(module.likePlaylist(FakeHost.ShowAlbum, true))
        assertEquals(listOf("Tidepool Radio"), module.items.map { it.name })
        assertEquals("New episodes", module.home().sections.first().title)

        // after a restart nothing is remembered but the id, and saving still works
        val (again, _) = module(FakeHost.withDirectory(HashMap()))
        assertTrue(again.likePlaylist(FakeHost.ShowAlbum, true))
        assertEquals(listOf("Tidepool Radio"), again.items.map { it.name })

        assertTrue(module.likePlaylist(FakeHost.ShowAlbum, false))
        assertTrue(module.items.isEmpty())
        assertTrue(module(FakeHost.withDirectory(saved)).first.items.isEmpty())
        // an album of some other catalog isn't ours to follow
        assertFalse(module.likePlaylist("MPREb_something", true))
    }

    @Test
    fun followingAShowByTypingItsName() = runBlocking {
        val (module, host) = module()
        // the show called exactly that wins over the one the directory lists first
        assertEquals(ItemsAdded.Added(listOf("Tide Tables After Dark")), module.addLink("tide tables after dark"))
        assertEquals(ItemsAdded.Added(listOf("Tidepool Radio")), module.addLink("tidepool"))
        assertEquals(2, module.items.size)

        val nothing = FakeHost()
        nothing.on("/search?") { HttpResponse(200, """{"resultCount":0,"results":[]}""".toByteArray()) }
        assertEquals(ItemsAdded.Problem(ItemProblem.NothingFound), module(nothing).first.addLink("no such show anywhere"))
        assertTrue(host.asked.none { "no such show" in it })
    }

    @Test
    fun aLinkThatIsNotAShowSaysWhy() = runBlocking {
        val host = FakeHost.withDirectory()
        host.on("https://page.example/") { HttpResponse(200, "<html><body>hello</body></html>".toByteArray()) }
        val (module, _) = module(host)
        assertEquals(ItemsAdded.Problem(ItemProblem.NotALink), module.addLink("   "))
        assertEquals(ItemsAdded.Problem(ItemProblem.Unreachable), module.addLink("https://gone.example/feed.xml"))
        assertEquals(ItemsAdded.Problem(ItemProblem.NothingFound), module.addLink("https://page.example/"))
        assertEquals(ItemsAdded.Problem(ItemProblem.NothingFound), module.addLink("https://podcasts.apple.com/us/podcast/x/id42424242"))
        assertTrue(module.items.isEmpty())
    }

    @Test
    fun movingInFromAnotherAppWithAnOpmlFile() = runBlocking {
        val (module, _) = module()
        val opml = FakeHost.resource("followed.opml")
        assertEquals(ItemsAdded.Added(listOf("Tidepool Radio", "The Morning Ferry")), module.addZip("shows.opml", opml))
        assertEquals(2, module.items.size)
        assertNull(module.items.first().icon)

        // opening a show fills in what the opml file didn't say
        module.album("pod_" + module.items.first().id)
        assertEquals("https://img.example/tidepool-3000.jpg", module.items.first().icon)
        assertEquals("Harbor Audio", module.items.first().detail)

        val zipped = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("export/readme.txt")); zip.write("hi".toByteArray()); zip.closeEntry()
                zip.putNextEntry(ZipEntry("export/podcasts.opml")); zip.write(opml); zip.closeEntry()
            }
        }.toByteArray()
        val (fresh, _) = module()
        assertEquals(2, (fresh.addZip("export.zip", zipped) as ItemsAdded.Added).names.size)
        assertEquals(ItemsAdded.Problem(ItemProblem.NotAZip), fresh.addZip("notes.txt", "just some words".toByteArray()))
    }

    // ---- next to the music catalog: the Podcasts chip in search, shelves on Home ----

    @Test
    fun theServiceSearchGivesEpisodesAsSongsAndShowsAsAlbums() = runBlocking {
        val (module, _) = module()
        val found = module.search("tidepool", 20)
        assertEquals(listOf("Tidepool Radio", "Tide Tables After Dark"), found.albums.map { it.name })
        assertEquals("Harbor Audio", found.albums.first().artist)
        assertEquals("i1500000001", found.albums.first().id)
        val episode = found.tracks.first()
        assertEquals("Kelp Forests at Night", episode.title)
        // the line under it: its show and the day it came out
        assertEquals("Tidepool Radio", episode.artist.substringBefore(" · "))
        assertTrue(episode.artist, episode.artist.endsWith("Jun 2025"))
        // no album: mochy would offer "View album" for it, which opens its own album page, blank for a show
        assertNull(episode.album)
        assertEquals(3_723_000L, episode.durationMs)
        // no show is called just "tidepool", so there's no big card on top
        assertTrue(found.artists.isEmpty())
        // the shows named with the word lead with their newest episode, then come the episodes search found
        assertEquals("Kelp Forests at Night", found.tracks.first().title)
        // the best matching show brings its three newest, so they're there without tapping the show
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates"), found.tracks.take(3).map { it.title })
        assertTrue(found.tracks.size > 3)
        assertTrue(module.search("  ", 20).tracks.isEmpty())
    }

    @Test
    fun aShowsRowSaysWhetherItIsFollowed() = runBlocking {
        val (module, _) = module()
        // mochy shows "publisher · year" under a show: in the year's place goes its topic, or that it's followed
        val before = module.search("tidepool", 20).albums.first()
        assertTrue(before.releaseYear == null || !before.releaseYear!!.contains("Following"))
        assertTrue(module.subscribeChannel("podshow_i1500000001", true))
        val after = module.search("tidepool", 20).albums
        assertEquals("✓ Following", after.first().releaseYear)
        assertTrue(after.drop(1).none { it.releaseYear == "✓ Following" })
        // a tap searches name and publisher only, so the mark doesn't change where it lands
        assertEquals("Tidepool Radio", module.search("${after.first().name} ${after.first().artist}", 20).artists.first().name)
    }

    @Test
    fun aShowSearchedByItsNameComesOnTopWithItsNewestEpisodes() = runBlocking {
        val (module, _) = module()
        val found = module.search("tidepool radio", 20)
        assertEquals("Tidepool Radio", found.artists.first().name)
        assertEquals("i1500000001", found.artists.first().id)
        // the feed's own newest episodes come first, then whatever else search found
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates", "Low Tide"), found.tracks.take(4).map { it.title })
        // tapping a show in the list searches its name and publisher: that lands on the show too
        assertEquals("Tidepool Radio", module.search("Tidepool Radio Harbor Audio", 20).artists.first().name)
    }

    @Test
    fun aShowsNameGivesItsWholeListLikeItsOwnPage() = runBlocking {
        val (module, _) = module()
        module.onFields(mapOf("order" to "oldest"))
        val found = module.search("Tidepool Radio Harbor Audio", 25)
        // every episode, in the order the settings ask for, before anything else search found
        assertEquals(listOf("Low Tide", "Barnacles & Other Roommates", "The Limpet's Commute", "Kelp Forests at Night"), found.tracks.take(4).map { it.title })
        // the show itself comes first among the shows
        assertEquals("Tidepool Radio", found.albums.first().name)
        assertTrue(found.tracks.none { it.album != null })
    }

    @Test
    fun anEpisodePlaysByItsShowAloneWithNoAlbum() = runBlocking {
        val (module, _) = module()
        val episode = module.search("tidepool radio", 25).tracks.first { it.title == "Low Tide" }
        // what mochy hands back for it now: title, the show as artist, nothing as album
        val found = module.resolve(TrackQuery(episode.title, mochyArtists(episode.artist), null, episode.durationMs), emptyMap())
        assertEquals("https://cdn.example/tidepool/1.mp3", (found as ResolveResult.Found).stream.url)
    }

    @Test
    fun genresFillTheGridOnTheSearchPage() = runBlocking {
        val (module, host) = module()
        val genres = module.categories().filter { it.subtitle == "Podcast genres" }
        assertEquals(AppleDirectory.Genres.size, genres.size)
        val comedy = genres.first { it.title == "Comedy" }
        assertEquals("Comedy", comedy.query)
        assertEquals(0xFFF5A524, comedy.colorHex)
        // the tile's pictures: shows only, from the chart, without any feed
        val tile = module.search("Comedy", 6)
        assertEquals(listOf("Tidepool Radio", "Tide Tables After Dark", "The Morning Ferry"), tile.albums.map { it.name })
        assertTrue(tile.tracks.isEmpty())
        assertTrue(host.asked.none { it == FakeHost.Feed })
        // the tapped tile: the chart, with the newest episode of the first few shows
        val page = module.search("comedy", 25)
        assertEquals("Tidepool Radio", page.albums.first().name)
        assertEquals("Kelp Forests at Night", page.tracks.first().title)
        assertEquals(1, host.asked.count { "genre=1303" in it })
        // once its chart is in, the tile has a picture of its own
        assertNotNull(module.categories().first { it.title == "Comedy" }.artworkUrl)
    }

    @Test
    fun typingAsksTheDirectoryOnlyAFewTimes() = runBlocking {
        val (module, host) = module()
        // with Podcasts first in search, mochy runs a small search for every letter typed
        val typed = "tidepool radio harbor audio"
        for (end in 1..typed.length) module.search(typed.substring(0, end), 8)
        val apple = host.asked.count { "itunes.apple.com" in it }
        assertTrue("asked apple $apple times", apple <= 6)
        // no episode searches and no feeds while typing
        assertTrue(host.asked.none { "podcastEpisode" in it || it == FakeHost.Feed })
        val last = module.search("tidepool", 8)
        assertEquals("Tidepool Radio", last.albums.first().name)
        // pressing enter then runs the full search, which reuses the show search already made
        val before = host.asked.size
        val full = module.search("tidepool", 25)
        assertEquals("Kelp Forests at Night", full.tracks.first().title)
        assertTrue(host.asked.drop(before).none { "entity=podcast&" in it })
    }

    @Test
    fun aHugeFeedIsAskedForItsFirstPartStraightAwayNextTime() = runBlocking {
        val saved = HashMap<String, String>()
        // like mochy: a whole answer over 10 MB is refused, a range is answered with its 8 MB
        val part = FakeHost.resource("feed_tidepool.xml") + ByteArray(8 * 1024 * 1024) { ' '.code.toByte() }
        fun host() = FakeHost.withDirectory(saved).apply {
            routes.add(0, { r: com.mochyy.mochymusic.module.HttpRequest -> r.url == FakeHost.Feed } to { r: com.mochyy.mochymusic.module.HttpRequest ->
                if (r.headers["Range"] == null) throw IOException("response too big")
                HttpResponse(206, part.copyOf(8 * 1024 * 1024))
            })
        }
        val album = com.mochyy.mochymusic.module.IntegrationAlbum(id = "i1500000001", name = "Tidepool Radio", artist = "Harbor Audio")
        val first = host()
        val (module, _) = module(first)
        assertEquals(4, module.albumTracks(album).size)
        assertEquals(2, first.requests.count { it.url == FakeHost.Feed })
        // after a restart, one request for the first part and no 10 MB in vain
        val again = host()
        val (later, _) = module(again)
        assertEquals(4, later.albumTracks(album).size)
        assertEquals(listOf("bytes=0-8388607"), again.requests.filter { it.url == FakeHost.Feed }.map { it.headers["Range"] })
    }

    @Test
    fun aSlowFeedDoesNotKeepSearchWaiting() = runBlocking {
        val host = FakeHost.withDirectory()
        // the show's own feed takes far longer than search is willing to wait
        host.routes.add(0, { r: com.mochyy.mochymusic.module.HttpRequest -> r.url == FakeHost.Feed } to { _: com.mochyy.mochymusic.module.HttpRequest ->
            Thread.sleep(1_500)
            HttpResponse(200, FakeHost.resource("feed_tidepool.xml"))
        })
        val (module, _) = module(host)
        module.feedWaitMs = 200
        val began = System.currentTimeMillis()
        val found = module.search("tidepool radio", 20)
        assertTrue(System.currentTimeMillis() - began < 1_400)
        // the directory's short list stands in for the feed
        assertEquals("Tidepool Radio", found.artists.first().name)
        assertEquals("Kelp Forests at Night", found.tracks.first().title)
        assertEquals("Tidepool Radio", found.tracks.first().artist.substringBefore(" · "))
        // and the feed keeps loading, so the show opens with every episode once it's in
        Thread.sleep(1_800)
        host.routes.removeAt(0)
        val asked = host.asked.count { it == FakeHost.Feed }
        assertEquals(4, module.albumTracks(com.mochyy.mochymusic.module.IntegrationAlbum(id = "i1500000001", name = "Tidepool Radio", artist = "Harbor Audio")).size)
        assertEquals(asked, host.asked.count { it == FakeHost.Feed })
    }

    @Test
    fun tappingAShowFindsItEvenWhenTheDirectoryDoesNot() = runBlocking {
        val (module, host) = module()
        module.search("tidepool", 20)
        // the directory has nothing for the show's name and publisher as one phrase
        host.routes.add(0, { r: com.mochyy.mochymusic.module.HttpRequest -> "Harbor" in r.url } to { _: com.mochyy.mochymusic.module.HttpRequest ->
            HttpResponse(200, """{"resultCount":0,"results":[]}""".toByteArray())
        })
        val found = module.search("Tidepool Radio Harbor Audio", 20)
        assertEquals("Tidepool Radio", found.artists.first().name)
        assertEquals("Kelp Forests at Night", found.tracks.first().title)
    }

    @Test
    fun anEpisodeFromTheServicePlaysByItsTitleAndShow() = runBlocking {
        val (module, _) = module()
        module.search("tidepool radio", 20)
        // all mochy hands back for a service's song: title, the artists it split off, the album and the length
        val query = TrackQuery("Low Tide", listOf("Tidepool Radio"), album = "Tidepool Radio")
        val stream = (module.resolve(query, emptyMap()) as ResolveResult.Found).stream
        assertEquals("https://cdn.example/tidepool/1.mp3", stream.url)
        assertEquals("Low Tide", stream.matched.title)
        // a show whose name mochy split at its "&" is still found by its album
        val kelpQuery = TrackQuery("Kelp Forests at Night", listOf("Tidepool", "Radio"), album = "Tidepool Radio", durationMs = 3_723_000L)
        assertEquals("https://cdn.example/tidepool/4.mp3?source=feed", (module.resolve(kelpQuery, emptyMap()) as ResolveResult.Found).stream.url)
    }

    @Test
    fun aServiceEpisodeStillPlaysAfterARestart() = runBlocking {
        val saved = HashMap<String, String>()
        val (first, _) = module(FakeHost.withDirectory(saved))
        first.search("tidepool radio", 20)
        // without the episodes written down, the show's name is enough: its feed is read again
        saved.remove("episodes")

        val (second, host) = module(FakeHost.withDirectory(saved))
        val found = second.resolve(TrackQuery("Low Tide", listOf("Tidepool Radio"), album = "Tidepool Radio"), emptyMap())
        assertEquals("https://cdn.example/tidepool/1.mp3", (found as ResolveResult.Found).stream.url)
        assertTrue(host.asked.contains(FakeHost.Feed))
    }

    @Test
    fun aServiceEpisodePlaysAfterARestartWithoutReadingTheFeedAgain() = runBlocking {
        val saved = HashMap<String, String>()
        val first = FakeHost.withDirectory(saved)
        module(first).first.search("tidepool radio", 20)

        // only what mochy kept for the module, as after it was closed and opened again
        val again = FakeHost.withDirectory(saved)
        val (second, host) = module(again)
        val found = second.resolve(TrackQuery("Low Tide", listOf("Tidepool Radio"), album = "Tidepool Radio"), emptyMap())
        assertEquals("https://cdn.example/tidepool/1.mp3", (found as ResolveResult.Found).stream.url)
        assertTrue(host.asked.isEmpty())
        // a different length means a different episode with that title: the feed decides
        val other = second.resolve(TrackQuery("Kelp Forests at Night", listOf("Tidepool Radio"), album = "Tidepool Radio", durationMs = 9_999_000L), emptyMap())
        assertTrue(other is ResolveResult.Found)
        assertTrue(host.asked.contains(FakeHost.Feed))
    }

    @Test
    fun musicIsPassedOnAtOnceEvenNextToTheService() = runBlocking {
        val (module, host) = module()
        module.search("tidepool radio", 20)
        val before = host.asked.size
        // mochy asks every source ahead of youtube about every song, so a song that isn't an episode costs nothing
        val song = TrackQuery("Espresso", listOf("Sabrina Carpenter"), album = "Short n' Sweet", durationMs = 175_000L)
        assertTrue(module.resolve(song, emptyMap()) is ResolveResult.NotFound)
        // an episode title the show doesn't have isn't played as something else
        assertTrue(module.resolve(TrackQuery("Not an episode", listOf("Tidepool Radio"), album = "Tidepool Radio"), emptyMap()) is ResolveResult.NotFound)
        assertEquals(before, host.asked.size)
    }

    @Test
    fun sharingAnEpisodeGivesItsOwnLinkAndMusicIsLeftToYouTube() = runBlocking {
        val (module, host) = module()
        module.search("tidepool radio", 20)
        val link = module.matchTrackLink("Kelp Forests at Night", listOf("Tidepool Radio"), "Tidepool Radio", 3_723_000L, null)
        assertTrue(link!!.startsWith("https://"))
        assertFalse("youtube" in link)
        val before = host.asked.size
        assertNull(module.matchTrackLink("Espresso", listOf("Sabrina Carpenter"), "Short n' Sweet", 175_000L, null))
        assertEquals(before, host.asked.size)
    }

    @Test
    fun whenAnEpisodeEndsUpNextIsWhatCameOutAfterIt() = runBlocking {
        val (module, _) = module()
        module.search("tidepool radio", 20)
        // what mochy does: a link for the song that just played, its last part as the seed, then recommendations
        val link = module.matchTrackLink("Low Tide", listOf("Tidepool Radio"), "Tidepool Radio", null, null)!!
        val seed = link.substringBefore('?').trimEnd('/').substringAfterLast('/')
        val next = module.recommendations(seedTracks = listOf(seed), limit = 20)
        assertEquals(listOf("Barnacles & Other Roommates", "The Limpet's Commute", "Kelp Forests at Night"), next.map { it.title })
        // a song that isn't an episode gets no link, so no seed and nothing from here
        assertTrue(module.recommendations(seedTracks = emptyList(), limit = 20).isEmpty())
    }

    @Test
    fun afterASongUpNextGetsNoEpisodesEvenWithShowsFollowed() = runBlocking {
        val (module, _) = module()
        var time = Text.dateMillis("Thu, 05 Jun 2025 09:00:00 GMT")!!
        module.now = { time }
        module.addLink("1500000001")
        // what mochy does when a song ends with Podcasts in up next: a link for it, and with none, recommendations without a seed
        assertNull(module.matchTrackLink("Espresso", listOf("Sabrina Carpenter"), "Short n' Sweet", 175_000L, null))
        assertTrue(module.recommendations(seedTracks = emptyList(), limit = 20).isEmpty())
        // Home's daily picks, asked on their own, still get the newest episode of each show followed
        time += 10_000
        assertEquals(listOf("Kelp Forests at Night"), module.recommendations(emptyList(), emptyList(), 12).map { it.title })
    }

    @Test
    fun homeGetsTopShowsUntilYouFollowSome() = runBlocking {
        val (module, _) = module()
        val shelves = module.personalizedShelves()
        assertEquals(listOf("Top shows"), shelves.map { it.title })
        assertEquals("Tidepool Radio", shelves.single().albums.first().name)
        val episodes = module.albumTracks(shelves.single().albums.first())
        assertEquals("Kelp Forests at Night", episodes.first().title)

        module.addLink("1500000001")
        val followed = module.personalizedShelves()
        assertEquals("New episodes", followed.first().title)
        val newest = module.playlistTracks(followed.first().playlists.single())
        // one show followed: all four of its episodes, since mochy leaves out a row of fewer than four
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates", "Low Tide"), newest.map { it.title })
        // the show you follow isn't offered to you again among the popular ones
        assertTrue(followed.drop(1).flatMap { it.albums }.none { it.id.substringAfter(':') == "i1500000001" })
    }

    @Test
    fun aShowYouListenToGetsItsNewEpisodesOnHomeWithoutFollowingIt() = runBlocking {
        val saved = HashMap<String, String>()
        val (module, _) = module(FakeHost.withDirectory(saved))
        val episode = module.search("tidepool radio", 25).tracks.first()
        assertTrue(module.resolve(TrackQuery(episode.title, mochyArtists(episode.artist), episode.album, episode.durationMs), emptyMap()) is ResolveResult.Found)

        // after a restart, with nothing followed, Home's first row is what's new in the show you listened to
        val (again, _) = module(FakeHost.withDirectory(saved))
        val shelves = again.personalizedShelves()
        assertEquals("New episodes", shelves.first().title)
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates", "Low Tide"), again.playlistTracks(shelves.first().playlists.single()).map { it.title })
        assertEquals("From shows you listen to", again.playlists(200).first { it.id == PodcastsModule.NewEpisodesPlaylist }.description)
        // it isn't followed by that, but the library lists it after the ones you follow, by name and cover even now
        val library = again.savedAlbums(200)
        assertEquals("Tidepool Radio", library.first().name)
        assertEquals("Played lately", library.first().releaseYear)
        assertNotNull(library.first().artworkUrl)
        assertTrue(again.items.isEmpty())
        assertEquals(listOf("Kelp Forests at Night"), again.recommendations(emptyList(), emptyList(), 12).map { it.title })

        again.addLink("1500000001")
        assertEquals("From shows you follow", again.playlists(200).first { it.id == PodcastsModule.NewEpisodesPlaylist }.description)
        assertEquals("✓ Following", again.savedAlbums(200).first().releaseYear)
    }

    @Test
    fun theServicePageIsAPodcastLibrary() = runBlocking {
        val (module, _) = module()
        // before anything is followed or played: popular shows to start from, and a playlist of what's new in them
        val fresh = module.savedAlbums(200)
        assertEquals(listOf("Tidepool Radio", "Tide Tables After Dark", "The Morning Ferry"), fresh.map { it.name })
        assertTrue(fresh.all { it.releaseYear!!.startsWith("Popular") })
        assertEquals(listOf(PodcastsModule.PopularPlaylist), module.playlists(200).map { it.id })
        assertEquals("Kelp Forests at Night", module.playlistTracks(module.playlists(200).single()).first().title)

        // a show's row opens with every one of its episodes
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates", "Low Tide"), module.albumTracks(fresh.first()).map { it.title })

        // playing one adds what you played
        val played = module.albumTracks(fresh.first()).last()
        assertTrue(module.resolve(TrackQuery(played.title, mochyArtists(played.artist), played.album, played.durationMs), emptyMap()) is ResolveResult.Found)
        assertEquals(listOf(PodcastsModule.NewEpisodesPlaylist, PodcastsModule.PlayedPlaylist, PodcastsModule.PopularPlaylist), module.playlists(200).map { it.id })
        assertEquals(listOf("Low Tide"), module.playlistTracks(module.playlists(200)[1]).map { it.title })

        // following puts the show first, marked
        module.addLink("1500000001")
        val shows = module.savedAlbums(200)
        assertEquals("Tidepool Radio", shows.first().name)
        assertEquals("✓ Following", shows.first().releaseYear)
        assertEquals(1, shows.count { it.id == "i1500000001" })
        assertEquals("Kelp Forests at Night", module.albumTracks(shows.first()).first().title)
        assertEquals(4, module.playlistTracks(module.playlists(200).first()).size)
    }

    @Test
    fun aShowsListFollowsTheSettings() = runBlocking {
        val (module, _) = module()
        val show = com.mochyy.mochymusic.module.IntegrationAlbum(id = "i1500000001", name = "Tidepool Radio", artist = "Harbor Audio")
        module.onFields(mapOf("episodes" to "50", "order" to "oldest"))
        assertEquals(listOf("Low Tide", "Barnacles & Other Roommates", "The Limpet's Commute", "Kelp Forests at Night"), module.albumTracks(show).map { it.title })
        // home's row of popular shows takes the newest of each whatever the order
        val home = module.personalizedShelves().single { it.id == "top" }
        assertEquals("Kelp Forests at Night", module.albumTracks(home.albums.first()).first().title)
        assertEquals(3, module.albumTracks(home.albums.first()).size)
    }

    @Test
    fun aRadioFromAShowPlaysItsNewestAndFromAnEpisodeWhatCameNext() = runBlocking {
        val (module, _) = module()
        module.search("tidepool radio", 20)
        val fromShow = module.recommendations(seedArtists = listOf("i1500000001"), limit = 3)
        assertEquals(listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates"), fromShow.map { it.title })
        val fromEpisode = module.recommendations(seedTracks = listOf(lowTide), limit = 10)
        assertEquals(listOf("Barnacles & Other Roommates", "The Limpet's Commute", "Kelp Forests at Night"), fromEpisode.map { it.title })
    }

    @Test
    fun anEpisodeSaysItsShowAndDayAndStillPlaysAfterARestart() = runBlocking {
        val saved = HashMap<String, String>()
        val (module, _) = module(FakeHost.withDirectory(saved))
        val show = com.mochyy.mochymusic.module.IntegrationAlbum(id = "i1500000001", name = "Tidepool Radio", artist = "Harbor Audio")
        val list = module.albumTracks(show)
        assertEquals(4, list.size)
        assertTrue(list.map { it.artist }.toString(), list.all { it.artist.startsWith("Tidepool Radio · ") })
        assertTrue(list.last().artist.endsWith("2025"))
        // mochy cuts the line at "&" and "," only: the day stays on the show's name, and the episode still plays
        val episode = list[1]
        val (again, _) = module(FakeHost.withDirectory(saved))
        val found = again.resolve(TrackQuery(episode.title, mochyArtists(episode.artist), null, episode.durationMs), emptyMap())
        assertTrue(found.toString(), found is ResolveResult.Found)
        assertEquals(episode.title, (found as ResolveResult.Found).stream.matched?.title)
        // with the day turned off it's the show alone
        module.onFields(mapOf("days" to "false"))
        assertEquals("Tidepool Radio", module.albumTracks(show).first().artist)
    }

    @Test
    fun aShowIsFollowedAndLetGoFromItsPageInSearch() = runBlocking {
        val (module, host) = module()
        val page = module.search("tidepool radio", 25)
        // under the show's episodes mochy lists the "artists": the show, and the row that follows it
        assertEquals(listOf("Tidepool Radio", "＋ Follow Tidepool Radio"), page.artists.map { it.name })
        assertEquals("Tap to follow · new episodes on Home", page.artists[1].genres.single())
        assertEquals(2, page.artists.map { it.id }.distinct().size)
        // while typing or for a picture mochy runs small searches: those never follow anything
        module.search(page.artists[1].name, 6)
        assertTrue(module.items.isEmpty())
        // a tap on the row searches its name, which follows the show and shows its page again
        val followed = module.search(page.artists[1].name, 25)
        assertEquals(listOf("Tidepool Radio"), module.items.map { it.name })
        assertEquals("✕ Unfollow Tidepool Radio", followed.artists.single().name)
        assertEquals("✓ Following · tap to unfollow", followed.artists.single().genres.single())
        assertEquals("✓ Following", followed.albums.single().releaseYear)
        assertEquals(4, followed.tracks.size)
        // doing it twice changes nothing
        module.search(page.artists[1].name, 25)
        assertEquals(1, module.items.size)
        // the show's page now offers to let go of it, and that works the same way
        val again = module.search("tidepool radio", 25)
        assertEquals("✕ Unfollow Tidepool Radio", again.artists[1].name)
        val gone = module.search(again.artists[1].name, 25)
        assertTrue(module.items.isEmpty())
        assertEquals("＋ Follow Tidepool Radio", gone.artists.single().name)
        // typed words are a search like any other: only the row's own mark is a command
        val before = host.asked.size
        module.search("follow tidepool radio", 25)
        assertTrue(module.items.isEmpty())
        assertTrue(host.asked.size > before)
        // the radio button on the row plays the show
        assertEquals(3, module.recommendations(seedArtists = listOf(again.artists[1].id), limit = 3).size)
    }

    @Test
    fun theSearchPageOpensOnYourShowsAndLists() = runBlocking {
        val saved = HashMap<String, String>()
        val (module, _) = module(FakeHost.withDirectory(saved))
        // someone new: only what's popular, and the genres
        assertEquals(listOf("Popular now"), module.categories().filter { it.subtitle == "Listen now" }.map { it.title })
        assertTrue(module.categories().none { it.subtitle == "Your shows" })
        module.addLink("1500000001")
        val tiles = module.categories()
        assertEquals(listOf("Listen now", "Your shows", "Podcast genres"), tiles.map { it.subtitle }.distinct())
        assertEquals(listOf("New episodes", "Popular now"), tiles.filter { it.subtitle == "Listen now" }.map { it.title })
        val show = tiles.single { it.subtitle == "Your shows" }
        assertEquals("Tidepool Radio", show.title)
        assertNotNull(show.artworkUrl)
        // a show's tile searches its name: its page, with every episode, after a restart too
        val (again, _) = module(FakeHost.withDirectory(saved))
        val page = again.search(show.query!!, 25)
        assertEquals("Tidepool Radio", page.artists.first().name)
        assertTrue(page.tracks.take(4).all { it.artist.startsWith("Tidepool Radio") })
        // a list's tile searches its name: the list
        val new = again.search("New episodes", 25)
        assertEquals("Kelp Forests at Night", new.tracks.first().title)
        assertEquals(listOf("Tidepool Radio"), new.albums.map { it.name })
        assertTrue(again.search("Neue Folgen", 25).tracks.isNotEmpty())
        val popular = again.search("Popular now", 25)
        assertEquals(3, popular.albums.size)
        assertTrue(popular.tracks.isNotEmpty())
        // once something was played there's a tile for that too
        val episode = new.tracks.first()
        again.resolve(TrackQuery(episode.title, mochyArtists(episode.artist), null, episode.durationMs), emptyMap())
        assertEquals(listOf("New episodes", "Recently played", "Popular now"), again.categories().filter { it.subtitle == "Listen now" }.map { it.title })
        assertEquals(listOf(episode.title), again.search("Recently played", 25).tracks.map { it.title })
    }

    @Test
    fun noRowOfASearchSharesItsIdWithAnother() = runBlocking {
        val (module, _) = module()
        for (query in listOf("tidepool", "tidepool radio", "Comedy", "Popular now", "Tidepool Radio Harbor Audio")) {
            val found = module.search(query, 25)
            assertEquals(query, found.tracks.size, found.tracks.map { it.id }.distinct().size)
            assertEquals(query, found.albums.size, found.albums.map { it.id }.distinct().size)
            assertEquals(query, found.artists.size, found.artists.map { it.id }.distinct().size)
        }
    }

    @Test
    fun theAboutSheetSaysWhatTheEpisodeAndTheShowAre() = runBlocking {
        val saved = HashMap<String, String>()
        val (module, _) = module(FakeHost.withDirectory(saved))
        val show = com.mochyy.mochymusic.module.IntegrationAlbum(id = "i1500000001", name = "Tidepool Radio", artist = "Harbor Audio")
        val episode = module.albumTracks(show).first { it.title == "The Limpet's Commute" }
        // after a restart, from what mochy keeps of the song: its title, the line under it and its length
        val (again, _) = module(FakeHost.withDirectory(saved))
        val about = again.metadata(TrackQuery(episode.title, mochyArtists(episode.artist), null, episode.durationMs))
        assertNotNull(about)
        assertEquals("Tidepool Radio", about!!.album)
        assertEquals("Harbor Audio", about.label)
        assertEquals("A slow walk home.\n\nTidepool Radio: Stories from the shoreline & beyond.\n\nNew every Tuesday.", about.about)
        assertTrue(about.genres.contains("Podcast"))
        // and music gets no answer
        assertNull(again.metadata(TrackQuery("Espresso", listOf("Sabrina Carpenter"), "Short n' Sweet", 175_000)))
    }

    /** how mochy turns a service track's artist line into the song's artists */
    private fun mochyArtists(line: String): List<String> =
        line.split(",", "&", "feat.", "ft.").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(line) }

    // ---- what mochy checks before it lets the pack in ----

    @Test
    fun theModuleSaysWhatThePackSays() {
        val spec = java.io.File(System.getProperty("pack.spec")).readText()
        val module = PodcastsService()
        // mochy turns a community provider away when its id isn't the one the pack listed
        assertTrue(spec.contains("\"id\": \"${module.info.id}\""))
        assertTrue(spec.contains("\"version\": \"${module.info.version}\""))
        assertTrue(spec.contains("\"entryClass\": \"${PodcastsService::class.java.name}\""))
        assertEquals(setOf(ModuleFeature.AudioSource, ModuleFeature.Integration, ModuleFeature.Metadata), module.adds)
        assertTrue(Regex("^[a-z0-9][a-z0-9._-]{0,63}$").matches(module.info.id))
        assertEquals(setOf("country", "episodes", "order", "days"), module.fields.map { it.id }.toSet())
        module.fields.forEach { field -> assertTrue(field.id, field.options.isEmpty() || field.options.any { it.id == field.default }) }
    }
}

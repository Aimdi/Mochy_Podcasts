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

    private fun module(host: FakeHost = FakeHost.withDirectory()) = PodcastsModule().also { it.attach(host) } to host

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
        assertEquals("Tidepool Radio", episode.artists.single().name)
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
        assertEquals(10, host.asked.size)
        // a minute later there's room again
        time += 61_000
        module.searchSuggestions("tidepool later")
        assertEquals(11, host.asked.size)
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
        assertEquals("Shows", page.sections.single().title)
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
        assertEquals("https://cdn.example/tidepool/1.mp3", stream.streamUrl)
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
        assertEquals("https://cdn.example/tidepool/bonus.m4a", second.resolveAudioStream(bonus)!!.streamUrl)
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
        // the newest episode has nothing after it
        assertEquals(listOf("Kelp Forests at Night"), module.next(WatchEndpoint(videoId = kelp))!!.items.map { it.title })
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
        assertTrue(module.searchSummary("tidepool").summaries.isEmpty())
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

    // ---- home ----

    @Test
    fun homeIsChartsAndGenres() = runBlocking {
        val (module, host) = module()
        val home = module.home()
        assertEquals(listOf("Top shows", "News", "Comedy", "True Crime", "Technology", "Society & Culture"), home.sections.map { it.title })
        assertTrue(home.sections.all { section -> section.items.all { it is AlbumItem } })
        // a chart of one show comes in another shape
        assertEquals(listOf("The Morning Ferry"), home.sections[1].items.map { it.title })
        assertEquals("podgenre_1489", home.sections[1].endpoint!!.browseId)
        assertEquals(AppleDirectory.Genres.map { it.name }, home.chips!!.map { it.title })

        val asked = host.asked.size
        module.home()
        assertEquals(asked, host.asked.size)
        assertTrue(module.home(continuation = "more").sections.isEmpty())
    }

    @Test
    fun aGenreChipShowsThatGenresChart() = runBlocking {
        val (module, host) = module()
        val chip = module.home().chips!!.first { it.title == "Comedy" }
        val page = module.home(params = chip.endpoint!!.params)
        assertEquals(listOf("Top in Comedy"), page.sections.map { it.title })
        assertTrue(host.asked.any { it.endsWith("/us/rss/toppodcasts/limit=50/genre=1303/json") })

        val browsed = module.browse("podgenre_1303", null)
        assertEquals("Comedy", browsed.title)
        assertEquals(3, browsed.items.single().items.size)
        assertTrue(module.browse("FEmusic_moods_and_genres_category", null).items.isEmpty())
        assertEquals(AppleDirectory.Genres.size, module.moodAndGenres().single().items.size)
        assertEquals(3, module.explore().newReleaseAlbums.size)
        assertEquals("Top shows", module.charts().sections.single().title)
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
        assertEquals("Kelp Forests at Night", home.sections[0].items.single().title)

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

    // ---- what mochy checks before it lets the pack in ----

    @Test
    fun theModuleSaysWhatThePackSays() {
        val spec = java.io.File(System.getProperty("pack.spec")).readText()
        val module = PodcastsModule()
        // mochy turns a community provider away when its id isn't the one the pack listed
        assertTrue(spec.contains("\"id\": \"${module.info.id}\""))
        assertTrue(spec.contains("\"version\": \"${module.info.version}\""))
        assertTrue(spec.contains("\"entryClass\": \"${PodcastsModule::class.java.name}\""))
        assertEquals(setOf(ModuleFeature.Catalog, ModuleFeature.AudioSource), module.adds)
        assertTrue(Regex("^[a-z0-9][a-z0-9._-]{0,63}$").matches(module.info.id))
        assertEquals(setOf("country", "episodes", "order"), module.fields.map { it.id }.toSet())
        module.fields.forEach { field -> assertTrue(field.id, field.options.any { it.id == field.default }) }
    }
}

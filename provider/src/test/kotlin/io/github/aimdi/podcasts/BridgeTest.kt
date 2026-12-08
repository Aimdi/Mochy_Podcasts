package io.github.aimdi.podcasts

import com.mochyy.mochymusic.module.IntegrationCapability
import com.mochyy.mochymusic.module.ItemsAdded
import com.mochyy.mochymusic.module.ModuleFeature
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.TrackQuery
import com.mochyy.mochymusic.module.bridge.BridgedModule
import com.mochyy.mochymusic.module.bridge.ModuleSide
import com.mochyy.mochymusic.module.catalog.AlbumItem
import com.mochyy.mochymusic.module.catalog.SearchFilter
import com.mochyy.mochymusic.module.catalog.SongItem
import com.mochyy.mochymusic.module.catalog.WatchEndpoint
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Mochy never calls the module directly: every question and answer crosses the SDK's bridge as json, made from the
 * class name in pack.json. This drives the module the same way, so anything that can't make the trip shows up here.
 */
class BridgeTest {

    // what the pack hands mochy (pack.json's entryClass)
    private fun open(host: FakeHost = FakeHost.withDirectory()): BridgedModule =
        BridgedModule.open(ModuleSide(), PodcastsService::class.java.name).also { it.attach(host) }

    // the catalog underneath, which the pack no longer hands over
    private fun openCore(host: FakeHost = FakeHost.withDirectory()): BridgedModule =
        BridgedModule.open(ModuleSide(), PodcastsModule::class.java.name).also { it.attach(host) }

    @Test
    fun mochySeesAServiceAndASourceButNoCatalog() {
        val module = open()
        assertEquals(PodcastsModule.Id, module.info.id)
        assertEquals(PodcastsModule.Version, module.info.version)
        assertEquals(setOf(ModuleFeature.AudioSource, ModuleFeature.Integration, ModuleFeature.Metadata), module.adds)
        // mochy takes the first catalog in its list for the whole app, and the list follows the stream order Podcasts
        // has to lead for episodes to play: as a catalog it would take the music away from search and home
        assertFalse(module.supportsCatalog)
        // what puts Podcasts in search's chips and under Home next to the music catalog
        assertTrue(module.supportsServiceIntegration)
        // mochy only lists a service that says it's signed in; podcasts need no account, so the answer is always yes
        assertTrue(module.accountState() is com.mochyy.mochymusic.module.AccountState.SignedIn)
        assertEquals(setOf(IntegrationCapability.Search, IntegrationCapability.MadeForYou, IntegrationCapability.LinkCopy, IntegrationCapability.Recommendations), module.integrationCapabilities)
        assertEquals(listOf("country", "episodes", "order", "days"), module.fields.map { it.id })
        assertEquals("Shows you follow", module.itemsLabel)
        assertEquals(null, module.signIn)
        module.close()
    }

    @Test
    fun aWholeListeningSessionCrossesTheBridge() = runBlocking {
        val module = openCore()
        module.onFields(mapOf("country" to "auto", "episodes" to "300", "order" to "newest"))

        val home = module.home()
        assertEquals("Top shows", home.sections.first().title)
        val show = home.sections.first().items.first() as AlbumItem

        val page = module.album(show.browseId)!!
        assertEquals(4, page.songs.size)
        val episode = page.songs.last()

        val stream = module.resolveAudioStream(episode.id)!!
        assertEquals("https://cdn.example/tidepool/1.mp3?from=mochy", stream.streamUrl)

        val next = module.next(WatchEndpoint(videoId = episode.id))!!
        assertEquals(4, next.items.size)

        val found = module.resolve(TrackQuery(episode.title, listOf("Tidepool Radio"), videoId = episode.id), emptyMap())
        assertEquals("https://cdn.example/tidepool/1.mp3", (found as ResolveResult.Found).stream.url)

        val search = module.searchSummary("tidepool")
        assertTrue(search.summaries[0].items.first() is AlbumItem)
        assertTrue(search.summaries.last().items.first() is SongItem)
        assertTrue(module.search("tidepool", SearchFilter.FILTER_ALBUM).items.isNotEmpty())

        assertEquals(ItemsAdded.Added(listOf("Tidepool Radio")), module.addLink("1500000001"))
        assertEquals(listOf("Tidepool Radio"), module.items.map { it.name })
        assertEquals("New episodes", module.home().sections.first().title)
        module.removeItem(module.items.single().id)
        assertTrue(module.items.isEmpty())
        module.close()
    }

    @Test
    fun theServiceCrossesTheBridge() = runBlocking {
        val module = open()
        val found = module.search("tidepool radio", 20)
        assertEquals("Tidepool Radio", found.artists.single().name)
        assertEquals("Kelp Forests at Night", found.tracks.first().title)
        assertEquals("Top shows", module.personalizedShelves().first().title)
        assertEquals(4, module.albumTracks(found.albums.first()).size)
        assertEquals(3, module.recommendations(seedArtists = listOf("i1500000001"), limit = 3).size)
        val played = module.resolve(TrackQuery("Low Tide", listOf("Tidepool Radio"), album = "Tidepool Radio"), emptyMap())
        assertEquals("https://cdn.example/tidepool/1.mp3", (played as ResolveResult.Found).stream.url)
        // what was played comes back as the service's history, which home builds its "because you like" row from
        assertEquals(listOf("Low Tide"), module.listeningHistory(16).map { it.track.title })
        // the service's own page: your shows first, and what's new in them, what you played and what's popular
        module.addLink("1500000001")
        assertEquals("Tidepool Radio", module.savedAlbums(200).first().name)
        assertEquals(listOf("New episodes", "Recently played", "Popular now"), module.playlists(200).map { it.name })
        assertEquals(4, module.playlistTracks(module.playlists(200).first()).size)
        // and the genres for the grid on the search page
        assertTrue(module.categories().any { it.title == "Comedy" })
        // the player's "about" sheet for an episode: its notes and what the show is
        val about = module.metadata(TrackQuery("Kelp Forests at Night", listOf("Tidepool Radio · 3 Jun 2025"), durationMs = 3_723_000L))
        assertEquals("Tidepool Radio", about?.album)
        assertEquals("2025-06-03", about?.releaseDate)
        assertEquals("Harbor Audio", about?.label)
        assertTrue(about?.about.orEmpty(), about?.about.orEmpty().startsWith("We dive after dark."))
        assertTrue(about?.about.orEmpty(), "Tidepool Radio: Stories from the shoreline & beyond." in about?.about.orEmpty())
        module.close()
    }

    @Test
    fun aSongThatIsNotAnEpisodePassesWithoutARequest() = runBlocking {
        val host = FakeHost.withDirectory()
        val module = open(host)
        // at the top of the stream list Podcasts is asked about every song first, so music has to pass at once
        val before = host.asked.size
        val answer = module.resolve(TrackQuery("Espresso", listOf("Sabrina Carpenter"), album = "Short n' Sweet", durationMs = 175_000L), emptyMap())
        assertFalse(answer is ResolveResult.Found)
        // nor does its about sheet ask anything
        assertNull(module.metadata(TrackQuery("Espresso", listOf("Sabrina Carpenter"), album = "Short n' Sweet", durationMs = 175_000L)))
        assertEquals(before, host.asked.size)
        module.close()
    }
}

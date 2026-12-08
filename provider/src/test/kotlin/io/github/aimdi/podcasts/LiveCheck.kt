package io.github.aimdi.podcasts

import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.IntegrationAlbum
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import com.mochyy.mochymusic.module.ResolveResult
import com.mochyy.mochymusic.module.TrackQuery
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.io.path.createTempDirectory

/**
 * The module against the real directories and feeds, the way a user goes through it. Only runs with LIVE=1 set,
 * since it needs the internet: `LIVE=1 ./gradlew :provider:test --tests '*LiveCheck*' -i`
 */
class LiveCheck {

    /** mochy's side, with real http: follows redirects, stops at 10 MB like mochy does */
    private class LiveHost : ModuleHost {
        val saved = HashMap<String, String>()
        val asked = ArrayList<String>()
        override val storage = object : ModuleStorage {
            override fun get(key: String) = synchronized(saved) { saved[key] }
            override fun set(key: String, value: String?) {
                synchronized(saved) { if (value == null) saved.remove(key) else saved[key] = value }
            }
        }

        override fun http(request: HttpRequest): HttpResponse {
            synchronized(asked) { asked += request.url }
            var url = request.url
            repeat(6) {
                val c = URL(url).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 30_000
                request.headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
                val code = c.responseCode
                if (code in 300..399) {
                    url = URL(URL(url), c.getHeaderField("Location")).toString()
                    c.disconnect()
                    return@repeat
                }
                val stream = if (code >= 400) c.errorStream else c.inputStream
                val bytes = stream?.use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > 10 * 1024 * 1024) throw java.io.IOException("response too big")
                    }
                    out.toByteArray()
                } ?: ByteArray(0)
                val headers = c.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }.mapValues { it.value.joinToString(",") }
                return HttpResponse(code, bytes, headers)
            }
            throw java.io.IOException("too many redirects")
        }

        override fun log(message: String) = println("    [log] $message")

        override val folder: File by lazy { createTempDirectory("live").toFile() }
    }

    private fun module(): Pair<PodcastsModule, LiveHost> {
        assumeTrue("set LIVE=1 to run against the real services", System.getenv("LIVE") == "1")
        java.util.Locale.setDefault(java.util.Locale.US)
        val host = LiveHost()
        return PodcastsModule().also { it.attach(host) } to host
    }

    private fun time(what: String, block: () -> Unit) {
        val began = System.currentTimeMillis()
        block()
        println("  ($what took ${System.currentTimeMillis() - began} ms)")
    }

    @Test
    fun searchesTapsAndPlaysLikeAUser() = runBlocking {
        val (module, host) = module()
        System.getenv("COUNTRY")?.let { module.onFields(mapOf("country" to it)) }
        val queries = System.getenv("QUERIES")?.split(',')?.map { it.trim() } ?: listOf("the daily", "history", "lage der nation", "huberman lab", "radiolab")
        for (query in queries) {
            val before = host.asked.size
            println("\n== search \"$query\"")
            time("search") {
                runBlocking {
                    val found = module.search(query, 20)
                    println("  shows:    " + found.albums.take(5).joinToString(" | ") { "${it.name} (${it.artist})" })
                    println("  big card: " + found.artists.joinToString { it.name })
                    println("  episodes: " + found.tracks.take(4).joinToString(" | ") { "${it.title.take(50)} [${it.artist}] ${it.durationMs?.div(60000)}min" })
                    val show = found.albums.firstOrNull() ?: return@runBlocking println("  !! NOTHING FOUND")
                    val episodes = module.albumTracks(show)
                    println("  tap '${show.name}': ${episodes.size} episodes, newest: ${episodes.firstOrNull()?.title?.take(60)}")
                    val first = episodes.firstOrNull() ?: return@runBlocking println("  !! SHOW OPENS EMPTY")
                    // next to the music catalog mochy plays it by its title, show and length
                    val played = module.resolve(TrackQuery(first.title, mochyArtists(first.artist), first.album, first.durationMs), emptyMap())
                    println("  play: " + when (played) {
                        is ResolveResult.Found -> "OK ${played.stream.url.take(90)} (${played.stream.codec})"
                        else -> "!! $played"
                    })
                    // an episode found by search, played the same way
                    found.tracks.drop(1).firstOrNull()?.let { t ->
                        val r = module.resolve(TrackQuery(t.title, mochyArtists(t.artist), t.album, t.durationMs), emptyMap())
                        println("  play search hit '${t.title.take(40)}': " + if (r is ResolveResult.Found) "OK" else "!! $r")
                    }
                }
            }
            val mine = host.asked.drop(before)
            println("  requests: ${mine.size}, to apple: ${mine.count { "itunes.apple.com" in it }}")
            if (System.getenv("SHOW_REQUESTS") == "1") mine.forEach { println("    > ${it.take(140)}") }
        }
        println("\nrequests: ${host.asked.size}")
    }

    /** how mochy turns a service track's artist line into the song's artists */
    private fun mochyArtists(line: String): List<String> =
        line.split(",", "&", "feat.", "ft.").map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(line) }

    /** the pack's own page (Albums and Playlists tabs), the topic grid on the search page, and a topic's search */
    @Test
    fun theLibraryPageAndTopics() = runBlocking {
        val (module, _) = module()
        time("topic grid") {
            runBlocking {
                val topics = module.categories()
                println("  topics: ${topics.size}, with a cover: ${topics.count { it.artworkUrl != null }}: " + topics.take(6).joinToString(" | ") { it.title })
                val tile = module.search(topics.first { it.title == "Comedy" }.query ?: "Comedy", 6)
                println("  tile 'Comedy' covers: " + tile.albums.joinToString(" | ") { it.name })
            }
        }
        time("topic search") {
            runBlocking {
                val page = module.search("True Crime", 20)
                println("  'True Crime': shows " + page.albums.take(5).joinToString(" | ") { it.name })
                println("    episodes: " + page.tracks.take(4).joinToString(" | ") { "${it.title.take(40)} [${it.artist}]" })
            }
        }
        time("albums tab") {
            runBlocking {
                val shows = module.savedAlbums(200)
                println("  albums tab: " + shows.take(8).joinToString(" | ") { "${it.name} (${it.releaseYear})" })
                val show = shows.firstOrNull() ?: return@runBlocking println("  !! ALBUMS TAB EMPTY")
                val list = module.albumTracks(show)
                println("  tap '${show.name}': ${list.size} episodes")
                list.take(3).forEach { println("    ${it.title.take(60)}  —  ${it.artist}  ${it.durationMs?.div(60000)} min") }
                val first = list.firstOrNull() ?: return@runBlocking println("  !! SHOW OPENS EMPTY")
                val played = module.resolve(TrackQuery(first.title, mochyArtists(first.artist), first.album, first.durationMs), emptyMap())
                println("  play it: " + if (played is ResolveResult.Found) "OK ${played.stream.url.take(80)}" else "!! $played")
                val about = module.metadata(TrackQuery(first.title, mochyArtists(first.artist), first.album, first.durationMs))
                println("  about it: ${about?.genres} ${about?.releaseDate} label=${about?.label} album=${about?.album}")
                println("    " + about?.about?.take(300)?.replace("\n", " / "))
            }
        }
        time("playlists tab") {
            runBlocking {
                module.playlists(200).forEach { playlist ->
                    val tracks = module.playlistTracks(playlist)
                    println("  playlist '${playlist.name}': ${tracks.size}: " + tracks.take(3).joinToString(" | ") { "${it.title.take(35)} [${it.artist}]" })
                }
            }
        }
    }

    /** podcast mode: the grid on the search page, a show's tile, following from its page, and the lists */
    @Test
    fun theHubOnTheSearchPage() = runBlocking {
        val (module, _) = module()
        val page = module.search("radiolab", 25)
        println("  'radiolab': artists rows: " + page.artists.joinToString(" | ") { "${it.name} (${it.genres.firstOrNull()})" })
        val row = page.artists.firstOrNull { it.name.startsWith("＋") } ?: return@runBlocking println("  !! NO FOLLOW ROW")
        time("tap follow") {
            runBlocking {
                val after = module.search(row.name, 25)
                println("  after the tap: following ${module.items.map { it.name }}; rows: " + after.artists.joinToString { it.name } + "; episodes ${after.tracks.size}")
            }
        }
        val tiles = module.categories()
        tiles.groupBy { it.subtitle }.forEach { (section, items) ->
            println("  section '$section': " + items.take(6).joinToString(" | ") { "${it.title}${if (it.artworkUrl != null) " [cover]" else ""}" })
        }
        for (name in listOf("New episodes", "Popular now")) {
            time(name) {
                runBlocking {
                    val list = module.search(name, 25)
                    println("  '$name': ${list.tracks.size} episodes: " + list.tracks.take(3).joinToString(" | ") { "${it.title.take(30)} [${it.artist}]" })
                }
            }
        }
        val show = tiles.first { it.subtitle == "Your shows" }
        val its = module.search(show.query!!, 25)
        println("  tile '${show.title}': top card ${its.artists.firstOrNull()?.name}, ${its.tracks.size} episodes, rows: " + its.artists.drop(1).joinToString { it.name })
    }

    @Test
    fun homeAndCharts() = runBlocking {
        val (module, _) = module()
        time("home shelves") {
            runBlocking {
                module.personalizedShelves().forEach { shelf ->
                    println("  shelf '${shelf.title}': " + shelf.albums.joinToString(" | ") { it.name } + shelf.playlists.joinToString { "[playlist ${it.name}]" })
                }
            }
        }
        val top = module.newReleaseAlbums()
        println("  chart: ${top.size} shows, first: " + top.take(5).joinToString(" | ") { it.title })
        val firstShow = top.firstOrNull() ?: return@runBlocking println("  !! CHART EMPTY")
        time("open chart show") {
            runBlocking {
                val songs = module.albumTracks(IntegrationAlbum(id = Ids.showKeyOf(firstShow.browseId)!!, name = firstShow.title, artist = ""))
                println("  '${firstShow.title}': ${songs.size} episodes, newest ${songs.firstOrNull()?.title}")
            }
        }
    }

    @Test
    fun followingGivesTheNewEpisodesPlaylist() = runBlocking {
        val (module, _) = module()
        val found = module.search("radiolab", 25).albums.firstOrNull() ?: return@runBlocking println("!! nothing to follow")
        module.likePlaylist(Ids.ShowPrefix + found.id, true)
        println("  followed: " + module.savedAlbums(50).joinToString { it.name })
        val playlist = module.playlists(10).firstOrNull() ?: return@runBlocking println("  !! no New episodes playlist")
        val tracks = module.playlistTracks(playlist)
        println("  '${playlist.name}': ${tracks.size} episodes, first: ${tracks.firstOrNull()?.title}")
        val next = module.recommendations(listOfNotNull(tracks.firstOrNull()?.id), emptyList(), 10)
        println("  up next after it: ${next.size}: " + next.take(3).joinToString(" | ") { it.title.take(40) })
    }

    @Test
    fun manyRealFeedsAreRead() {
        assumeTrue(System.getenv("LIVE") == "1")
        val host = LiveHost()
        val feeds = listOf(
            "https://feeds.simplecast.com/54nAGcIl", "https://feeds.megaphone.fm/hubermanlab", "https://feeds.npr.org/510289/podcast.xml",
            "https://rss.art19.com/the-daily", "https://feeds.acast.com/public/shows/lagedernation", "https://feeds.libsyn.com/104268/rss",
            "https://feeds.transistor.fm/syntax", "https://podcasts.files.bbci.co.uk/p02nq0gn.rss", "https://feeds.npr.org/500005/podcast.xml",
            "https://feeds.megaphone.fm/stuffyoushouldknow", "https://feeds.simplecast.com/qm_9xx0g",
        ) + System.getenv("FEEDS").orEmpty().split(' ').filter { it.startsWith("http") }
        var good = 0
        for (url in feeds) {
            val began = System.currentTimeMillis()
            val result = runCatching {
                // like the module: a feed over mochy's 10 MB is asked for its first 8 MB
                val answer = runCatching { host.http(HttpRequest(url, headers = mapOf("User-Agent" to "MochyPodcasts/test"))) }.getOrElse {
                    host.http(HttpRequest(url, headers = mapOf("User-Agent" to "MochyPodcasts/test", "Range" to "bytes=0-8388607")))
                }
                if (!answer.ok) return@runCatching "HTTP ${answer.code}"
                val feed = RssFeed.parse(answer.body, "u1", url) ?: return@runCatching "!! NOT READ (${answer.body.size} bytes)"
                if (feed.episodes.isNotEmpty()) good++
                val e = feed.episodes.firstOrNull()
                "${feed.show.title} by '${feed.show.author}': ${feed.episodes.size} episodes, ${answer.body.size / 1024} KB; " +
                    "newest '${e?.title?.take(40)}' ${Text.isoDate(e?.publishedMs)} ${e?.durationSec}s ${e?.mimeType} ${e?.audioUrl?.take(60)}"
            }.getOrElse { "!! ${it.javaClass.simpleName}: ${it.message}" }
            println("  ${System.currentTimeMillis() - began} ms  $url\n      $result")
        }
        println("feeds with episodes: $good of ${feeds.size}")
    }

    /** every hop of an episode's audio link, as mochy's player would take them: https only, ending in sound */
    @Test
    fun audioLinksPlay() {
        assumeTrue(System.getenv("LIVE") == "1")
        val host = LiveHost()
        val feeds = listOf(
            "https://feeds.megaphone.fm/hubermanlab", "https://feeds.npr.org/510289/podcast.xml", "https://podcasts.files.bbci.co.uk/p02nq0gn.rss",
            "https://feeds.npr.org/500005/podcast.xml", "https://feeds.simplecast.com/qm_9xx0g",
        )
        var good = 0
        var total = 0
        for (feedUrl in feeds) {
            val feed = RssFeed.parse(host.http(HttpRequest(feedUrl)).body, "u1", feedUrl) ?: continue
            for (episode in feed.episodes.take(2)) {
                total++
                var url = Text.secureAudio(episode.audioUrl)
                val hops = ArrayList<String>()
                var verdict = "?"
                for (i in 0 until 10) {
                    hops += url.substringAfter("://").substringBefore('/')
                    if (!url.startsWith("https://")) { verdict = "!! PLAIN HTTP HOP $url"; break }
                    val c = runCatching { URL(url).openConnection() as HttpURLConnection }.getOrNull() ?: break
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 15_000
                    c.readTimeout = 20_000
                    c.setRequestProperty("Range", "bytes=0-1")
                    c.setRequestProperty("User-Agent", "Mochy")
                    val code = runCatching { c.responseCode }.getOrElse { verdict = "!! ${it.message?.take(120)}"; -1 }
                    if (code < 0) break
                    if (code in 300..399) { url = URL(URL(url), c.getHeaderField("Location")).toString(); c.disconnect(); continue }
                    val type = c.contentType.orEmpty()
                    verdict = if (code in 200..299 && (type.startsWith("audio") || type.startsWith("video") || type.contains("octet"))) "OK $code $type".also { good++ } else "!! $code $type"
                    c.disconnect()
                    break
                }
                println("  ${feed.show.title.take(25)} / ${episode.title.take(30)}: $verdict\n      ${hops.joinToString(" > ")}")
            }
        }
        println("audio links that play: $good of $total")
    }

    /** the pack as the whole catalog: home, search, a show's page, a publisher's page, playing and what comes next */
    @Test
    fun asTheWholeCatalog() = runBlocking {
        val (module, _) = module()
        val home = module.home(null, null)
        println("  home: " + home.sections.joinToString(" | ") { "${it.title} (${it.items.size})" })
        val page = module.searchSummary(System.getenv("QUERY") ?: "radiolab")
        println("  search: " + page.summaries.joinToString(" | ") { s -> "${s.title}: " + s.items.take(3).joinToString(", ") { it.title } })
        val show = page.summaries.flatMap { it.items }.filterIsInstance<com.mochyy.mochymusic.module.catalog.AlbumItem>().firstOrNull()
            ?: return@runBlocking println("  !! no show found")
        val album = module.album(show.browseId, true) ?: return@runBlocking println("  !! show page didn't open")
        println("  show page '${album.album.title}': ${album.songs.size} episodes, first '${album.songs.firstOrNull()?.title}', artists: ${album.album.artists?.joinToString { it.name }}")
        album.album.artists?.firstOrNull()?.id?.let { artistId ->
            val artist = module.artist(artistId)
            println("  publisher page '${artist?.artist?.title}': " + artist?.sections.orEmpty().joinToString(" | ") { "${it.title} (${it.items.size})" })
        }
        val episode = album.songs.firstOrNull() ?: return@runBlocking
        val stream = module.resolveAudioStream(episode.id, null, "high", false, false, false, false)
        println("  play: ${stream?.streamUrl?.take(90)} ${stream?.mimeType}")
        val next = module.next(com.mochyy.mochymusic.module.catalog.WatchEndpoint(videoId = episode.id), null)
        println("  up next: ${next?.items?.size} - " + next?.items.orEmpty().take(3).joinToString(" | ") { it.title.take(40) })
    }
}

package io.github.aimdi.podcasts

import com.mochyy.mochymusic.module.HttpRequest
import com.mochyy.mochymusic.module.HttpResponse
import com.mochyy.mochymusic.module.ModuleHost
import com.mochyy.mochymusic.module.ModuleStorage
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory

/** mochy's side of a module for tests: answers each link from the fixtures, and remembers what was asked and kept */
internal class FakeHost(val saved: MutableMap<String, String> = HashMap()) : ModuleHost {

    val requests = ArrayList<HttpRequest>()
    val logs = ArrayList<String>()

    /** the first rule a link matches answers it; a link no rule matches gets a 404 */
    val routes = ArrayList<Pair<(HttpRequest) -> Boolean, (HttpRequest) -> HttpResponse>>()

    val asked: List<String> get() = synchronized(requests) { requests.map { it.url } }

    fun on(part: String, answer: (HttpRequest) -> HttpResponse) {
        routes += { request: HttpRequest -> part in request.url } to answer
    }

    fun serve(part: String, resource: String) = on(part) { HttpResponse(200, resource(resource)) }

    override val storage = object : ModuleStorage {
        override fun get(key: String) = synchronized(saved) { saved[key] }
        override fun set(key: String, value: String?) {
            synchronized(saved) { if (value == null) saved.remove(key) else saved[key] = value }
        }
    }

    override fun http(request: HttpRequest): HttpResponse {
        synchronized(requests) { requests += request }
        val route = routes.firstOrNull { it.first(request) } ?: return HttpResponse(404, ByteArray(0))
        return route.second(request)
    }

    override fun log(message: String) {
        synchronized(logs) { logs += message }
    }

    override val folder: File by lazy { createTempDirectory("podcasts").toFile() }

    companion object {
        const val Feed = "https://feeds.example/tidepool.xml"
        const val ShowAlbum = "pod_i1500000001"

        fun resource(name: String): ByteArray =
            FakeHost::class.java.getResourceAsStream("/$name")?.use { it.readBytes() } ?: throw IOException("no fixture $name")

        /** everything the directory and the one feed answer in the fixtures */
        fun withDirectory(saved: MutableMap<String, String> = HashMap()) = FakeHost(saved).apply {
            serve("entity=podcastEpisode&limit=25", "search_episodes.json")
            serve("entity=podcastEpisode&limit=50", "search_episodes.json")
            serve("entity=podcastAuthor", "search_authors.json")
            serve("/search?media=podcast&entity=podcast&", "search_shows.json")
            serve("/lookup?id=1500000001&entity=podcastEpisode", "lookup_episodes.json")
            serve("/lookup?id=1500000001&entity=podcast", "lookup_show.json")
            serve("/lookup?id=900100&entity=podcast", "lookup_artist.json")
            serve("/genre=1489/json", "top_one.json")
            serve("/rss/toppodcasts/", "top_all.json")
            serve(Feed, "feed_tidepool.xml")
        }
    }
}

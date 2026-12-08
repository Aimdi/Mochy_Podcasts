// two open podcast directories, asked only when apple's has nothing or isn't answering. neither needs a key
package io.github.aimdi.podcasts

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/** [get] fetches a link and gives back its text, or null when the answer wasn't a good one */
internal class OpenDirectories(private val get: (url: String) -> String?) {

    /** shows by name: fyyd first, it knows more shows and more languages, then gpodder */
    fun searchShows(query: String, limit: Int): List<Show> {
        val term = Text.encode(query)
        return fyyd(get("https://$Fyyd/0.2/search/podcast?term=$term&count=${limit.coerceIn(1, 50)}"))
            .ifEmpty { gpodder(get("https://$Gpodder/search.json?q=$term")).take(limit) }
    }

    // {"status":1,"data":[{"title":…,"xmlURL":…,"layoutImageURL":…,"author":…,"description":…}]}
    private fun fyyd(text: String?): List<Show> {
        val root = parse(text) as? JsonObject ?: return emptyList()
        return rows(root["data"]).mapNotNull { row ->
            show(
                feed = row.text("xmlURL") ?: row.text("xmlUrl") ?: row.text("url"),
                title = row.text("title"),
                author = row.text("author"),
                image = row.text("layoutImageURL") ?: row.text("imgURL") ?: row.text("smallImageURL") ?: row.text("thumbImageURL"),
                description = row.text("description") ?: row.text("subtitle"),
                link = row.text("htmlURL") ?: row.text("url_fyyd"),
            )
        }
    }

    // [{"url":…,"title":…,"author":…,"logo_url":…,"description":…,"website":…}]
    private fun gpodder(text: String?): List<Show> =
        rows(parse(text)).mapNotNull { row ->
            show(
                feed = row.text("url"),
                title = row.text("title"),
                author = row.text("author"),
                image = row.text("logo_url") ?: row.text("scaled_logo_url"),
                description = row.text("description"),
                link = row.text("website") ?: row.text("mygpo_link"),
            )
        }

    private fun show(feed: String?, title: String?, author: String?, image: String?, description: String?, link: String?): Show? {
        val url = feed?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
        return Show(
            key = Ids.feedKey(url),
            title = title?.trim()?.takeIf { it.isNotEmpty() } ?: return null,
            author = author?.trim().orEmpty(),
            feedUrl = url,
            image = image?.takeIf { it.startsWith("http") }?.let(Text::https),
            description = Text.plain(description),
            link = link?.takeIf { it.startsWith("http") },
        )
    }

    private fun parse(text: String?) = text?.let { runCatching { Lenient.parseToJsonElement(it) }.getOrNull() }

    private fun rows(element: Any?): List<JsonObject> = (element as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    companion object {
        const val Fyyd = "api.fyyd.de"
        const val Gpodder = "gpodder.net"
        private val Lenient = Json { ignoreUnknownKeys = true; isLenient = true }
    }
}

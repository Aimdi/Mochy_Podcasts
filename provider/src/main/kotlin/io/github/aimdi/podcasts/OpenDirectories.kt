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
        val words = wordsOf(query)
        var found = fyyd(get("https://$Fyyd/0.2/search/podcast?term=$term&count=${limit.coerceIn(1, 50)}"))
        // fyyd searches show notes too and often puts the show with the name typed far down or leaves it out,
        // so when none of its shows is named with the words, gpodder is asked as well
        if (found.none { hasAll(it, words) }) found = found + gpodder(get("https://$Gpodder/search.json?q=$term"))
        return rank(found, query).take(limit)
    }

    private fun wordsOf(text: String) = text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    private fun hasAll(show: Show, words: List<String>): Boolean {
        val name = show.title.lowercase()
        return words.isNotEmpty() && words.all { it in name }
    }

    /** the show called what was typed first, then shows named with all the words, then the rest as they came; each show once */
    private fun rank(shows: List<Show>, query: String): List<Show> {
        val typed = Text.nameKey(query)
        val words = wordsOf(query)
        val once = shows.distinctBy { Text.nameKey(it.title) + "|" + Text.nameKey(it.author) }.distinctBy { it.feedUrl }
        return once.sortedBy { show ->
            when {
                Text.nameKey(show.title) == typed -> 0
                Text.nameKey(show.title).startsWith(typed) -> 1
                hasAll(show, words) -> 2
                else -> 3
            }
        }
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

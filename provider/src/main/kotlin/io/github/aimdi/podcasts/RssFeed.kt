// reads a podcast's rss feed: the show itself and every episode that has something to play
package io.github.aimdi.podcasts

import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.nio.charset.Charset
import javax.xml.parsers.SAXParserFactory

internal object RssFeed {

    private const val MaxEpisodes = 5000
    private const val MaxFieldChars = 20_000

    /**
     * [known] is what the directory already said about the show; its name, picture and author win over the feed's,
     * because the directory's picture is a sensible size and a feed's is often huge.
     * A feed cut off half way still gives every episode read up to the cut.
     */
    fun parse(bytes: ByteArray, showKey: String, feedUrl: String?, known: Show? = null): Feed? {
        val handler = Handler()
        val read = runCatching { parser().parse(InputSource(ByteArrayInputStream(bytes)), handler) }
        if (read.isFailure && handler.items.isEmpty() && handler.title.isNullOrBlank()) {
            // android's parser only knows a few encodings, so anything else is decoded here first
            val retry = Handler()
            runCatching { parser().parse(InputSource(StringReader(decode(bytes))), retry) }
            if (retry.items.isNotEmpty() || !retry.title.isNullOrBlank()) return build(retry, showKey, feedUrl, known)
        }
        if (!handler.isFeed) return null
        return build(handler, showKey, feedUrl, known)
    }

    private fun build(h: Handler, showKey: String, feedUrl: String?, known: Show?): Feed? {
        if (!h.isFeed) return null
        val title = known?.title?.takeIf { it.isNotBlank() } ?: Text.plain(h.title, 300) ?: return null
        val show = Show(
            key = showKey,
            title = title,
            author = known?.author?.takeIf { it.isNotBlank() } ?: Text.plain(h.author, 200).orEmpty(),
            artistId = known?.artistId,
            feedUrl = feedUrl ?: known?.feedUrl,
            image = known?.image ?: h.image?.takeIf { it.startsWith("http") },
            description = Text.plain(h.description) ?: known?.description,
            explicit = known?.explicit == true || isExplicit(h.explicit),
            link = known?.link ?: h.link?.takeIf { it.startsWith("http") },
        )
        val seen = HashSet<String>()
        var episodes = h.items.mapNotNull { item ->
            val audio = item.audioUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return@mapNotNull null
            val id = Ids.episodeId(showKey, item.guid?.trim()?.takeIf { it.isNotEmpty() } ?: audio)
            if (!seen.add(id)) return@mapNotNull null
            Episode(
                id = id,
                showKey = showKey,
                title = Text.plain(item.title, 300) ?: "Untitled episode",
                audioUrl = audio,
                mimeType = Text.mimeType(item.audioType, audio),
                durationSec = Text.durationSeconds(item.duration),
                publishedMs = Text.dateMillis(item.date),
                image = item.image?.takeIf { it.startsWith("http") },
                description = Text.plain(item.description),
                explicit = isExplicit(item.explicit),
                link = item.link?.trim()?.takeIf { it.startsWith("http") },
            )
        }
        // nearly every feed lists the newest episode first; the few that don't are turned around so everything else can count on it
        val first = episodes.firstOrNull()?.publishedMs
        val last = episodes.lastOrNull()?.publishedMs
        if (first != null && last != null && first < last) episodes = episodes.asReversed().toList()
        return Feed(show, episodes)
    }

    private fun isExplicit(raw: String?): Boolean = raw?.trim()?.lowercase() in setOf("yes", "true", "explicit")

    private fun parser() = SAXParserFactory.newInstance().apply {
        // a feed is data from a stranger: it never gets to pull in files or links of its own
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        runCatching { isXIncludeAware = false }
    }.newSAXParser()

    private val DeclaredEncoding = Regex("encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)[\"']")

    private fun decode(bytes: ByteArray): String {
        val head = String(bytes, 0, minOf(bytes.size, 200), Charsets.ISO_8859_1)
        val charset = DeclaredEncoding.find(head)?.groupValues?.get(1)
            ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
        // the declaration would send the parser back to the encoding it couldn't read
        return String(bytes, charset).replaceFirst(Regex("^\\uFEFF?<\\?xml[^>]*\\?>"), "")
    }

    private class Item {
        var title: String? = null
        var itunesTitle: String? = null
        var guid: String? = null
        var audioUrl: String? = null
        var audioType: String? = null
        var duration: String? = null
        var date: String? = null
        var image: String? = null
        var description: String? = null
        var summary: String? = null
        var explicit: String? = null
        var link: String? = null
    }

    private class Handler : DefaultHandler() {
        var isFeed = false
        var title: String? = null
        var author: String? = null
        var image: String? = null
        var description: String? = null
        var explicit: String? = null
        var link: String? = null
        val items = ArrayList<Item>()

        private val path = ArrayList<String>()
        private var item: Item? = null
        private val text = StringBuilder()
        private var collecting = false

        // nothing outside the feed itself is ever fetched
        override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))

        override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
            val name = nameOf(localName, qName)
            path += name
            text.setLength(0)
            collecting = true
            if (name == "rss" || name == "channel") isFeed = true
            if (name == "item" && items.size < MaxEpisodes) item = Item()
            val current = item
            when (name) {
                "enclosure" -> if (current != null && current.audioUrl == null) {
                    val type = attributes.getValue("type")
                    val url = attributes.getValue("url")
                    // a feed can attach a picture or a pdf too; only sound and video count as the episode
                    if (url != null && (type == null || type.isBlank() || type.startsWith("audio") || type.startsWith("video"))) {
                        current.audioUrl = url
                        current.audioType = type
                    }
                }
                "itunes:image" -> attributes.getValue("href")?.let { href ->
                    if (current != null) current.image = href else if (depth() == 3) image = href
                }
                "media:content" -> if (current != null && current.audioUrl == null) {
                    val type = attributes.getValue("type").orEmpty()
                    val url = attributes.getValue("url")
                    if (url != null && (type.startsWith("audio") || attributes.getValue("medium") == "audio")) {
                        current.audioUrl = url
                        current.audioType = type
                    }
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (collecting && text.length < MaxFieldChars) text.append(ch, start, minOf(length, MaxFieldChars - text.length))
        }

        override fun endElement(uri: String?, localName: String?, qName: String?) {
            val name = nameOf(localName, qName)
            val value = text.toString().trim()
            text.setLength(0)
            collecting = false
            val current = item
            if (current != null) {
                // only what sits right under <item>, so a nested <media:title> or <source> can't rename the episode
                if (path.size >= 2 && path[path.size - 2] == "item" && value.isNotEmpty()) {
                    when (name) {
                        "title" -> current.title = value
                        "itunes:title" -> current.itunesTitle = value
                        "guid" -> current.guid = value
                        "pubdate", "dc:date" -> current.date = value
                        "itunes:duration" -> current.duration = value
                        "description" -> current.description = value
                        "itunes:summary", "content:encoded" -> if (current.summary == null) current.summary = value
                        "itunes:explicit" -> current.explicit = value
                        "link" -> current.link = value
                    }
                }
                if (name == "item") {
                    if (current.title == null) current.title = current.itunesTitle
                    if (current.description == null) current.description = current.summary
                    items += current
                    item = null
                }
            } else if (value.isNotEmpty() && path.size >= 2) {
                val parent = path[path.size - 2]
                if (parent == "channel") {
                    when (name) {
                        "title" -> title = value
                        "itunes:author" -> author = value
                        "description" -> description = value
                        "itunes:summary" -> if (description == null) description = value
                        "itunes:explicit" -> explicit = value
                        "link" -> if (link == null) link = value
                    }
                } else if (parent == "image" && name == "url" && image == null) {
                    image = value
                }
            }
            if (path.isNotEmpty()) path.removeAt(path.size - 1)
        }

        private fun depth() = path.size

        // parsers that mind namespaces hand over the short name only, so the prefix comes from the full one
        private fun nameOf(localName: String?, qName: String?): String =
            (qName?.takeIf { it.isNotEmpty() } ?: localName.orEmpty()).lowercase()
    }
}

/** an opml file is how podcast apps hand a list of shows to each other */
internal object Opml {

    data class Outline(val title: String, val feedUrl: String)

    fun parse(bytes: ByteArray, max: Int = 300): List<Outline> {
        val found = ArrayList<Outline>()
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?) = InputSource(StringReader(""))

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes) {
                val name = (qName?.takeIf { it.isNotEmpty() } ?: localName.orEmpty()).lowercase()
                if (name != "outline" || found.size >= max) return
                var feed: String? = null
                var title: String? = null
                for (i in 0 until attributes.length) {
                    when ((attributes.getQName(i)?.takeIf { it.isNotEmpty() } ?: attributes.getLocalName(i).orEmpty()).lowercase()) {
                        "xmlurl" -> feed = attributes.getValue(i)
                        "text" -> if (title == null) title = attributes.getValue(i)
                        "title" -> title = attributes.getValue(i)
                    }
                }
                val link = feed?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return
                if (found.none { it.feedUrl == link }) found += Outline(title?.trim()?.takeIf { it.isNotEmpty() } ?: link, link)
            }
        }
        runCatching {
            val factory = SAXParserFactory.newInstance()
            runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            factory.newSAXParser().parse(InputSource(ByteArrayInputStream(bytes)), handler)
        }
        return found
    }
}

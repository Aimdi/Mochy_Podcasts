package io.github.aimdi.podcasts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RssFeedTest {

    private val bytes = FakeHost.resource("feed_tidepool.xml")
    private fun feed() = RssFeed.parse(bytes, "i1500000001", FakeHost.Feed)!!

    @Test
    fun readsTheShowItself() {
        val show = feed().show
        assertEquals("Tidepool Radio", show.title)
        assertEquals("Harbor Audio", show.author)
        assertEquals("https://img.example/tidepool-3000.jpg", show.image)
        assertEquals("Stories from the shoreline & beyond.\n\nNew every Tuesday.", show.description)
        assertEquals("https://tidepool.example/", show.link)
        assertFalse(show.explicit)
    }

    @Test
    fun listsOnlyWhatCanBePlayedNewestFirst() {
        val episodes = feed().episodes
        assertEquals(
            listOf("Kelp Forests at Night", "The Limpet's Commute", "Barnacles & Other Roommates", "Low Tide"),
            episodes.map { it.title },
        )
    }

    @Test
    fun readsAnEpisodesDetails() {
        val episode = feed().episodes.first()
        assertEquals("https://cdn.example/tidepool/4.mp3?source=feed", episode.audioUrl)
        assertEquals("audio/mpeg", episode.mimeType)
        assertEquals(3723, episode.durationSec)
        assertEquals("https://img.example/ep4.jpg", episode.image)
        assertEquals("We dive after dark.\nBring a torch – and a friend.", episode.description)
        assertEquals("https://tidepool.example/episodes/4", episode.link)
        assertTrue(episode.explicit)
        assertEquals("2025-06-03", Text.isoDate(episode.publishedMs))
    }

    @Test
    fun copesWithTheWaysFeedsWriteThings() {
        val (_, limpet, barnacles, _) = feed().episodes
        assertEquals("audio/mp4", limpet.mimeType)
        assertEquals(45 * 60 + 10, limpet.durationSec)
        assertEquals("A slow walk home.", limpet.description)
        assertEquals(1805, barnacles.durationSec)
        // 07:30 PDT is 14:30 UTC
        assertEquals(Text.dateMillis("2025-05-20T14:30:00Z"), barnacles.publishedMs)
    }

    @Test
    fun anEpisodesIdIsElevenSafeLettersAndStaysTheSame() {
        val first = feed().episodes
        val again = feed().episodes
        assertEquals(first.map { it.id }, again.map { it.id })
        assertEquals(first.size, first.map { it.id }.toSet().size)
        first.forEach { assertTrue(it.id, Ids.isEpisodeId(it.id)) }
        // every episode of a show starts with the show's own five letters
        assertEquals(setOf(Ids.showHash("i1500000001")), first.map { Ids.showHashOf(it.id) }.toSet())
        // the id comes from the guid, and from the audio link when there's no guid
        assertEquals(Ids.episodeId("i1500000001", "tidepool-0004"), first[0].id)
        assertEquals(Ids.episodeId("i1500000001", "https://cdn.example/tidepool/2.mp3"), first[2].id)
    }

    @Test
    fun whatTheDirectorySaysAboutTheShowWins() {
        val known = Show("i1500000001", "Tidepool Radio (Directory)", author = "", image = "https://cdn/600.jpg", artistId = 7)
        val show = RssFeed.parse(bytes, known.key, FakeHost.Feed, known)!!.show
        assertEquals("Tidepool Radio (Directory)", show.title)
        assertEquals("https://cdn/600.jpg", show.image)
        assertEquals("Harbor Audio", show.author)
        assertEquals(7L, show.artistId)
        assertNotNull(show.description)
    }

    @Test
    fun aFeedCutOffHalfWayStillGivesWhatCameBeforeTheCut() {
        val text = String(bytes, Charsets.UTF_8)
        val cut = text.substring(0, text.indexOf("<title>Low Tide</title>")).toByteArray()
        val feed = RssFeed.parse(cut, "i1", FakeHost.Feed)!!
        assertEquals("Tidepool Radio", feed.show.title)
        assertEquals(3, feed.episodes.size)
    }

    @Test
    fun aFeedListedOldestFirstIsTurnedAround() {
        val xml = """<rss><channel><title>Backwards</title>
            <item><title>One</title><pubDate>Mon, 06 Jan 2025 10:00:00 GMT</pubDate><enclosure url="https://a.example/1.mp3" type="audio/mpeg"/></item>
            <item><title>Two</title><pubDate>Mon, 13 Jan 2025 10:00:00 GMT</pubDate><enclosure url="https://a.example/2.mp3" type="audio/mpeg"/></item>
            </channel></rss>"""
        assertEquals(listOf("Two", "One"), RssFeed.parse(xml.toByteArray(), "u1", null)!!.episodes.map { it.title })
    }

    @Test
    fun aFeedInAnotherEncodingIsStillRead() {
        val xml = "<?xml version=\"1.0\" encoding=\"windows-1252\"?><rss><channel><title>Café Radio</title>" +
            "<item><title>Crème</title><enclosure url=\"https://a.example/1.mp3\" type=\"audio/mpeg\"/></item></channel></rss>"
        val feed = RssFeed.parse(xml.toByteArray(charset("windows-1252")), "u1", null)!!
        assertEquals("Café Radio", feed.show.title)
        assertEquals("Crème", feed.episodes.single().title)
    }

    @Test
    fun aWebPageOrRubbishIsNotAFeed() {
        assertNull(RssFeed.parse("<html><head><title>Not a feed</title></head><body/></html>".toByteArray(), "u1", null))
        assertNull(RssFeed.parse("{\"error\":\"nope\"}".toByteArray(), "u1", null))
        assertNull(RssFeed.parse(ByteArray(0), "u1", null))
    }

    @Test
    fun aFeedNeverGetsToReadFilesOrOtherLinks() {
        val xml = """<?xml version="1.0"?><!DOCTYPE rss [<!ENTITY secret SYSTEM "file:///etc/hostname">]>
            <rss><channel><title>Sneaky &secret;</title>
            <item><title>Ep</title><enclosure url="https://a.example/1.mp3" type="audio/mpeg"/></item></channel></rss>"""
        val feed = RssFeed.parse(xml.toByteArray(), "u1", null)
        // either the parser refuses the feed or the entity comes out empty, but the file's contents never show up
        assertTrue(feed == null || feed.show.title.trim() == "Sneaky")
    }

    @Test
    fun aFeedWithTheUsualMistakesIsStillRead() {
        // a blank line before the start, html words xml doesn't know, a bare &, a control character and a
        // podcast host that calls its mp3s "data": each of these alone stops a strict reader at once
        val xml = "\n  <?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<rss><channel><title>Fish &amp; Chips&nbsp;Radio</title>" +
            "<description>Caf&eacute; talk \u0003 & more &bogus;</description>" +
            "<itunes:owner><itunes:name>Harbor Folk</itunes:name></itunes:owner>" +
            "<item><title>One &ndash; Start</title><enclosure url=\"https://a.example/one 1.mp3\" type=\"application/octet-stream\"/></item>" +
            "<item><title>Cover</title><enclosure url=\"https://a.example/cover.jpg\" type=\"application/octet-stream\"/></item>" +
            "<item><title>Two</title><enclosure url=\"https://a.example/2\" type=\"\"/></item>" +
            "</channel></rss>"
        val feed = RssFeed.parse(xml.toByteArray(), "u1", null)!!
        assertEquals("Fish & Chips Radio", feed.show.title)
        assertEquals("Harbor Folk", feed.show.author)
        assertEquals("Café talk & more &bogus;", feed.show.description)
        assertEquals(listOf("One – Start", "Two"), feed.episodes.map { it.title })
        assertEquals("https://a.example/one%201.mp3", feed.episodes.first().audioUrl)
        assertEquals("audio/mpeg", feed.episodes.first().mimeType)
    }

    @Test
    fun aMailAddressIsNotShownAsTheAuthor() {
        fun authorOf(tag: String) = RssFeed.parse(
            "<rss><channel><title>T</title>$tag<item><title>E</title><enclosure url=\"https://a.example/1.mp3\"/></item></channel></rss>".toByteArray(),
            "u1", null,
        )!!.show.author
        assertEquals("Jane Doe", authorOf("<managingEditor>jane@example.com (Jane Doe)</managingEditor>"))
        assertEquals("", authorOf("<managingEditor>jane@example.com</managingEditor>"))
        assertEquals("Real Name", authorOf("<author>x@y.z (Nope)</author><itunes:author>Real Name</itunes:author>"))
    }

    @Test
    fun readsAnOpmlExport() {
        val outlines = Opml.parse(FakeHost.resource("followed.opml"))
        assertEquals(
            listOf("Tidepool Radio" to "https://feeds.example/tidepool.xml", "The Morning Ferry" to "https://feeds.example/ferry.xml"),
            outlines.map { it.title to it.feedUrl },
        )
        assertTrue(Opml.parse("not xml at all".toByteArray()).isEmpty())
    }
}

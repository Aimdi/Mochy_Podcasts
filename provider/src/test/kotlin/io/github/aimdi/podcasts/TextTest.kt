package io.github.aimdi.podcasts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextTest {

    @Test
    fun turnsShowNotesIntoPlainWords() {
        assertEquals("Hello world & co.", Text.plain("<p>Hello <a href=\"https://x.example\">world</a> &amp; co.</p>"))
        assertEquals("one\ntwo", Text.plain("one<br>two"))
        assertEquals("“quoted” – it’s", Text.plain("&ldquo;quoted&rdquo; &#8211; it&#x2019;s"))
        assertEquals("abc", Text.plain("abcdef", maxChars = 3))
        assertNull(Text.plain("  <p> </p> "))
        assertNull(Text.plain(null))
    }

    @Test
    fun readsLengths() {
        assertEquals(3723, Text.durationSeconds("1:02:03"))
        assertEquals(125, Text.durationSeconds("2:05"))
        assertEquals(1805, Text.durationSeconds("1805"))
        assertEquals(1805, Text.durationSeconds(" 1805.4 "))
        assertNull(Text.durationSeconds("soon"))
        assertNull(Text.durationSeconds("0"))
        assertNull(Text.durationSeconds(""))
    }

    @Test
    fun readsDates() {
        val expected = Text.dateMillis("2025-06-03T09:00:00Z")!!
        assertEquals(expected, Text.dateMillis("Tue, 03 Jun 2025 09:00:00 +0000"))
        assertEquals(expected, Text.dateMillis("Tue, 3 Jun 2025 09:00:00 GMT"))
        assertEquals(expected, Text.dateMillis("3 June 2025 11:00 +02:00"))
        assertEquals(expected, Text.dateMillis("Tue, 03 Jun 2025 05:00:00 EDT"))
        assertEquals(expected, Text.dateMillis("03 Jun 25 09:00:00 Z"))
        assertEquals(2025, Text.yearOf(expected))
        assertNull(Text.dateMillis("next Tuesday"))
        assertNull(Text.dateMillis(null))
    }

    @Test
    fun worksOutWhatKindOfFileAnEpisodeIs() {
        assertEquals("audio/mpeg", Text.mimeType("audio/mp3", "https://a.example/x"))
        assertEquals("audio/mp4", Text.mimeType(null, "https://a.example/x.m4a?token=1"))
        assertEquals("audio/mpeg", Text.mimeType("application/octet-stream", "https://a.example/x.mp3"))
        assertEquals("video/mp4", Text.mimeType("video/mp4", "https://a.example/x"))
        assertEquals("MP3", Text.codecLabel("audio/mpeg"))
    }

    @Test
    fun asksApplesPictureServerForABiggerPicture() {
        assertEquals(
            "https://is1-ssl.mzstatic.com/image/thumb/Podcasts/v4/aa/1/art.jpg/600x600bb.jpg",
            Text.artwork("https://is1-ssl.mzstatic.com/image/thumb/Podcasts/v4/aa/1/art.jpg/170x170bb.png"),
        )
        assertEquals("https://img.example/cover-55x55.png", Text.artwork("https://img.example/cover-55x55.png"))
        assertNull(Text.artwork("not a link"))
    }

    @Test
    fun findsTheShowNumberInAnApplePodcastsLink() {
        assertEquals(1200361736L, AppleDirectory.showIdIn("https://podcasts.apple.com/us/podcast/the-daily/id1200361736?i=1000"))
        assertEquals(1200361736L, AppleDirectory.showIdIn(" 1200361736 "))
        assertNull(AppleDirectory.showIdIn("https://feeds.example/show/id1200361736"))
        assertEquals(121664449L, AppleDirectory.artistIdIn("https://podcasts.apple.com/us/artist/the-new-york-times/121664449?uo=2"))
    }

    @Test
    fun aCacheForgetsWhatIsOldAndWhatIsOverTheLimit() {
        var clock = 0L
        val cache = Remembered<String, Int>(2, 1000) { clock }
        cache.put("a", 1)
        cache.put("b", 2)
        assertEquals(1, cache.get("a"))
        cache.put("c", 3)
        assertNull(cache.get("b"))
        clock = 2000
        assertNull(cache.get("a"))
    }

    @Test
    fun audioLinksStaySecureToTheEnd() {
        assertEquals(
            "https://open.live.bbc.co.uk/mediaselector/6/redir/version/2.0/mediaset/audio-nondrm-download-rss-low/proto/https/vpid/p0ps15m2.mp3",
            Text.secureAudio("http://open.live.bbc.co.uk/mediaselector/6/redir/version/2.0/mediaset/audio-nondrm-download-rss-low/proto/http/vpid/p0ps15m2.mp3"),
        )
        assertEquals("https://cdn.example/proto/http/a.mp3", Text.secureAudio("http://cdn.example/proto/http/a.mp3"))
        assertEquals("https://dts.podtrac.com/redirect.mp3/x.example/a.mp3", Text.secureAudio("https://dts.podtrac.com/redirect.mp3/x.example/a.mp3"))
    }
}

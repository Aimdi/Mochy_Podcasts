package io.github.aimdi.podcasts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenDirectoriesTest {

    // shaped like fyyd's and gpodder's real answers
    private fun fyyd(vararg titles: String) = """{"status":1,"msg":"ok","data":[""" + titles.mapIndexed { i, t ->
        """{"title":"$t","author":"A$i","xmlURL":"https://feeds.example/f$i.xml","layoutImageURL":"https://img.example/$i.jpg","description":"d","htmlURL":"https://site.example/$i"}"""
    }.joinToString(",") + "]}"

    private fun gpodder(vararg titles: String) = "[" + titles.mapIndexed { i, t ->
        """{"url":"https://gp.example/g$i.xml","title":"$t","author":"G","logo_url":"https://img.example/g$i.png","description":"d","website":"https://g.example","subscribers":${100 - i}}"""
    }.joinToString(",") + "]"

    @Test
    fun theShowNamedLikeWhatWasTypedComesFirst() {
        val asked = ArrayList<String>()
        val dirs = OpenDirectories { url ->
            asked += url
            if ("fyyd" in url) fyyd("Cybernation", "Lage der Nation - der Politik-Podcast", "Käpt'ns Dinner") else null
        }
        val found = dirs.searchShows("lage der nation", 10)
        assertEquals("Lage der Nation - der Politik-Podcast", found.first().title)
        assertEquals("https://feeds.example/f1.xml", found.first().feedUrl)
        // fyyd had it, so gpodder isn't asked
        assertEquals(1, asked.size)
    }

    @Test
    fun gpodderHelpsWhenFyyddoesNotKnowTheName() {
        val dirs = OpenDirectories { url ->
            when {
                "fyyd" in url -> fyyd("Something Else", "Another One")
                "gpodder" in url -> gpodder("Radiolab", "Radiolab", "Radiolab for Kids")
                else -> null
            }
        }
        val found = dirs.searchShows("radiolab", 10)
        assertEquals(listOf("Radiolab", "Radiolab for Kids", "Something Else", "Another One"), found.map { it.title })
        assertEquals("https://gp.example/g0.xml", found.first().feedUrl)
    }

    @Test
    fun nothingUsableIsNothing() {
        assertTrue(OpenDirectories { null }.searchShows("x", 10).isEmpty())
        assertTrue(OpenDirectories { "not json" }.searchShows("x", 10).isEmpty())
        // a row without a feed link can't be listened to
        assertTrue(OpenDirectories { if ("fyyd" in it) """{"data":[{"title":"No feed"}]}""" else "[]" }.searchShows("x", 10).isEmpty())
    }
}

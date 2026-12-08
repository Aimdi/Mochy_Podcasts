// the episodes Podcasts handed to Mochy as a service's songs, kept so one can play again at once after a restart
package io.github.aimdi.podcasts

/**
 * Next to the music catalog Mochy plays an episode by asking for its title, show and length, and a source gets twelve
 * seconds to answer. Reading a big show's feed again after a restart can take longer than that on a slow connection,
 * so each episode handed out is written down here with its audio link: show key and title in, episode out.
 * Mochy runs a community pack in a process that can't write files, so this lives in the module's key-value storage,
 * as one value: the most recent few hundred episodes, small enough to cross from the sandbox in one go.
 */
internal class EpisodeMemo(
    private val load: () -> String?,
    private val store: (String) -> Unit,
    private val maxEntries: Int = 300,
) {

    class Kept(val showTitle: String, val episode: Episode)

    private val byKey = object : LinkedHashMap<String, Kept>(64, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>?): Boolean = size > maxEntries
    }
    private var read = false
    private var changed = false

    @Synchronized
    fun put(show: Show, episode: Episode) {
        readOnce()
        val key = keyOf(show.key, episode.title)
        val old = byKey[key]?.episode
        if (old == episode) return
        // moved to the end, so the ones handed out longest ago are the first to go
        byKey.remove(key)
        byKey[key] = Kept(show.title, episode)
        changed = true
    }

    /** the episode of [showKey] called [title], unless its length is known and differs from [seconds] */
    @Synchronized
    fun find(showKey: String, title: String, seconds: Long?): Kept? {
        readOnce()
        val kept = byKey[keyOf(showKey, title)] ?: return null
        val length = kept.episode.durationSec
        if (seconds != null && length != null && kotlin.math.abs(length - seconds) > 3) return null
        return kept
    }

    @Synchronized
    fun save() {
        if (!changed) return
        changed = false
        runCatching {
            val text = byKey.values.joinToString("\n") { kept ->
                val e = kept.episode
                listOf(e.showKey, kept.showTitle, e.id, e.title, e.audioUrl, e.mimeType, e.durationSec?.toString().orEmpty(),
                    e.publishedMs?.toString().orEmpty(), e.link.orEmpty())
                    .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ') }
            }
            store(text)
        }
    }

    private fun readOnce() {
        if (read) return
        read = true
        runCatching {
            load()?.lineSequence()?.forEach { line ->
                val f = line.split('\t')
                if (f.size < 9 || f[0].isEmpty() || f[4].isEmpty()) return@forEach
                val episode = Episode(
                    id = f[2],
                    showKey = f[0],
                    title = f[3],
                    audioUrl = f[4],
                    mimeType = f[5].ifEmpty { "audio/mpeg" },
                    durationSec = f[6].toIntOrNull(),
                    publishedMs = f[7].toLongOrNull(),
                    link = f[8].ifEmpty { null },
                )
                byKey[keyOf(episode.showKey, episode.title)] = Kept(f[1], episode)
            }
        }
    }

    private fun keyOf(showKey: String, title: String) = showKey + "|" + Text.nameKey(title)
}

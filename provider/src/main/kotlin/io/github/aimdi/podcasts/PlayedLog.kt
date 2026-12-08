// the episodes played lately, newest first: what Mochy reads as Podcasts' listening history
package io.github.aimdi.podcasts

/**
 * Mochy asks Podcasts for an episode's audio each time one starts, which is the only moment the pack learns what is
 * being listened to. Those are written down here (just which episode and when), so Home can offer more of the shows
 * you're in the middle of. Kept in the module's storage, the last [max] only.
 */
internal class PlayedLog(
    private val load: () -> String?,
    private val store: (String) -> Unit,
    private val now: () -> Long,
    private val max: Int = 50,
) {
    data class Play(val showKey: String, val episodeId: String, val title: String, val atMs: Long)

    private var plays: MutableList<Play>? = null

    @Synchronized
    fun played(episode: Episode) {
        val list = all()
        list.removeAll { it.episodeId == episode.id }
        list.add(0, Play(episode.showKey, episode.id, episode.title, now()))
        while (list.size > max) list.removeAt(list.size - 1)
        runCatching {
            store(list.joinToString("\n") { p -> listOf(p.showKey, p.episodeId, p.atMs.toString(), p.title.replace('\t', ' ').replace('\n', ' ')).joinToString("\t") })
        }
    }

    @Synchronized
    fun recent(limit: Int): List<Play> = all().take(limit)

    private fun all(): MutableList<Play> = plays ?: ArrayList<Play>().also { list ->
        runCatching {
            load()?.lineSequence()?.forEach { line ->
                val f = line.split('\t')
                if (f.size >= 4 && f[0].isNotEmpty() && Ids.isEpisodeId(f[1])) list += Play(f[0], f[1], f[3], f[2].toLongOrNull() ?: 0L)
            }
        }
        plays = list
    }
}

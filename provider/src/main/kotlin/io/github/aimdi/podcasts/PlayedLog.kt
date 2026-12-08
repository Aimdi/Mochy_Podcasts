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
    /** what's kept of the show too, so the library can list a show you only listened to after a restart, cover and all */
    data class Play(
        val showKey: String,
        val episodeId: String,
        val title: String,
        val atMs: Long,
        val showTitle: String? = null,
        val showAuthor: String? = null,
        val showImage: String? = null,
    )

    private var plays: MutableList<Play>? = null

    @Synchronized
    fun played(episode: Episode, show: Show? = null) {
        val list = all()
        list.removeAll { it.episodeId == episode.id }
        val named = show?.takeIf { it.key == episode.showKey && it.title.isNotBlank() }
        list.add(0, Play(episode.showKey, episode.id, episode.title, now(), named?.title, named?.author?.takeIf { it.isNotBlank() }, named?.image))
        while (list.size > max) list.removeAt(list.size - 1)
        runCatching {
            store(list.joinToString("\n") { p ->
                listOf(p.showKey, p.episodeId, p.atMs.toString(), p.title, p.showTitle.orEmpty(), p.showAuthor.orEmpty(), p.showImage.orEmpty())
                    .joinToString("\t") { it.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ') }
            })
        }
    }

    @Synchronized
    fun recent(limit: Int): List<Play> = all().take(limit)

    private fun all(): MutableList<Play> = plays ?: ArrayList<Play>().also { list ->
        runCatching {
            load()?.lineSequence()?.forEach { line ->
                val f = line.split('\t')
                if (f.size >= 4 && f[0].isNotEmpty() && Ids.isEpisodeId(f[1])) {
                    list += Play(
                        showKey = f[0],
                        episodeId = f[1],
                        title = f[3],
                        atMs = f[2].toLongOrNull() ?: 0L,
                        showTitle = f.getOrNull(4)?.ifEmpty { null },
                        showAuthor = f.getOrNull(5)?.ifEmpty { null },
                        showImage = f.getOrNull(6)?.ifEmpty { null },
                    )
                }
            }
        }
        plays = list
    }
}

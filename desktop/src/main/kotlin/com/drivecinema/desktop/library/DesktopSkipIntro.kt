package com.drivecinema.desktop.library

import com.drivecinema.app.core.database.dao.MediaDao
import com.drivecinema.app.core.player.NextEpisode
import com.drivecinema.app.core.skipintro.EpisodeSegments
import com.drivecinema.app.core.skipintro.SkipIntroEpisodes
import com.drivecinema.app.core.skipintro.SkipIntroLookup

/**
 * Milestone O on the desktop: the account menu's "Skip intro" switch and the lookup for the player. With the switch
 * off, or for a film, nothing is asked. [lookup] is the shared one (cache, rules, SkipDB then IntroDB).
 */
class DesktopSkipIntro(
    private val settings: DesktopSettings,
    private val lookup: SkipIntroLookup,
    private val mediaDao: MediaDao
) {
    fun isEnabled(): Boolean = settings.skipIntroEnabled()

    fun setEnabled(enabled: Boolean) = settings.setSkipIntroEnabled(enabled)

    /** The intro, and the credits when an episode follows, of catalog item [itemId] for a copy of [lengthMs]; null when nothing was asked. */
    suspend fun find(itemId: String, lengthMs: Long): EpisodeSegments? {
        if (!isEnabled()) return null
        val episode = SkipIntroEpisodes.forItem(mediaDao, itemId) ?: return null
        return lookup.findSegments(episode.request(lengthMs, wantsOutro = NextEpisode.find(mediaDao, itemId) != null))
    }
}

package com.drivecinema.app.core.player

import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaSourceEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerItemInfoTest {

    @Test
    fun labelsAreTakenApartIntoTheTwoTitleLines() {
        val episode = PlayerTitle.of("Avatar - The Last - S1E2 Into the Storm")
        assertEquals("Into the Storm", episode.title)
        assertEquals("Avatar - The Last · S1 E2", episode.eyebrow)
        assertEquals("Episode 4", PlayerTitle.of("Dark - S2E4").title)
        val film = PlayerTitle.of("Mission - Impossible")
        assertEquals("Mission - Impossible", film.title)
        assertNull(film.eyebrow)
    }

    @Test
    fun theInfoDescribesTheCopyAndLeavesOutWhatIsUnknown() {
        val item = MediaItemEntity("e2", MediaType.EPISODE, "Into the Storm", parentFolderId = "s", seasonNumber = 1, episodeNumber = 2, runtimeSeconds = 1380)
        val copy = MediaSourceEntity("k", "e2", SourceKind.DRIVE, sizeBytes = 1_288_490_189, widthPx = 1920, heightPx = 1080, videoCodec = "H.264", durationMs = 1_320_000)
        val info = PlayerItemInfo.of(item, "Avatar", "/series.jpg", copy)
        assertEquals("22 min · 1080p", info.lengthLine)
        assertEquals("1080p · H.264 · Google Drive", info.shortLine)
        assertEquals("1.2 GB", info.size)
        assertEquals("/series.jpg", info.picturePath)

        val bare = PlayerItemInfo.of(item, null, null, null)
        assertEquals("23 min", bare.lengthLine)
        assertNull(bare.shortLine)
        assertEquals("S1 E2", bare.titles.eyebrow)
    }
}

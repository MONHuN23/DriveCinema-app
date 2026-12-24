package com.drivecinema.app.core.browse

import com.drivecinema.app.core.database.dao.ContinueWatchingItem
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** FEAT-022: which video a card's preview plays, and from where. */
class CardPreviewsTest {
    private val film = TitleCard(movie = MediaItemEntity("m", MediaType.MOVIE, "Film", runtimeSeconds = 6000, parentFolderId = "f"))
    private val episode = TitleCard(resume = ContinueWatchingItem("e2", "Show", MediaType.EPISODE, null, null, 840_000, 1_380_000, 5, "s", "S1E2"))

    @Test
    fun aFilmOrWhatWasStartedPlaysAndASeriesDoesNot() {
        assertEquals("m", CardPreviews.itemId(film))
        assertEquals("e2", CardPreviews.itemId(episode))
        assertNull(CardPreviews.itemId(TitleCard(series = SeriesEntity("s", "Show"))))
    }

    @Test
    fun aNewFilmStartsATenthInAndAStartedOneWhereItWasLeft() {
        assertEquals(600_000L, CardPreviews.startMs(film, resumeMs = 0))
        assertEquals(90_000L, CardPreviews.startMs(film, resumeMs = 90_000))
        assertEquals("its length isn't known", 0L, CardPreviews.startMs(episode, resumeMs = 0))
    }
}

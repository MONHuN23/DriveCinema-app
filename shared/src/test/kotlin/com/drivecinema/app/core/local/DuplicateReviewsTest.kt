package com.drivecinema.app.core.local

import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class DuplicateReviewsTest {
    @Test
    fun aFilesNameAndFolderAreReadFromBothKindsOfAddress() {
        val android = "content://com.android.externalstorage.documents/tree/primary%3AMovies/document/primary%3AMovies%2FSeries%2FNight%20Harbour%2Fpart%204.mkv"
        assertEquals("part 4.mkv", DuplicateReviews.fileName(android))
        assertEquals("Series › Night Harbour", DuplicateReviews.folder(android))
        assertEquals("Dune.mkv", DuplicateReviews.fileName("file:///D:/Films/Dune.mkv"))
        assertEquals("Films", DuplicateReviews.folder("file:///D:/Films/Dune.mkv"))
        assertEquals("", DuplicateReviews.folder("file:///D:/Dune.mkv"))
    }

    @Test
    fun anEpisodeIsNamedAfterItsSeries() {
        val episode = MediaItemEntity("e4", MediaType.EPISODE, "Salt", parentFolderId = "f", seasonNumber = 2, episodeNumber = 4, seriesId = "s")
        val candidate = DuplicateReviews.candidate(episode, SeriesEntity("s", "Night Harbour", posterPath = "/p.jpg"))
        assertEquals("Night Harbour S02E04", candidate.label)
        assertEquals("Season 2, episode 4", candidate.detail)
        assertEquals("/p.jpg", candidate.posterPath)
    }
}

package com.drivecinema.app.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class MediaDaoLibraryTest {

    private lateinit var db: DriveCinemaDatabase

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, DriveCinemaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun closeDb() {
        db.close()
    }

    /** A show is listed only while it has a playable episode, so every test show gets one. */
    private suspend fun seriesWithEpisodes(vararg series: SeriesEntity) {
        db.mediaDao().insertSeries(series.toList())
        db.mediaDao().insertMediaItems(series.map {
            MediaItemEntity(id = "ep-${it.id}", type = MediaType.EPISODE, title = "Pilot", parentFolderId = it.id, seriesId = it.id, seasonNumber = 1, episodeNumber = 1)
        })
    }

    @Test
    fun aDeletedFilmIsNotListed() = runBlocking {
        val mediaDao = db.mediaDao()

        mediaDao.insertMediaItems(
            listOf(
                MediaItemEntity(id = "m1", type = MediaType.MOVIE, title = "Dune", parentFolderId = "f1", isDeleted = false),
                MediaItemEntity(id = "m2", type = MediaType.MOVIE, title = "Dune 1984", parentFolderId = "f1", isDeleted = true)
            )
        )

        val results = mediaDao.getAllMoviesFlow().first()
        assertEquals(1, results.size)
        assertEquals("m1", results[0].id)
    }

    @Test
    fun aShowWithNoPlayableEpisodeIsNotListed() = runBlocking {
        // Found on the device: after a show folder was merged into another on Drive, its empty row still showed up.
        val mediaDao = db.mediaDao()
        seriesWithEpisodes(SeriesEntity(id = "kept", title = "Westworld", year = 2016))
        mediaDao.insertSeries(listOf(SeriesEntity(id = "emptied", title = "Westworld", year = 2016)))
        mediaDao.insertMediaItems(listOf(
            MediaItemEntity(id = "gone", type = MediaType.EPISODE, title = "E1", parentFolderId = "emptied", seriesId = "emptied", isDeleted = true)
        ))

        assertEquals(listOf("kept"), mediaDao.getAllSeriesFlow().first().map { it.id })
    }
}

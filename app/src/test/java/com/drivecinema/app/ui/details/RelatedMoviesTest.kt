package com.drivecinema.app.ui.details

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.relatedTitles
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class RelatedMoviesTest {

    private fun film(id: String, title: String, genres: String?, rating: Double? = null) = MediaItemEntity(
        id = id, type = MediaType.MOVIE, title = title, genres = genres, voteAverage = rating, parentFolderId = "films"
    )

    @Test
    fun aSequelComesFirstThenSharedGenresAndUnrelatedFilmsAreLeftOut() {
        val dune = film("dune", "Dune Part One", "Science Fiction, Adventure")
        val library = listOf(
            dune,
            film("comedy", "The Party", "Comedy"),
            film("one", "Arrival", "Science Fiction", rating = 7.9),
            film("both", "Interstellar", "Adventure, Science Fiction", rating = 8.4),
            film("sequel", "Dune Part Two", null),
            film("part", "Some Other Part", null)
        )

        assertEquals(listOf("sequel", "both", "one"), relatedTitles(TitleCard(dune), filmCards(library)).map { it.movie?.id })
    }

    @Test
    fun atMostTwelveAreOffered() {
        val movie = film("m", "Alpha", "Drama")
        val library = (1..20).map { film("f$it", "Film number $it", "Drama") }

        assertEquals(12, relatedTitles(TitleCard(movie), filmCards(library)).size)
    }
}

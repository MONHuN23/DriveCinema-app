package com.drivecinema.app.core.metadata

import com.drivecinema.app.core.browse.TitleKeys
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.browse.catalogEntries
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.seriesCards
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.ui.player.WatchState
import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogClassifierTest {

    private fun film(
        title: String, genres: String?, language: String? = null, countries: String? = null, year: Int? = null, rating: Double? = null
    ) = MediaItemEntity(
        id = title, type = MediaType.MOVIE, title = title, parentFolderId = "films", genres = genres, year = year,
        voteAverage = rating, originalLanguage = language, originCountry = countries
    )

    private val library = listOf(
        film("Spirited Away", "Animation, Family, Fantasy", language = "ja", year = 2001, rating = 8.5),
        film("tangled", "Animation, Family", language = "en", countries = "US", year = 2010, rating = 7.6),
        film("Heat", "Crime, Drama", language = "en", year = 1995, rating = 7.9),
        film("Ikiru", "Drama", language = "ja", countries = "JP", year = 1952, rating = 8.3),
        film("Home Video", null)
    )
    private val entries = catalogEntries(filmCards(library, mapOf(
        TitleKeys.film("Heat") to TitleProgress(WatchState.WATCHED), TitleKeys.film("tangled") to TitleProgress(WatchState.IN_PROGRESS)
    )))

    private fun titles(filter: CatalogFilter) = CatalogClassifier.apply(entries, filter).map { it.title }

    @Test
    fun animeIsJapaneseAnimation() {
        fun format(title: String = "X", genres: String? = "Animation, Comedy", language: String? = null, countries: String? = null) =
            CatalogClassifier.formatOf(title, genres, language, countries)
        assertEquals(FormatCategory.ANIME, format(language = "ja"))
        assertEquals(FormatCategory.ANIME, format(language = "JA"))
        assertEquals("a co-production", FormatCategory.ANIME, format(language = "en", countries = "US, JP"))
        assertEquals("the folder's tag, before the origin is known", FormatCategory.ANIME, format(title = "One Piece Anime"))
        assertEquals(FormatCategory.ANIMATION, format(language = "en", countries = "US"))
        assertEquals("origin not known yet", FormatCategory.ANIMATION, format())
        assertEquals("Japanese, not animated", FormatCategory.LIVE_ACTION, format(genres = "Drama", language = "ja", countries = "JP"))
        assertEquals("no genres yet", FormatCategory.ALL, format(genres = " ", language = "ja"))
        assertEquals(FormatCategory.ALL, format(genres = null))
    }

    @Test
    fun seriesAreClassifiedTheSameWay() {
        val shows = listOf(
            SeriesEntity(id = "op", title = "One Piece", genres = "Action & Adventure, Animation", originCountry = "JP"),
            SeriesEntity(id = "bb", title = "Brickleberry", genres = "Animation, Comedy", originalLanguage = "en", originCountry = "US")
        )
        val result = catalogEntries(seriesCards(shows, mapOf(TitleKeys.series("op") to TitleProgress(WatchState.WATCHED))))
        assertEquals(listOf(FormatCategory.ANIME, FormatCategory.ANIMATION), result.map { it.format })
        assertEquals(listOf(WatchState.WATCHED, WatchState.NOT_STARTED), result.map { it.watchState })
    }

    @Test
    fun formatsFilterAndUnenrichedTitlesOnlyShowUnderAll() {
        assertEquals(listOf("Heat", "Home Video", "Ikiru", "Spirited Away", "tangled"), titles(CatalogFilter()))
        assertEquals(listOf("Spirited Away"), titles(CatalogFilter(format = FormatCategory.ANIME)))
        assertEquals(listOf("tangled"), titles(CatalogFilter(format = FormatCategory.ANIMATION)))
        assertEquals(listOf("Heat", "Ikiru"), titles(CatalogFilter(format = FormatCategory.LIVE_ACTION)))
    }

    @Test
    fun filtersCombine() {
        assertEquals(listOf("Ikiru"), titles(CatalogFilter(genre = "Drama", watchState = WatchState.NOT_STARTED)))
        assertEquals(listOf("tangled"), titles(CatalogFilter(FormatCategory.ANIMATION, "Family", WatchState.IN_PROGRESS)))
        assertEquals(emptyList<String>(), titles(CatalogFilter(format = FormatCategory.ANIME, genre = "Crime")))
    }

    @Test
    fun watchCountsFollowTheOtherFilters() {
        val counts = CatalogClassifier.watchCounts(entries, CatalogFilter(genre = "Family", watchState = WatchState.WATCHED))
        assertEquals(mapOf(null to 2, WatchState.NOT_STARTED to 1, WatchState.IN_PROGRESS to 1, WatchState.WATCHED to 0), counts)
    }

    @Test
    fun yearAndRatingSortHighestFirstUnknownLast() {
        assertEquals(listOf("tangled", "Spirited Away", "Heat", "Ikiru", "Home Video"), titles(CatalogFilter(sort = CatalogSort.YEAR)))
        assertEquals(listOf("Spirited Away", "Ikiru", "Heat", "tangled", "Home Video"), titles(CatalogFilter(sort = CatalogSort.RATING)))
    }

    @Test
    fun genreFacetsAreByCountThenName() {
        assertEquals(
            listOf("Animation" to 2, "Drama" to 2, "Family" to 2, "Crime" to 1, "Fantasy" to 1),
            CatalogClassifier.genreFacets(entries).map { it.genre to it.count }
        )
        assertEquals(emptyList<GenreFacet>(), CatalogClassifier.genreFacets(emptyList()))
    }
}

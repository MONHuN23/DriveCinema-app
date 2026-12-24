package com.drivecinema.app.ui.navigation

import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.TmdbCollectionEntity
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import com.drivecinema.app.ui.player.WatchState
import kotlinx.coroutines.flow.MutableStateFlow

/** FEAT-017: four films of one collection (two watched) between two others, for the navigation tests. */
class NavTestCollections {
    private fun film(id: String, title: String, year: Int, collectionId: Int? = 10) = MediaItemEntity(
        id, MediaType.MOVIE, title, year = year, runtimeSeconds = 8000, parentFolderId = "films", tmdbId = id.hashCode(), collectionId = collectionId,
        releaseDate = "$year-07-01", genres = "Action"
    )

    val actionsPlayed = mutableListOf<String>()
    val actions = LibraryActions(play = { id, _, _ -> actionsPlayed += id }, pairTv = {})
    val home = MutableStateFlow(
        MobileHomeUiState(
            movies = listOf(
                film("alien", "Alien", 1979, null), film("far", "Far From Home", 2019), film("home", "Homecoming", 2017),
                film("new", "Brand New Day", 2026), film("way", "No Way Home", 2021), film("zodiac", "Zodiac", 2007, null)
            ),
            progress = listOf("home", "far").associate { "film:$it" to TitleProgress(WatchState.WATCHED, note = "Watched") },
            tmdbCollections = listOf(TmdbCollectionEntity(10, "Spider-Man Collection", overview = "Peter Parker grows up."))
        )
    )
}

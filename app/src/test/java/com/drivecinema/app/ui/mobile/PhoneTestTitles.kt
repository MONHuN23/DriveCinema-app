package com.drivecinema.app.ui.mobile

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity

/** Titles and recorded card actions for the phone screens' tests. */
internal fun phoneFilm(title: String, rating: Double? = null, genres: String? = null, overview: String? = null, progress: TitleProgress = TitleProgress()) = TitleCard(
    movie = MediaItemEntity(
        id = title, type = MediaType.MOVIE, title = title, parentFolderId = "f", voteAverage = rating, genres = genres, overview = overview,
        backdropPath = "/$title.jpg"
    ),
    progress = progress
)

internal fun phoneSeries(title: String, genres: String? = null) = TitleCard(series = SeriesEntity(id = title, title = title, genres = genres))

/** What was done, in order: "open:Dune", "play:Dark". */
internal fun recordingActions(done: MutableList<String>, withTv: Boolean = false) = PhoneTitleActions(
    open = { done += "open:${it.title}" },
    play = { done += "play:${it.title}" },
    playOnTv = if (withTv) { { done += "tv:${it.title}" } } else null,
    quickLook = { done += "look:${it.title}" }
)

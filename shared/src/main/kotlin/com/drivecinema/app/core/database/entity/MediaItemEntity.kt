package com.drivecinema.app.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MediaType {
    MOVIE,
    EPISODE
}

@Entity(
    tableName = "media_items",
    indices = [
        Index("parentFolderId"),
        Index("type"),
        Index("title"),
        Index("isDeleted")
    ]
)
data class MediaItemEntity(
    @PrimaryKey val id: String,
    val type: MediaType,
    val title: String,
    val year: Int? = null,
    val runtimeSeconds: Int? = null,
    val driveFileId: String = id,
    val parentFolderId: String,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val seriesId: String? = null,
    val tmdbId: Int? = null,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String? = null,
    val genres: String? = null,
    val voteAverage: Double? = null,
    val voteCount: Int? = null,
    /** TMDB's ISO 639-1 code ("ja"); null = not known yet (FEAT-001, schema v6). */
    val originalLanguage: String? = null,
    /** ISO 3166-1 codes, comma-separated ("US,JP"). */
    val originCountry: String? = null,
    /** "1999-03-31", for the release order within a collection (FEAT-017, schema v7). */
    val releaseDate: String? = null,
    /** The film's TMDB collection (`tmdb_collections`); null = in none, or not known yet. */
    val collectionId: Int? = null,
    /** The [tmdbId] whose `/movie/{id}` answer is stored here; another value, or null, means it has to be asked. */
    val detailsTmdbId: Int? = null,
    val isDeleted: Boolean = false,
    val lastSyncedAt: Long = System.currentTimeMillis()
)

package com.drivecinema.app.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A TMDB film collection ("The Matrix Collection") that a film in the catalog belongs to (FEAT-017, schema v7). */
@Entity(tableName = "tmdb_collections")
data class TmdbCollectionEntity(
    @PrimaryKey val collectionId: Int,
    val name: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String? = null,
    /** When TMDB was asked for [overview]; null = not yet. */
    val overviewCheckedAt: Long? = null
)

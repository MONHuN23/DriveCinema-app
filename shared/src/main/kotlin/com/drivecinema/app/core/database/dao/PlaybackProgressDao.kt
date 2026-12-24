package com.drivecinema.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.drivecinema.app.core.database.entity.PlaybackProgressEntity
import com.drivecinema.app.core.player.PlaybackProgressRules

@Dao
interface PlaybackProgressDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(progress: PlaybackProgressEntity)

    @Query("SELECT * FROM playback_progress WHERE mediaItemId = :mediaItemId LIMIT 1")
    suspend fun getProgress(mediaItemId: String): PlaybackProgressEntity?

    /** Whether the title of the copy [sourceKey] is watched, by the copy played last; null: never played. */
    @Query("""
        SELECT isCompleted FROM playback_progress
        WHERE mediaItemId = :sourceKey OR mediaItemId IN (
            SELECT sourceKey FROM media_sources
            WHERE mediaItemId = (SELECT mediaItemId FROM media_sources WHERE sourceKey = :sourceKey)
        )
        ORDER BY lastWatchedAt DESC
        LIMIT 1
    """)
    suspend fun isWatched(sourceKey: String): Boolean?

    /** What the players save: a watched title that is only looked into again stays watched (BUG-040). */
    suspend fun savePlayed(progress: PlaybackProgressEntity) {
        val isShort = !progress.isCompleted && progress.positionMs < PlaybackProgressRules.REWATCH_AFTER_MS
        if (isShort && isWatched(progress.mediaItemId) == true) return
        saveProgress(progress)
    }
}

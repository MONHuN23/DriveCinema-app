package com.drivecinema.app.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A list the user made (FEAT-016, schema v7). The Watchlist has no row: it is always there, as [WATCHLIST_ID].
 * A deleted list keeps its row ([deletedAt]), so the deletion reaches the user's other devices.
 */
@Entity(tableName = "user_lists")
data class UserListEntity(
    @PrimaryKey val listId: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null
) {
    companion object {
        const val WATCHLIST_ID = "watchlist"
    }
}

/**
 * A title on a list, by a key every device understands (`ListKeys`), never by a catalog row: re-crawls, folder
 * switches and signing out don't touch lists. A removed title keeps its row ([removedAt]) for the other devices.
 */
@Entity(tableName = "list_items", primaryKeys = ["listId", "itemKey"])
data class ListItemEntity(
    val listId: String,
    val itemKey: String,
    val addedAt: Long,
    val updatedAt: Long,
    val removedAt: Long? = null
)

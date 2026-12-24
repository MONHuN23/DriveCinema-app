package com.drivecinema.app.core.lists

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.database.dao.MediaDao
import com.drivecinema.app.core.database.dao.UserListDao
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.devicesync.DeviceSyncIdentity

/** What the user does with their lists (FEAT-016). Works offline and signed out; `DeviceSync` shares the result. */
class UserLists(private val dao: UserListDao, private val clock: () -> Long = System::currentTimeMillis) {

    /** Puts [card]'s film or series on a list, or takes it off. */
    suspend fun setOnList(listId: String, card: TitleCard, onList: Boolean) {
        val keys = ListKeys.of(card)
        if (keys.isNotEmpty()) dao.setOnList(listId, keys, onList, clock())
    }

    /** The new list's ID, or null when [name] is blank. Two lists may have the same name. */
    suspend fun create(name: String): String? {
        val clean = cleanName(name) ?: return null
        val now = clock()
        val listId = "u_" + DeviceSyncIdentity.newDeviceId()
        dao.saveLists(listOf(UserListEntity(listId, clean, createdAt = now, updatedAt = now)))
        return listId
    }

    /** False when [name] is blank or there is no such list (the Watchlist can't be renamed). */
    suspend fun rename(listId: String, name: String): Boolean {
        val clean = cleanName(name) ?: return false
        return dao.rename(listId, clean, clock())
    }

    /** Does nothing for the Watchlist. */
    suspend fun delete(listId: String) = dao.delete(listId, clock())

    /**
     * Titles listed before TMDB knew them get their TMDB key too, with the same times, so they stay on the list when
     * their file is replaced.
     */
    suspend fun addTmdbKeys(mediaDao: MediaDao) {
        val rows = dao.allItems().groupBy { it.itemKey }
        if (rows.isEmpty()) return
        val titles = mediaDao.getAllMovies().map { ListKeys.of(it) } + mediaDao.getAllSeries().map { ListKeys.of(it) }
        val added = titles.filter { it.size > 1 }.flatMap { keys -> rows[keys.last()].orEmpty().map { it.copy(itemKey = keys.first()) } }
        dao.merge(emptyList(), added)
    }

    private fun cleanName(name: String): String? = name.trim().take(MAX_NAME_LENGTH).trim().ifEmpty { null }

    companion object {
        const val MAX_NAME_LENGTH = 80
    }
}

package com.drivecinema.app.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.lists.ListKeys
import com.drivecinema.app.core.lists.ListMerge
import kotlinx.coroutines.flow.Flow

/** The user's lists (FEAT-016). It never deletes a row: what was removed or deleted is only marked. */
@Dao
interface UserListDao {
    /** Every list, deleted ones too: `titleLists` decides what is shown. */
    @Query("SELECT * FROM user_lists")
    fun listsFlow(): Flow<List<UserListEntity>>

    /** Every title of every list, removed ones too. */
    @Query("SELECT * FROM list_items")
    fun itemsFlow(): Flow<List<ListItemEntity>>

    /** Another value after each change; null while there are no lists. A sum: one row from a fast clock would hide the rest from a maximum. */
    @Query("SELECT SUM(at) FROM (SELECT updatedAt AS at FROM user_lists UNION ALL SELECT updatedAt AS at FROM list_items)")
    fun lastChangeFlow(): Flow<Long?>

    @Query("SELECT * FROM user_lists")
    suspend fun allLists(): List<UserListEntity>

    @Query("SELECT * FROM list_items")
    suspend fun allItems(): List<ListItemEntity>

    @Query("SELECT * FROM user_lists WHERE listId = :listId")
    suspend fun getList(listId: String): UserListEntity?

    @Query("SELECT MAX(updatedAt) FROM list_items WHERE listId = :listId")
    suspend fun lastItemChange(listId: String): Long?

    @Query("SELECT * FROM list_items WHERE listId = :listId AND itemKey IN (:itemKeys)")
    suspend fun getItems(listId: String, itemKeys: List<String>): List<ListItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLists(lists: List<UserListEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveItems(items: List<ListItemEntity>)

    /**
     * Puts a title on a list or takes it off, under each of its [itemKeys]. The new time is always later than the
     * stored ones, so quick taps, and a device whose clock is ahead, can't win over this change. Taking it off also
     * takes off the TMDB keys it had before (BUG-016); only its file or folder says they were its own.
     */
    @Transaction
    suspend fun setOnList(listId: String, itemKeys: List<String>, onList: Boolean, now: Long) {
        val stored = getItems(listId, itemKeys)
        val newest = stored.reduceOrNull { a, b -> if (ListMerge.wins(b, a)) b else a }
        if ((newest != null && newest.removedAt == null) == onList) return
        val at = if (newest == null) now else maxOf(now, newest.updatedAt + 1)
        val changes = stored.filterNot { ListKeys.isTmdb(it.itemKey) }.map(ListKeys::changeOf)
        val oldKeys = if (onList || changes.isEmpty()) emptyList() else allItems()
            .filter { it.listId == listId && it.removedAt == null && ListKeys.isTmdb(it.itemKey) && ListKeys.changeOf(it) in changes }
            .map { it.itemKey }
        saveItems((itemKeys + oldKeys).distinct().map { ListItemEntity(listId, it, addedAt = at, updatedAt = at, removedAt = if (onList) null else at) })
    }

    /** Renames a list; false when there is no such list. */
    @Transaction
    suspend fun rename(listId: String, name: String, now: Long): Boolean {
        val list = getList(listId) ?: return false
        saveLists(listOf(list.copy(name = name, updatedAt = maxOf(now, list.updatedAt + 1), deletedAt = null)))
        return true
    }

    /** Marks a list deleted, later than everything on it: only a title added after this brings it back. */
    @Transaction
    suspend fun delete(listId: String, now: Long) {
        val list = getList(listId) ?: return
        val at = maxOf(now, list.updatedAt + 1, lastItemChange(listId) ?: 0L)
        saveLists(listOf(list.copy(updatedAt = at, deletedAt = at)))
    }

    /**
     * Gives rows made while this device's clock was far ahead a time up to [now], in the order they were made: other
     * devices don't take them as they are (`ListMerge.isUsable`), nor later changes of the same titles (BUG-017).
     */
    @Transaction
    suspend fun repairTimes(now: Long) {
        val lists = allLists().filterNot { ListMerge.isUsable(it.updatedAt, now) }
        val items = allItems().filterNot { ListMerge.isUsable(it.updatedAt, now) }
        val repaired = (lists.map { it.updatedAt } + items.map { it.updatedAt }).distinct().sortedDescending()
            .withIndex().associate { (i, at) -> at to now - i }
        if (repaired.isEmpty()) return
        saveLists(lists.map { list ->
            val at = repaired.getValue(list.updatedAt)
            list.copy(createdAt = minOf(list.createdAt, at), updatedAt = at, deletedAt = list.deletedAt?.let { at })
        })
        saveItems(items.map { item ->
            val at = repaired.getValue(item.updatedAt)
            item.copy(addedAt = at, updatedAt = at, removedAt = item.removedAt?.let { at })
        })
    }

    /** Takes over what is newer in [lists] and [items] (from other devices), without losing a change made meanwhile. */
    @Transaction
    suspend fun merge(lists: List<UserListEntity>, items: List<ListItemEntity>) {
        val storedLists = allLists().associateBy { it.listId }
        lists.filter { ListMerge.wins(it, storedLists[it.listId]) }.takeIf { it.isNotEmpty() }?.let { saveLists(it) }
        val storedItems = allItems().associateBy { it.listId to it.itemKey }
        items.filter { ListMerge.wins(it, storedItems[it.listId to it.itemKey]) }.takeIf { it.isNotEmpty() }?.let { saveItems(it) }
    }
}

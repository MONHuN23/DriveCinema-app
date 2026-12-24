package com.drivecinema.app.ui.navigation

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.database.dao.UserListDao
import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.lists.ListActions
import com.drivecinema.app.core.lists.UserLists
import com.drivecinema.app.ui.mobile.home.MobileHomeUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

/** The real list actions over lists in memory, shown in [home] at once. */
class NavTestLists(val home: MutableStateFlow<MobileHomeUiState> = MutableStateFlow(NavTestLibrary.home)) {
    private var now = 1L

    private val dao = object : UserListDao {
        override fun listsFlow(): Flow<List<UserListEntity>> = home.map { it.userLists }
        override fun itemsFlow(): Flow<List<ListItemEntity>> = home.map { it.listItems }
        override fun lastChangeFlow(): Flow<Long?> = flowOf(null)
        override suspend fun allLists() = home.value.userLists
        override suspend fun allItems() = home.value.listItems
        override suspend fun getList(listId: String) = allLists().find { it.listId == listId }
        override suspend fun lastItemChange(listId: String) = allItems().filter { it.listId == listId }.maxOfOrNull { it.updatedAt }
        override suspend fun getItems(listId: String, itemKeys: List<String>) = allItems().filter { it.listId == listId && it.itemKey in itemKeys }
        override suspend fun saveLists(lists: List<UserListEntity>) {
            home.value = home.value.copy(userLists = home.value.userLists.filter { old -> lists.none { it.listId == old.listId } } + lists)
        }
        override suspend fun saveItems(items: List<ListItemEntity>) {
            home.value = home.value.copy(listItems = home.value.listItems.filter { old -> items.none { it.listId == old.listId && it.itemKey == old.itemKey } } + items)
        }
    }
    private val lists = UserLists(dao) { now++ }
    val actions = LibraryActions(play = { _, _, _ -> }, pairTv = {}, lists = ListActions(lists, CoroutineScope(Dispatchers.Unconfined)))

    /** Name → titles, as the screens show them. */
    val shown: List<Pair<String, List<String>>> get() = home.value.lists.map { list -> list.name to list.cards.map { it.title } }

    fun create(name: String, vararg cards: TitleCard): String = runBlocking {
        lists.create(name)!!.also { id -> cards.forEach { lists.setOnList(id, it, true) } }
    }

    fun add(listId: String, card: TitleCard) = runBlocking { lists.setOnList(listId, card, true) }
}

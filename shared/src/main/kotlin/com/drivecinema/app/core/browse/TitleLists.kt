package com.drivecinema.app.core.browse

import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.lists.ListKeys
import com.drivecinema.app.core.lists.ListMerge
import com.drivecinema.app.core.metadata.CatalogClassifier
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.metadata.CatalogSort

/** One of the user's lists with the titles on it that this library has, last added first. */
data class TitleList(
    val id: String,
    val name: String,
    val cards: List<TitleCard>,
    /** Titles on it that this library doesn't have now: deleted, or on a PC or drive that isn't connected. */
    val missingCount: Int = 0
) {
    val isWatchlist: Boolean get() = id == UserListEntity.WATCHLIST_ID

    val missingNote: String?
        get() = when (missingCount) {
            0 -> null
            1 -> "1 more title is not available right now. It comes back when its source is connected."
            else -> "$missingCount more titles are not available right now. They come back when their source is connected."
        }

    fun sorted(by: ListSort): List<TitleCard> =
        if (by.sort == null) cards else CatalogClassifier.apply(catalogEntries(cards), CatalogFilter(sort = by.sort)).map { it.item }

    /** Compared by the lasting key: the list may show another file of the same film. */
    operator fun contains(card: TitleCard): Boolean {
        val key = ListKeys.of(card).firstOrNull() ?: return false
        return cards.any { ListKeys.of(it).first() == key }
    }
}

/** A list's orders; [ADDED] is the one its cards come in. */
enum class ListSort(val label: String, internal val sort: CatalogSort?) {
    ADDED("Date added", null),
    TITLE(CatalogSort.TITLE.label, CatalogSort.TITLE),
    YEAR(CatalogSort.YEAR.label, CatalogSort.YEAR),
    RATING(CatalogSort.RATING.label, CatalogSort.RATING)
}

/**
 * FEAT-016: the Watchlist (always, even empty), then the user's own lists, oldest first. A listed title this library
 * doesn't have now isn't shown, but it stays on the list. [library]: every film and series.
 */
fun titleLists(lists: List<UserListEntity>, items: List<ListItemEntity>, library: List<TitleCard>): List<TitleList> {
    val itemsByList = items.groupBy { it.listId }
    val keyed = library.map { it to ListKeys.of(it) }
    val libraryKeys = keyed.flatMapTo(HashSet()) { it.second }

    fun cardsOf(listId: String): List<TitleCard> {
        val byKey = itemsByList[listId].orEmpty().associateBy { it.itemKey }
        if (byKey.isEmpty()) return emptyList()
        return keyed.mapNotNull { (card, keys) ->
            val newest = keys.mapNotNull(byKey::get).reduceOrNull { a, b -> if (ListMerge.wins(b, a)) b else a }?.takeIf { it.removedAt == null }
            newest?.let { Triple(card, keys.first(), it.addedAt) }
        }
            .sortedByDescending { it.third }
            // Two catalog entries of one film (two files that were never merged) are one card.
            .distinctBy { it.second }
            .map { it.first }
    }

    // shortcut: a title TMDB doesn't know isn't counted. Its rows can't be told from those of a replaced file, which stay
    // behind when the title is taken off; count them too once rows say which title they belong to.
    fun missingFrom(listId: String): Int =
        itemsByList[listId].orEmpty().filter { it.removedAt == null }.groupBy(ListKeys::changeOf).values
            .count { rows -> rows.any { ListKeys.isTmdb(it.itemKey) } && rows.none { it.itemKey in libraryKeys } }

    fun list(id: String, name: String) = TitleList(id, name, cardsOf(id), missingFrom(id))

    // A title added on another device after the list was deleted here brings the list back, rather than getting lost.
    fun isShown(list: UserListEntity): Boolean {
        val deletedAt = list.deletedAt ?: return true
        return itemsByList[list.listId].orEmpty().any { it.removedAt == null && it.updatedAt > deletedAt }
    }

    return listOf(list(UserListEntity.WATCHLIST_ID, "Watchlist")) +
        lists.filter(::isShown).sortedWith(compareBy({ it.createdAt }, { it.listId })).map { list(it.listId, it.name) }
}

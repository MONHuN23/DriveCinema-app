package com.drivecinema.app.core.lists

import com.drivecinema.app.core.browse.ListSort
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleRow
import com.drivecinema.app.core.browse.homeRows
import com.drivecinema.app.core.browse.titleLists
import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.database.entity.UserListEntity.Companion.WATCHLIST_ID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** FEAT-016: what the list pages, the list button and Home show. */
class ListScreensTest {
    private fun film(id: String, tmdbId: Int, year: Int, rating: Double) =
        TitleCard(movie = MediaItemEntity(id, MediaType.MOVIE, "Film $id", year = year, parentFolderId = "f", tmdbId = tmdbId, voteAverage = rating))

    private val a = film("a", 1, 2001, 7.0)
    private val b = film("b", 2, 2010, 6.0)
    private val c = film("c", 3, 2005, 9.0)
    private val own = UserListEntity("u_1", "Weekend", 1, 1)

    private fun on(listId: String, card: TitleCard, at: Long) = ListKeys.of(card).map { ListItemEntity(listId, it, at, at) }

    @Test
    fun aListComesAsAddedAndCanBeSorted() {
        val list = titleLists(emptyList(), on(WATCHLIST_ID, b, 1) + on(WATCHLIST_ID, a, 2) + on(WATCHLIST_ID, c, 3), listOf(a, b, c)).first()
        assertEquals(listOf(c, a, b), list.sorted(ListSort.ADDED))
        assertEquals(listOf(a, b, c), list.sorted(ListSort.TITLE))
        assertEquals(listOf(b, c, a), list.sorted(ListSort.YEAR))
        assertEquals(listOf(c, a, b), list.sorted(ListSort.RATING))
    }

    @Test
    fun titlesTheLibraryDoesNotHaveNowAreCountedOnce() {
        val items = on(WATCHLIST_ID, a, 1) + on(WATCHLIST_ID, b, 2) + on(WATCHLIST_ID, c, 3).map { it.copy(removedAt = 4) }
        assertEquals(1, titleLists(emptyList(), items, listOf(a)).first().missingCount)
        assertNull(titleLists(emptyList(), items, listOf(a, b)).first().missingNote)
        // The same film from another file isn't missing.
        assertEquals(0, titleLists(emptyList(), on(WATCHLIST_ID, a, 1), listOf(film("a2", 1, 2001, 7.0))).first().missingCount)
    }

    @Test
    fun theButtonNamesTheListOrHowMany() {
        fun menu(items: List<ListItemEntity>, card: TitleCard = a) = listMenu(card, titleLists(listOf(own), items, listOf(a, b)))
        assertEquals("Add to list", menu(emptyList()).label)
        assertEquals("In Weekend", menu(on("u_1", a, 1)).label)
        val both = menu(on("u_1", a, 1) + on(WATCHLIST_ID, a, 2))
        assertEquals("In 2 lists", both.label)
        assertEquals(listOf("Watchlist" to true, "Weekend" to true), both.options.map { it.name to it.isOn })
        assertEquals("another file of a listed film", "In Weekend", menu(on("u_1", a, 1), film("a2", 1, 2001, 7.0)).label)
    }

    @Test
    fun homeHasTheWatchlistAfterContinueWatchingAndOnlyWithTitles() {
        assertEquals(TitleRow.WATCHLIST, homeRows(emptyList(), listOf(a, b), emptyList(), watchlist = listOf(b)).first().id)
        assertEquals(emptyList<TitleRow>(), homeRows(emptyList(), listOf(a, b), emptyList()).filter { it.id == TitleRow.WATCHLIST })
    }
}

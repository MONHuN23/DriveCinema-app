package com.drivecinema.app.core.lists

import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.UserListEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-016: every device keeps the same version, in whatever order it reads the others. */
class ListMergeTest {
    private fun item(at: Long, removed: Boolean = false, addedAt: Long = at) =
        ListItemEntity("watchlist", "tmdb:movie:1", addedAt, at, if (removed) at else null)

    private fun list(name: String, at: Long, deleted: Boolean = false) = UserListEntity("u_1", name, 1, at, if (deleted) at else null)

    @Test
    fun theNewerChangeWinsAndAtTheSameTimeBeingListed() {
        assertTrue(ListMerge.wins(item(2, removed = true), item(1)))
        assertFalse(ListMerge.wins(item(1), item(2, removed = true)))
        assertTrue(ListMerge.wins(item(2), item(2, removed = true)))
        assertFalse("the same row isn't written again", ListMerge.wins(item(2), item(2)))
        assertTrue(ListMerge.wins(list("Renamed", 3), list("Deleted", 2, deleted = true)))
        assertTrue(ListMerge.wins(list("Kept", 2), list("Deleted", 2, deleted = true)))
    }

    @Test
    fun theOrderOfReadingDoesNotMatter() {
        val items = listOf(item(1), item(2, removed = true), item(2), item(2, addedAt = 1), item(3, removed = true), item(3))
        val lists = listOf(list("A", 1), list("B", 2), list("A", 2), list("C", 2, deleted = true))
        for (seed in 0..50) {
            val random = kotlin.random.Random(seed)
            val shuffled = items.shuffled(random)
            assertEquals(item(3), shuffled.reduce { a, b -> if (ListMerge.wins(b, a)) b else a })
            assertEquals(list("B", 2), lists.shuffled(random).reduce { a, b -> if (ListMerge.wins(b, a)) b else a })
        }
    }

    @Test
    fun aTimeFarInTheFutureIsIgnored() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(ListMerge.isUsable(1_000 + day, now = 1_000))
        assertFalse(ListMerge.isUsable(1_001 + day, now = 1_000))
        assertFalse(ListMerge.isUsable(0, now = 1_000))
    }
}

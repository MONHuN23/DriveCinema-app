package com.drivecinema.app.core.lists

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleList
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.seriesCards
import com.drivecinema.app.core.browse.titleLists
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.SeriesEntity
import com.drivecinema.app.core.database.entity.UserListEntity.Companion.WATCHLIST_ID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** FEAT-016: the user's lists on one device, on a real database. */
class UserListsTest {
    private lateinit var dir: File
    private lateinit var db: DriveCinemaDatabase
    private lateinit var lists: UserLists
    private var now = 1_000L

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("drivecinema-lists").toFile()
        db = Room.databaseBuilder<DriveCinemaDatabase>(name = File(dir, "lists.db").absolutePath)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        lists = UserLists(db.userListDao()) { now }
    }

    @After
    fun tearDown() {
        db.close()
        dir.deleteRecursively()
    }

    private fun film(id: String, tmdbId: Int? = null) = MediaItemEntity(id, MediaType.MOVIE, "Film $id", parentFolderId = "films", tmdbId = tmdbId)
    private fun card(film: MediaItemEntity) = TitleCard(movie = film)
    private fun card(series: SeriesEntity) = TitleCard(series = series)

    private suspend fun shown(vararg library: TitleCard): List<TitleList> =
        titleLists(db.userListDao().allLists(), db.userListDao().allItems(), library.toList())

    private suspend fun watchlist(vararg library: TitleCard) = shown(*library).first().also { assertTrue(it.isWatchlist) }.cards

    @Test
    fun theWatchlistIsAlwaysThereWithTheLastAddedFirst() = runBlocking {
        val film = card(film("a", 1))
        val series = card(SeriesEntity("s", "Show", tmdbId = 1))
        assertEquals(emptyList<TitleCard>(), watchlist(film, series))

        lists.setOnList(WATCHLIST_ID, film, true)
        now++
        lists.setOnList(WATCHLIST_ID, series, true)
        now++
        lists.setOnList(WATCHLIST_ID, film, true) // already on it: keeps its place
        assertEquals("a film and a series may have the same TMDB number", listOf(series, film), watchlist(film, series))
    }

    @Test
    fun quickTapsAndAClockThatGoesBackKeepTheLastChange() = runBlocking {
        val film = card(film("a", 1))
        for (onList in listOf(true, false, true, false)) {
            lists.setOnList(WATCHLIST_ID, film, onList)
            assertEquals(onList, watchlist(film).isNotEmpty())
        }
        now -= 500
        lists.setOnList(WATCHLIST_ID, film, true)
        assertEquals(listOf(film), watchlist(film))
    }

    @Test
    fun aTitleCanBeOnSeveralListsAndListsMayShareAName() = runBlocking {
        val film = card(film("a", 1))
        val first = lists.create("  Family night ")!!
        now++
        val second = lists.create("Family night")!!
        lists.setOnList(first, film, true)
        lists.setOnList(WATCHLIST_ID, film, true)
        assertEquals(listOf("Watchlist" to 1, "Family night" to 1, "Family night" to 0), shown(film).map { it.name to it.cards.size })

        assertTrue(lists.rename(second, "Horror"))
        lists.delete(first)
        assertEquals(listOf("Watchlist", "Horror"), shown(film).map { it.name })
        assertEquals(1, watchlist(film).size)
    }

    @Test
    fun blankNamesAndTheWatchlistAreRefused() = runBlocking {
        assertNull(lists.create("   "))
        assertFalse(lists.rename(WATCHLIST_ID, "Mine"))
        lists.delete(WATCHLIST_ID)
        val list = lists.create("x".repeat(200))!!
        assertFalse(lists.rename(list, " "))
        assertEquals(listOf("Watchlist", "x".repeat(UserLists.MAX_NAME_LENGTH)), shown().map { it.name })
    }

    @Test
    fun aTitleStaysListedWhenTmdbFindsItAndWhenItsFileIsReplaced() = runBlocking {
        val unknown = film("old-file")
        db.mediaDao().insertMediaItem(unknown)
        lists.setOnList(WATCHLIST_ID, card(unknown), true)

        val matched = unknown.copy(tmdbId = 603)
        db.mediaDao().insertMediaItem(matched)
        assertEquals("before the keys are added", 1, watchlist(card(matched)).size)
        repeat(2) { lists.addTmdbKeys(db.mediaDao()) }

        val replaced = card(film("new-file", 603))
        assertEquals(listOf(replaced), watchlist(replaced))
        assertEquals("a film this library doesn't have isn't shown", 0, watchlist(card(film("other", 5))).size)
        assertEquals("but stays on the list", 2, db.userListDao().allItems().size)
    }

    @Test
    fun aRemovalIsNotUndoneByTheTmdbKey() = runBlocking {
        val unknown = film("file")
        lists.setOnList(WATCHLIST_ID, card(unknown), true)
        val matched = unknown.copy(tmdbId = 603)
        db.mediaDao().insertMediaItem(matched)
        lists.setOnList(WATCHLIST_ID, card(matched), false)
        lists.addTmdbKeys(db.mediaDao())
        assertEquals(0, watchlist(card(matched)).size)
    }

    /** BUG-016: the old TMDB key stayed on the list as a missing title for good. */
    @Test
    fun aRenamedFolderOrACorrectedMatchLeavesNoMissingTitle() = runBlocking {
        suspend fun check(before: TitleCard, after: TitleCard) {
            val anotherFilm = card(film("other", 9))
            lists.setOnList(WATCHLIST_ID, anotherFilm, true)
            now++
            lists.setOnList(WATCHLIST_ID, before, true)
            now++
            assertEquals("before TMDB is asked again", 1, shown(after).first().missingCount)
            after.movie?.let { db.mediaDao().insertMediaItem(it) }
            after.series?.let { db.mediaDao().insertSeries(listOf(it)) }
            lists.addTmdbKeys(db.mediaDao())
            assertEquals(listOf(after), watchlist(after))
            assertEquals("only the other film", 1, shown(after).first().missingCount)
            assertEquals("one title, also with its folder away", 2, shown().first().missingCount)

            lists.setOnList(WATCHLIST_ID, after, false)
            assertEquals("taken off under the old key too", 1, shown(after).first().missingCount)
            assertEquals(listOf(anotherFilm), watchlist(after, anotherFilm))
            now++
        }
        check(card(SeriesEntity("s", "Bleech", tmdbId = 30984)), card(SeriesEntity("s", "Bleach", tmdbId = 30984)))
        check(card(film("f", 1)), card(film("f", 2)))
    }

    /** BUG-017: a row from a fast clock hid every later change from the sync trigger. */
    @Test
    fun everyChangeIsSeenBehindARowFromAFastClock() = runBlocking {
        val dao = db.userListDao()
        dao.saveItems(listOf(ListItemEntity(WATCHLIST_ID, "tmdb:movie:7", now + 50_000, now + 50_000)))
        val seen = mutableListOf(dao.lastChangeFlow().first())
        lists.setOnList(WATCHLIST_ID, card(film("a", 1)), true)
        seen += dao.lastChangeFlow().first()
        lists.setOnList(WATCHLIST_ID, card(film("a", 1)), false)
        seen += dao.lastChangeFlow().first()
        val list = lists.create("Horror")!!
        seen += dao.lastChangeFlow().first()
        lists.rename(list, "Scary")
        seen += dao.lastChangeFlow().first()
        lists.delete(list)
        seen += dao.lastChangeFlow().first()
        assertEquals(seen, seen.distinct())
    }

    @Test
    fun anArcWithTheSameTmdbShowIsItsOwnTitle() = runBlocking {
        val show = card(SeriesEntity("s1", "Bleach", tmdbId = 30984))
        val arc = card(SeriesEntity("s2", "Bleach Thousand-Year Blood War", tmdbId = 30984))
        lists.setOnList(WATCHLIST_ID, arc, true)
        assertEquals(listOf(arc), watchlist(show, arc))
    }

    @Test
    fun twoFilesOfOneFilmAreOneCard() = runBlocking {
        val hd = card(film("hd", 1))
        val uhd = card(film("4k", 1))
        lists.setOnList(WATCHLIST_ID, hd, true)
        assertEquals(1, watchlist(hd, uhd).size)
        lists.setOnList(WATCHLIST_ID, uhd, false)
        assertEquals("removed through the other file", 0, watchlist(hd, uhd).size)
    }

    @Test
    fun aRecrawlAndAnEmptyLibraryLeaveListsAlone() = runBlocking {
        val film = film("a", 1)
        db.mediaDao().replaceVisibleLibrary(listOf(film), emptyList(), emptyList())
        lists.setOnList(WATCHLIST_ID, card(film), true)
        db.mediaDao().replaceVisibleLibrary(listOf(film("b", 2)), emptyList(), emptyList())
        val library = filmCards(db.mediaDao().getAllMovies()) + seriesCards(db.mediaDao().getAllSeries())
        assertEquals(0, watchlist(*library.toTypedArray()).size)
        assertEquals("the folder is back", 1, watchlist(card(film)).size)
    }
}

package com.drivecinema.desktop.ui

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drivecinema.app.core.browse.ListSort
import com.drivecinema.app.core.browse.TitleList
import com.drivecinema.app.core.browse.titleLists
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.UserListEntity.Companion.WATCHLIST_ID
import com.drivecinema.app.core.lists.ListActions
import com.drivecinema.app.core.lists.UserLists
import com.drivecinema.app.core.lists.listMenu
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** FEAT-016 on the PC: My Lists and the title pages' list button, on a real database. */
class ListsScreenTest : SceneTest() {
    private val f = BrowseFixtures
    private val dir = Files.createTempDirectory("drivecinema-lists").toFile()
    private val db = Room.databaseBuilder<DriveCinemaDatabase>(name = dir.resolve("lists.db").absolutePath)
        .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
    private val userLists = UserLists(db.userListDao())
    private val actions = ListActions(userLists, CoroutineScope(Dispatchers.Unconfined))
    private val films = f.unwatched.films

    @After
    fun closeDatabase() {
        db.close()
        dir.deleteRecursively()
    }

    private fun lists(): List<TitleList> = runBlocking { titleLists(db.userListDao().allLists(), db.userListDao().allItems(), films) }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        repeat(100) {
            if (condition()) return
            Thread.sleep(20)
            settle()
        }
        throw AssertionError("$what; on screen: ${texts()}")
    }

    private fun type(text: String) {
        val field = nodes().first { it.config.getOrNull(SemanticsActions.SetText) != null }
        field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString(text))
        settle()
    }

    @Test
    fun theButtonsMenuPutsAFilmOnListsAndOnANewOne() {
        var shown by mutableStateOf(lists())
        show { ListMenuButton(listMenu(films[0], shown), actions) }
        click("Add to list")
        click("Watchlist")
        waitUntil("on the Watchlist") { shown = lists(); settle(); "In Watchlist" in texts() }
        click("New list")
        type("Weekend")
        click("Add")
        waitUntil("on the new list") { shown = lists(); settle(); "In 2 lists" in texts() }
        assertEquals(listOf("Watchlist" to 1, "Weekend" to 1), lists().map { it.name to it.cards.size })
    }

    @Test
    fun aScrolledListDoesNotShowThroughTheTopBar() {
        val weekend = TitleList("weekend", "Weekend", f.started.films)
        checkTheBarHidesTheScrolledPage("My Lists") {
            ListsScreen(listOf(weekend), weekend.id, {}, ListSort.ADDED, {}, f.top, remember { LazyGridState() }, TitleActions({}, {}, { null }), actions)
        }
    }

    @Test
    fun onlyOwnListsAreRenamedAndDeleted() {
        val id = runBlocking {
            userLists.setOnList(WATCHLIST_ID, films[0], true)
            userLists.create("Weekend")!!.also { userLists.setOnList(it, films[1], true) }
        }
        var shown by mutableStateOf(lists())
        var selected by mutableStateOf(WATCHLIST_ID)
        show(1920, 1056) {
            ListsScreen(shown, selected, { selected = it }, ListSort.ADDED, {}, f.top, LazyGridState(), TitleActions({}, {}, { null }), actions)
        }
        assertTrue(texts().containsAll(listOf("My Lists", "The Last Lighthouse")))
        assertFalse("More for Watchlist" in descriptions())
        click("Weekend")
        assertEquals(id, selected)
        assertTrue("Night Harbour" in texts())
        assertFalse("The Last Lighthouse" in texts())

        click("More for Weekend")
        click("Rename list")
        type("Later")
        click("Save")
        waitUntil("renamed") { shown = lists(); settle(); "Later" in texts() }
        click("More for Later")
        click("Delete list")
        click("Delete list")
        waitUntil("deleted") { shown = lists(); settle(); "Later" !in texts() }
        assertTrue("The Last Lighthouse" in texts())
    }
}

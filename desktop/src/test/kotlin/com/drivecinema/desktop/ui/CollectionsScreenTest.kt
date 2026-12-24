package com.drivecinema.desktop.ui

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.drivecinema.app.core.browse.TitleProgress
import com.drivecinema.app.core.browse.filmCards
import com.drivecinema.app.core.browse.titleCollections
import com.drivecinema.app.core.database.entity.TmdbCollectionEntity
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.ui.player.WatchState
import com.drivecinema.desktop.browse.BrowseKind
import com.drivecinema.desktop.browse.MovieDetails
import com.drivecinema.desktop.library.DesktopSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** FEAT-017 on the PC: stacks on the Films page, a collection's page and its row on a film's page. */
class CollectionsScreenTest : SceneTest() {
    private val f = BrowseFixtures
    private val films = filmCards(
        f.films.mapIndexed { i, film -> if (i < 3) film.copy(tmdbId = i + 1, collectionId = 10, releaseDate = "200${i + 1}-01-01") else film },
        mapOf("film:m1" to TitleProgress(WatchState.WATCHED, note = "Watched"))
    )
    private val collections = titleCollections(films, listOf(TmdbCollectionEntity(10, "Lighthouse Collection", overview = "Three nights at sea.")))
    private val opened = mutableListOf<String>()
    private val played = mutableListOf<String>()
    private val actions = TitleActions({ opened += it.key }, { played += it.key })

    @Test
    fun filmsAreStacksUntilTheSwitchIsOff() {
        var grouped by mutableStateOf(true)
        show(1920, 1056) {
            BrowseScreen(BrowseKind.FILMS, films, CatalogFilter(), {}, f.top, LazyGridState(), actions, collections, grouped, { grouped = it })
        }
        assertTrue(texts().containsAll(listOf("Lighthouse", "3 films · 1 watched", "10")))
        assertFalse("Night Harbour" in texts())
        click("Lighthouse")
        assertEquals(listOf("collection:10"), opened)

        click("Group collections")
        assertFalse(grouped)
        assertTrue(texts().containsAll(listOf("The Last Lighthouse", "Night Harbour", "Red Sand")))
        assertFalse("Lighthouse" in texts())
    }

    @Test
    fun aCollectionsPagePlaysTheNextFilm() {
        show(1920, 1056) { CollectionScreen(collections.single(), f.top, actions, onBack = {}) }
        assertTrue(texts().containsAll(listOf("Lighthouse", "3 films · 2001 – 2003 · 1 of 3 watched", "Three nights at sea.", "In release order")))
        click("Play next: Night Harbour")
        assertEquals(listOf("film:m2"), played)
        click("Red Sand")
        assertEquals(listOf("film:m3"), opened)
    }

    @Test
    fun aFilmsPageMarksItselfInItsCollection() {
        show(1920, 1500) { MovieDetailsScreen(MovieDetails(films[0].movie!!, null), listOf(films[5]), f.top, actions, {}, {}, collection = collections.single()) }
        assertTrue(texts().containsAll(listOf("Part of Lighthouse", "3 films · 1 watched", "This film", "More Like This")))
        click("Open collection")
        assertEquals(listOf("collection:10"), opened)
    }

    @Test
    fun theSwitchIsRemembered() {
        val dir = Files.createTempDirectory("drivecinema-grouping")
        try {
            val file = dir.resolve("settings.json").toFile()
            assertTrue(DesktopSettings(file).groupsCollections())
            DesktopSettings(file).setGroupsCollections(false)
            assertFalse(DesktopSettings(file).groupsCollections())
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}

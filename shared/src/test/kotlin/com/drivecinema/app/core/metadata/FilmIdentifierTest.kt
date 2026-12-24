package com.drivecinema.app.core.metadata

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-029: a film is named without a question only when nothing speaks against it. */
class FilmIdentifierTest {

    private val tmdb = FakeTmdb().apply {
        films += listOf(
            FakeTmdb.Film(512200, "Jumanji: The Next Level", "2019-12-04", "Jumanji – A következő szint", minutes = 123),
            FakeTmdb.Film(353486, "Jumanji: Welcome to the Jungle", "2017-12-09", "Jumanji – Vár a dzsungel", minutes = 119),
            FakeTmdb.Film(335984, "Blade Runner 2049", "2017-10-04", minutes = 164),
            FakeTmdb.Film(14161, "2012", "2009-10-10", minutes = 158),
            FakeTmdb.Film(70160, "The Hunger Games", "2012-03-12", "Az éhezők viadala", minutes = 142),
            FakeTmdb.Film(1, "Alpha", "2018-08-17"), FakeTmdb.Film(2, "Alpha", "2018-05-04"),
            FakeTmdb.Film(3, "The Ring", "2002-10-18"), FakeTmdb.Film(4, "Parasite", "2019-05-30", "Élősködők", "Gisaengchung", 133)
        )
    }

    @After
    fun tearDown() = tmdb.close()

    private suspend fun identify(file: String, folder: String? = null, minutes: Int? = null) =
        FilmIdentifier(tmdb.client).identify(file, folder, minutes?.times(60)).getOrThrow()

    private suspend fun assertSure(name: String, file: String, folder: String? = null, minutes: Int? = null) {
        val found = identify(file, folder, minutes)
        assertNull("$file: ${found.doubt}", found.doubt)
        assertEquals(name, FilmIdentifier.nameFor(found.film!!, file))
    }

    private suspend fun assertDoubt(doubt: FilmDoubt, file: String, folder: String? = null, minutes: Int? = null, vararg candidates: Int) {
        val found = identify(file, folder, minutes)
        assertNull(file, found.film)
        assertEquals(file, doubt, found.doubt)
        assertEquals(file, candidates.toList(), found.candidates.map { it.tmdbId })
    }

    @Test
    fun exactTitlesOfOneFilmOfThatYear() = runBlocking {
        val release = "Jumanji.The.Next.Level.2019.2160p.UHD.BluRay.HYBRID.REMUX.DTS-X.7.1.DoVi-HDR.HEVC.HuN-GOODWILL"
        assertSure("Jumanji The Next Level (2019).mkv", "$release.mkv", release, 123)
        assertSure("The Hunger Games (2012).mkv", "Az.ehezok.viadala.2012.1080p.BluRay.HUN-GRP.mkv")
        assertSure("Parasite (2019).mp4", "Gisaengchung.2019.1080p.MP4")
        assertSure("Parasite (2019).mkv", "grp-prs.1080p.mkv", "Elosködok.2019.1080p-GRP")
    }

    @Test
    fun aYearThatIsPartOfTheTitle() = runBlocking {
        assertSure("2012 (2009).mkv", "2012.2009.1080p.mkv")
        assertSure("Blade Runner 2049 (2017).mkv", "Blade.Runner.2049.2017.1080p.mkv")
        assertDoubt(FilmDoubt.NOT_FOUND, "Blade.Runner.2049.1080p.mkv", candidates = intArrayOf(335984))
        assertDoubt(FilmDoubt.NO_YEAR, "2012.1080p.mkv", candidates = intArrayOf(14161))
    }

    @Test
    fun anythingElseWaits() = runBlocking {
        assertDoubt(FilmDoubt.NO_YEAR, "Jumanji.The.Next.Level.1080p.mkv", candidates = intArrayOf(512200))
        assertDoubt(FilmDoubt.NOT_FOUND, "Jumanji.The.Next.Level.2018.1080p.mkv", candidates = intArrayOf(512200))
        assertDoubt(FilmDoubt.NOT_FOUND, "Jumanji.2019.1080p.mkv", candidates = intArrayOf(512200))
        assertDoubt(FilmDoubt.NOT_FOUND, "Ring.2002.1080p.mkv", candidates = intArrayOf(3))
        assertDoubt(FilmDoubt.SEVERAL, "Alpha.2018.1080p.mkv", candidates = intArrayOf(1, 2))
        assertDoubt(FilmDoubt.LENGTH, "Jumanji.The.Next.Level.2019.1080p.mkv", minutes = 160, candidates = intArrayOf(512200))
    }

    @Test
    fun withoutTmdbNothingIsGuessed() = runBlocking {
        assertTrue(FilmIdentifier(TmdbClient(apiKey = null)).identify("Alpha.2018.mkv", null, null).isFailure)
        tmdb.close()
        assertTrue(FilmIdentifier(tmdb.client).identify("Alpha.2018.mkv", null, null).isFailure)
    }
}

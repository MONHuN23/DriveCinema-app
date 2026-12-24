package com.drivecinema.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** FEAT-024: which episode a title in a file's name is. */
class EpisodeTitleMatcherTest {

    private val matcher = EpisodeTitleMatcher(listOf("Breaking Bad", "Totál Szívás"))

    private fun title(name: String) = matcher.titleIn(name, SeriesLayout.episodeKey(null, name))

    private fun named(season: Int, episode: Int, english: String, hungarian: String? = null) = EpisodeTitleMatcher.Named(
        TmdbEpisode(season, episode, english),
        listOfNotNull(EpisodeTitleMatcher.ENGLISH to english, hungarian?.let { EpisodeTitleMatcher.HUNGARIAN to it }).toMap()
    )

    private val episodes = listOf(
        named(2, 5, "Breakage", "Törés"), named(2, 7, "Negro y Azul"), named(3, 10, "Fly", "A légy"),
        named(4, 1, "Part 1"), named(4, 2, "Part 2"), named(5, 14, "Ozymandias", "14. epizód"), named(5, 16, "Felina", "16. epizód")
    )

    @Test
    fun aTitleIsWhatIsLeftOfTheName() {
        val expected = mapOf(
            "Breaking.Bad.S02E07.Negro.y.Azul.1080p.BluRay.x264-ROVERS.mkv" to "negro y azul",
            "Totál Szívás - 2. évad 5. rész - Törés [HUN][1080p].mkv" to "tores",
            "Total Szivas 2x05 Tores.HUN.WEB-DL.1080p.mkv" to "tores",
            "Törés - 720p HUN.mkv" to "tores",
            "Ozymandias (HUNSUB 720p).mp4" to "ozymandias",
            "Ozymandias magyar szinkron.mp4" to "ozymandias",
            "05 - Törés.mkv" to "tores",
            "Breaking Bad (2008) - S01E01-E02 - Pilot.mkv" to "pilot",
            "Ozymandias - S05E14.mkv" to "ozymandias"
        )
        for ((name, title) in expected) assertEquals(name, title, title(name))
        for (name in listOf("Breaking Bad S01E01.mkv", "Breaking.Bad.S01E01.1080p.WEB-DL.x264-GRP.mkv", "07.mkv", "[Grp] Breaking Bad - 07 [A1B2C3D4].mkv")) {
            assertNull(name, title(name))
        }
    }

    @Test
    fun accentsArticlesAndPunctuationDontMatter() {
        for (name in listOf("Törés", "tores", "TÖRÉS!", "a törés")) {
            val found = matcher.match(name, episodes)!!
            assertEquals(name, 2 to 5, found.episode.key)
            assertTrue(name, found.exact && !found.ambiguous)
            assertEquals(setOf(EpisodeTitleMatcher.HUNGARIAN), found.languages)
        }
        assertEquals("hosszu ut vege", EpisodeTitleMatcher.normalize("A hosszú út vége"))
        assertEquals("cats in bag", EpisodeTitleMatcher.normalize("Cat's in the Bag..."))
    }

    @Test
    fun aSimilarTitleIsOnlySimilar() {
        val typo = matcher.match("ozymandas", episodes)!!
        assertEquals(5 to 14, typo.episode.key)
        assertFalse(typo.exact)
        val short = matcher.match("flyy", episodes)!!
        assertEquals(3 to 10, short.episode.key)
        assertFalse(short.exact)
        val noise = matcher.match("felina v2 final", episodes)!!
        assertEquals(5 to 16, noise.episode.key)
        assertFalse("something else was in the name", noise.exact)
        assertTrue("part 3 is as near to 1 as to 2", matcher.match("part 3", episodes)!!.ambiguous)
        assertNull(matcher.match("behind the scenes", episodes))
    }

    @Test
    fun aTitleOfTwoEpisodesIsAmbiguousAndAPlaceholderIsNone() {
        val twice = episodes + named(1, 3, "Felina")
        assertTrue(matcher.match("felina", twice)!!.ambiguous)
        assertNull("TMDB's name for an episode without a title", matcher.match("14 epizod", episodes))
    }
}

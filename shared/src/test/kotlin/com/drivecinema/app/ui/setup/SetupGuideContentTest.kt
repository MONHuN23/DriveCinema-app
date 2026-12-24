package com.drivecinema.app.ui.setup

import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.app.core.sync.FolderQueueCrawler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Keeps the in-app setup guide honest: every naming promise in it is checked against the real parser. */
class SetupGuideContentTest {

    private val examples = SetupGuideContent.sections.flatMap { it.examples }

    @Test
    fun guideHasNamingExamplesForFilmsAndEpisodes() {
        assertTrue(examples.any { it is NamingExample.Movie })
        assertTrue(examples.any { it is NamingExample.Episode })
    }

    @Test
    fun everyFilmExampleIsParsedExactlyAsTheGuideSays() {
        examples.filterIsInstance<NamingExample.Movie>().forEach { example ->
            val parsed = MediaFilenameParser.parseMovie(example.fileName)
            assertEquals("Title for ${example.fileName}", example.title, parsed.cleanTitle)
            assertEquals("Year for ${example.fileName}", example.year, parsed.year)
        }
    }

    @Test
    fun everyEpisodeExampleIsParsedExactlyAsTheGuideSays() {
        examples.filterIsInstance<NamingExample.Episode>().forEach { example ->
            val parsed = MediaFilenameParser.parseEpisode(example.fileName)
            assertEquals("Season for ${example.fileName}", example.season, parsed.season)
            assertEquals("Episode for ${example.fileName}", example.episode, parsed.episode)
        }
    }

    @Test
    fun everyExampleAndTreeFileIsRecognisedAsAVideo() {
        val treeFiles = SetupGuideContent.folderTreeLines.filterNot { it.isFolder }.map { it.name }
        assertTrue(treeFiles.isNotEmpty())
        (examples.map { it.fileName } + treeFiles).forEach { name ->
            assertTrue("$name must be a recognised video file", FolderQueueCrawler.isVideo(null, name))
        }
    }

    @Test
    fun theFolderTreesFilesParseToWhatTheyShow() {
        val (film, episode) = SetupGuideContent.folderTreeLines.filterNot { it.isFolder }.map { it.name }
        assertEquals("The Lego Movie", MediaFilenameParser.parseMovie(film).cleanTitle)
        assertEquals(2014, MediaFilenameParser.parseMovie(film).year)
        assertEquals(1, MediaFilenameParser.parseEpisode(episode).season)
        assertEquals(1, MediaFilenameParser.parseEpisode(episode).episode)
    }

    @Test
    fun guideNamesTheFoldersTheAppActuallyLooksFor() {
        val text = SetupGuideContent.sections.joinToString(" ") { it.text.joinToString(" ") }
        assertTrue(text.contains("\"Films\""))
        assertTrue(text.contains("\"Series\""))
        assertTrue(text.contains("\"Streaming\""))
        assertTrue(SetupGuideContent.FOLDER_TREE.contains("Films/"))
        assertTrue(SetupGuideContent.FOLDER_TREE.contains("Series/"))
        assertFalse("Subtitles are out of scope; the guide must not promise them", text.contains("subtitle file", ignoreCase = true))
    }

    @Test
    fun guideCarriesTheExactTmdbNotice() {
        // TMDB's API terms require this wording in an About/Credits section (Milestone J.3).
        val credits = SetupGuideContent.sections.single { it.title.contains("credits", ignoreCase = true) }
        assertEquals("This product uses the TMDB API but is not endorsed or certified by TMDB.", credits.intro)
    }

    private fun textOf(sections: List<GuideSection>) =
        sections.joinToString(" ") { s -> (listOf(s.title) + s.text).joinToString(" ") }

    private fun titles(platform: GuidePlatform) = SetupGuideContent.sectionsFor(platform).map { it.title }

    @Test
    fun eachPlatformShowsItsOwnSections() {
        // Task J.7 (F-34): Upload to Drive and this computer's folders are for the desktop, the device's for phone and TV.
        for (platform in listOf(GuidePlatform.PHONE, GuidePlatform.TV)) {
            val t = titles(platform)
            assertTrue(t.toString(), "Videos stored on this device" in t)
            assertFalse(t.toString(), "Upload to Drive" in t || "Videos stored on this computer" in t)
        }
        val desktop = titles(GuidePlatform.DESKTOP)
        assertTrue(desktop.toString(), "Upload to Drive" in desktop && "Videos stored on this computer" in desktop)
        assertFalse(desktop.toString(), "Videos stored on this device" in desktop)
        for (platform in GuidePlatform.entries) {
            val t = titles(platform)
            for (common in listOf("Sign in on a TV", "Stream from your PC", "What paired devices can access", "Skip intro", "About & credits")) {
                assertTrue("$platform lacks $common", common in t)
            }
        }
    }

    @Test
    fun wrongClaimsFoundByTheAuditNeverComeBack() {
        // F-34: subtitles inside the video are shown (K.1), Dolby/DTS play with the software decoder (G.1),
        // and the desktop uploads.
        for (platform in GuidePlatform.entries) {
            val text = textOf(SetupGuideContent.sectionsFor(platform))
            for (wrong in listOf("Subtitles are not shown", "never changes or uploads", "video without sound", "usually no sound")) {
                assertFalse("$platform guide says \"$wrong\"", text.contains(wrong, ignoreCase = true))
            }
        }
    }

    @Test
    fun pcStreamingSectionCoversSetupAndTroubleshooting() {
        val pc = textOf(listOf(SetupGuideContent.sections.single { it.title == "Stream from your PC" }))
        for (needed in listOf("Folders", "Private networks", "6-character code", "My PCs", "Tailscale", "Play from the PC anyway", "AP isolation", "subnet", "by hand")) {
            assertTrue("missing: $needed", pc.contains(needed))
        }
    }

    // ---- Task P.4: the Help Center's topics ----

    @Test
    fun topicIdsAreUniqueAndTheLinkedOnesExist() {
        val ids = SetupGuideContent.sections.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.isNotBlank() })
        for (platform in GuidePlatform.entries) {
            assertNotNull(SetupGuideContent.topic(platform, SetupGuideContent.FOLDERS))
            assertNotNull(SetupGuideContent.topic(platform, SetupGuideContent.ABOUT))
        }
        assertNull(SetupGuideContent.topic(GuidePlatform.DESKTOP, SetupGuideContent.DEVICE_FOLDERS))
    }

    @Test
    fun everyTopicHasSomethingToRead() {
        SetupGuideContent.sections.forEach { topic ->
            assertTrue("${topic.id} is empty", topic.steps.isNotEmpty() || topic.tips.isNotEmpty())
        }
    }

    @Test
    fun topicsComeInCategoryOrderAndEveryCategoryHasTopicsOnEveryPlatform() {
        for (platform in GuidePlatform.entries) {
            val topics = SetupGuideContent.sectionsFor(platform)
            assertEquals(topics.sortedBy { it.category.ordinal }, topics)
            val groups = SetupGuideContent.categoriesFor(platform)
            assertEquals(GuideCategory.entries.toList(), groups.map { it.first })
            assertEquals(topics, groups.flatMap { it.second })
        }
    }

    @Test
    fun searchFindsTitlesAndSentencesOnThePlatformOnly() {
        fun found(platform: GuidePlatform, query: String) = SetupGuideContent.search(platform, query).flatMap { it.second }.map { it.id }
        assertTrue(SetupGuideContent.PC_STREAMING in found(GuidePlatform.PHONE, " tailscale "))
        assertEquals(listOf(SetupGuideContent.IMPORT), found(GuidePlatform.DESKTOP, "Remove write access"))
        assertEquals(emptyList<String>(), found(GuidePlatform.PHONE, "Remove write access"))
        assertEquals(SetupGuideContent.categoriesFor(GuidePlatform.TV), SetupGuideContent.search(GuidePlatform.TV, " "))
    }

    @Test
    fun theFolderTreeIsReadIntoLevels() {
        val lines = SetupGuideContent.folderTreeLines
        assertEquals(FolderTreeLine(0, "Streaming", isFolder = true), lines.first())
        assertEquals(FolderTreeLine(1, "Films", isFolder = true), lines[1])
        assertEquals(FolderTreeLine(2, "The Lego Movie (2014).mkv", isFolder = false), lines[2])
        // Streaming / Series / Breaking Bad (2008) / Season 01 / the file
        assertEquals(FolderTreeLine(4, "Breaking Bad S01E01.mkv", isFolder = false), lines.last())
        assertEquals(SetupGuideContent.FOLDER_TREE.lines().size, lines.size)
    }

    @Test
    fun everyProblemSplitsIntoAHeadingAndItsFix() {
        val problems = SetupGuideContent.sections.single { it.id == SetupGuideContent.PROBLEMS }
        problems.tips.forEach { tip -> assertNotNull(tip, SetupGuideContent.problemAndFix(tip)) }
        assertEquals(
            "Wrong or missing poster" to "Rename the file to Title (Year).mkv; details are updated on the next sync.",
            SetupGuideContent.problemAndFix(problems.tips[2])
        )
        assertNull(SetupGuideContent.problemAndFix("No colon here."))
    }

    @Test
    fun everySettingsPathNamesARealLabel() {
        val labels = SettingsLabels::class.java.declaredFields
            .filter { it.type == String::class.java }
            .map { it.isAccessible = true; it.get(null) as String }
            .toSet()
        val path = Regex("${SettingsLabels.SETTINGS}((?: → [^→.:,(]+)+)")
        val all = SetupGuideContent.sections.flatMap { it.text }
        val found = all.flatMap { sentence -> path.findAll(sentence).map { it.groupValues[1] } }
        assertTrue(found.isNotEmpty())
        // Each step starts with a label ("Switch library folder on the phone and TV"); only "enter the code" is an action.
        found.forEach { steps ->
            steps.split(" → ").drop(1).map { it.trim() }.forEach { step ->
                val named = labels.any { step == it || step.startsWith("$it ") } || step.startsWith("enter the code")
                assertTrue("\"$step\" in \"Settings$steps\" doesn't start with a SettingsLabels name", named)
            }
        }
    }

    /** FEAT-011 moved the PC's folders and sharing from the account menu to Settings; the TV pairs without a button (FEAT-012). */
    @Test
    fun theGuideNamesNoMenuThatIsGone() {
        val text = textOf(SetupGuideContent.sections)
        for (gone in listOf("account menu", "Pair with Phone", "Home → Pair TV", "Share my local folders", "Share with my devices", "Import to Drive")) {
            assertFalse("the guide still says \"$gone\"", text.contains(gone, ignoreCase = true))
        }
    }
}

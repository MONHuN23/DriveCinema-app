package com.drivecinema.desktop.importer

import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.metadata.ContainerInfo
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.desktop.auth.DesktopOAuthConfig
import com.drivecinema.desktop.auth.DesktopTokenProvider
import com.drivecinema.desktop.auth.GoogleOAuth
import com.drivecinema.desktop.auth.OAuthTokenClient
import com.drivecinema.desktop.library.DesktopDatabase
import com.drivecinema.desktop.library.DesktopSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** FEAT-029: downloads in the watched folders, from their release names to the library's names on Drive, with a small TMDB. */
class ImportRecognitionTest {
    private class Show(val id: Int, val name: String, val aired: String, val seasons: Map<Int, List<Pair<String, String>>>)
    private class Film(val id: Int, val title: String, val hungarian: String, val released: String, val minutes: Int)

    private fun season(size: Int, date: String) = (1..size).map { "Part $it" to date }

    private val shows = listOf(
        Show(1, "Californication", "2007-08-13", mapOf(1 to season(12, "2007-08-13"), 2 to season(12, "2008-09-28"))),
        Show(2, "Solar Opposites", "2020-05-08", mapOf(0 to listOf("A Christmas Special" to "2021-11-22", "A Sinister Halloween Special" to "2022-10-03"), 3 to season(11, "2022-07-13"))),
        Show(3, "Echo", "2019-01-01", mapOf(1 to season(3, "2019-01-01"))),
        Show(4, "Echo", "2024-01-09", mapOf(1 to season(5, "2024-01-09")))
    )
    private val films = listOf(
        Film(1, "Jumanji: The Next Level", "Jumanji: A következő szint", "2019-12-04", 123),
        Film(2, "Alpha", "Alfa", "2018-08-17", 96), Film(3, "Alpha", "Alpha", "2018-05-04", 90)
    )
    @Volatile private var offline = false
    private val tmdbServer = MockWebServer()
    private val drive = FakeDrive()
    private var minutes: Int? = null
    private var now = 1_000_000L
    private lateinit var dir: File
    private lateinit var movies: Path
    private lateinit var series: Path
    private lateinit var db: DriveCinemaDatabase
    private lateinit var settings: DesktopSettings
    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        tmdbServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                answer(request)?.takeIf { !offline }?.let { MockResponse().setBody(it.toString()) } ?: MockResponse().setResponseCode(if (offline) 503 else 404)
        }
        tmdbServer.start()
        drive.folder("Streaming", id = "lib")
        drive.folder("Films", "lib", id = "films")
        drive.folder("Series", "lib", id = "series")
        dir = Files.createTempDirectory("drivecinema-recognize").toFile()
        movies = Files.createDirectories(dir.toPath().resolve("Movies"))
        series = Files.createDirectories(dir.toPath().resolve("TV"))
        db = DesktopDatabase.open(File(dir, "db").apply { mkdirs() })
        settings = DesktopSettings(File(dir, "settings.json"))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        scope.cancel()
        db.close()
        drive.close()
        tmdbServer.shutdown()
        dir.deleteRecursively()
    }

    private fun answer(request: RecordedRequest): JSONObject? {
        val url = request.requestUrl!!
        val query = url.queryParameter("query").orEmpty().lowercase()
        val year = url.queryParameter("year") ?: url.queryParameter("first_air_date_year") ?: ""
        val hungarian = url.queryParameter("language") == "hu-HU"
        fun results(items: List<JSONObject>) = JSONObject().put("results", JSONArray(items))
        fun matches(title: String) = title.lowercase().split(Regex("[^\\p{L}]+")).containsAll(query.split(' ', ':').filter { it.isNotEmpty() })
        fun json(film: Film) = JSONObject().put("id", film.id).put("title", if (hungarian) film.hungarian else film.title)
            .put("original_title", film.title).put("release_date", film.released).put("runtime", film.minutes)
        val path = url.encodedPath
        val show = Regex("""/tv/(\d+).*""").matchEntire(path)?.let { match -> shows.first { it.id == match.groupValues[1].toInt() } }
        return when {
            path == "/search/movie" -> results(films.filter { (matches(it.title) || matches(it.hungarian)) && it.released.startsWith(year) }.map { json(it) })
            path.startsWith("/movie/") -> json(films.first { path == "/movie/${it.id}" })
            path == "/search/tv" -> results(shows.filter { matches(it.name) && it.aired.startsWith(year) }.map {
                JSONObject().put("id", it.id).put("name", it.name).put("original_name", it.name).put("first_air_date", it.aired).put("genre_ids", JSONArray(listOf(18)))
            })
            show == null -> null
            path == "/tv/${show.id}" -> JSONObject().put("id", show.id).put("name", show.name).put("first_air_date", show.aired).put("seasons", JSONArray(show.seasons.map { (number, episodes) ->
                JSONObject().put("season_number", number).put("name", "Season $number").put("episode_count", episodes.size).put("air_date", episodes.first().second)
            }))
            path.endsWith("/episode_groups") -> results(emptyList())
            else -> show.seasons[path.substringAfterLast('/').toInt()]?.let { episodes ->
                JSONObject().put("episodes", JSONArray(episodes.mapIndexed { i, (name, aired) ->
                    JSONObject().put("season_number", path.substringAfterLast('/').toInt()).put("episode_number", i + 1).put("name", name).put("air_date", aired)
                }))
            }
        }
    }

    private fun queue(): ImportQueue = runBlocking {
        val answers = ImportAnswers(File(dir, "import-answers.json"))
        val tmdb = TmdbClient(apiKey = "k", baseUrl = tmdbServer.url("/").toString().trimEnd('/'))
        val queue = ImportQueue(
            scope, db, settings, driveFor = { drive.client() },
            uploaderFor = { ResumableUploader(it, chunkSize = ResumableUploader.CHUNK_GRANULARITY, sleep = {}) },
            clock = { now },
            recognizer = DownloadRecognizer(tmdb, answers, readHeader = { ContainerInfo(durationSeconds = minutes?.times(60)) }, clock = { now }),
            answers = answers, runLoop = false
        )
        val granted = "${GoogleOAuth.DRIVE_READONLY_SCOPE} ${GoogleOAuth.DRIVE_SCOPE}"
        queue.attach(DesktopTokenProvider(OAuthTokenClient(DesktopOAuthConfig("c", "s")), "1//r", "ya29.test", Long.MAX_VALUE, grantedScope = granted), "lib", "Streaming")
        withTimeout(5_000) { queue.status.first { it.isRunning } }
        queue
    }

    private fun write(folder: Path, relative: String, bytes: ByteArray = relative.toByteArray()): Path =
        folder.resolve(relative).also { Files.createDirectories(it.parent); Files.write(it, bytes) }

    private suspend fun detect(queue: ImportQueue) {
        queue.scanOnce()
        now += 130_000
        queue.scanOnce()
    }

    private suspend fun ImportQueue.uploadAll() { while (uploadNext()) Unit }

    private suspend fun entry(file: Path) = db.importQueueDao().observeAll().first().single { it.localPath == file.toString() }

    /** Every file on Drive below the library, with its folders. */
    private fun onDrive(parent: String = "lib", path: String = ""): Set<String> = drive.childrenOf(parent).flatMap {
        if (it.bytes != null) listOf(path + it.name) else onDrive(it.id, "$path${it.name}/")
    }.toSet()

    @Test
    fun sureDownloadsUploadUnderTheirLibraryNames() = runBlocking {
        minutes = 123
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val film = write(movies, "Jumanji.The.Next.Level.2019.2160p.BluRay.x265-GRP/Jumanji.The.Next.Level.2019.2160p.BluRay.x265-GRP.MKV")
        write(movies, "Jumanji.The.Next.Level.2019.2160p.BluRay.x265-GRP/Jumanji.The.Next.Level.2019.2160p.BluRay.x265-GRP.Sample.mkv")
        val pack = "Californication.S01-S07.BDrip.Hun.Eng.x264-DenZo"
        write(series, "$pack/S02/californication.s02e03.bdrip-denzo.mkv")
        write(series, "$pack/sample.cal.bdrip-denzo.mkv")
        write(movies, "Solar.Opposites.S03E04.1080p.WEB-VARYG.mkv")
        detect(queue)
        queue.uploadAll()

        assertEquals(
            setOf(
                "Films/Jumanji The Next Level (2019).mkv",
                "Series/Californication (2007)/Season 02/Californication S02E03.mkv",
                "Series/Solar Opposites (2020)/Season 03/Solar Opposites S03E04.mkv"
            ), onDrive()
        )
        assertTrue("the local file keeps its name", Files.exists(film))
        detect(queue)
        assertTrue("nothing twice", !queue.uploadNext())
    }

    @Test
    fun anUnsureFilmWaitsForTheUsersAnswer() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        val several = write(movies, "Alpha.2018.1080p.mkv")
        minutes = 40
        val short = write(movies, "Jumanji.The.Next.Level.2019.1080p.mkv")
        detect(queue)
        assertEquals(ImportState.NEEDS_REVIEW, entry(several).state)
        assertEquals("Is this really Jumanji: The Next Level?", entry(short).message)
        val length = queue.questions.value.getValue(entry(short).importKey)
        assertEquals(40 * 60 to 123 * 60, length.fileSeconds to length.filmSeconds)
        queue.uploadAll()
        assertTrue(onDrive().isEmpty())

        val answers = queue.questions.value.getValue(entry(several).importKey).answers
        assertEquals(setOf("2018 · 96 min", "2018 · 90 min"), answers.map { it.note }.toSet())
        queue.answer(entry(several).importKey, answers.first()).join()
        queue.cancel(entry(short).importKey).join()
        queue.uploadAll()
        assertEquals(setOf("Films/Alpha (2018).mkv"), onDrive())
        assertTrue(queue.questions.value.isEmpty())
    }

    @Test
    fun oneAnswerAboutAShowCountsForAllItsFilesAndAfterARestart() = runBlocking {
        val first = queue()
        first.setFolder(settings, ImportFolderKind.SERIES, series)
        val one = write(series, "Echo.S01E01.1080p.mkv")
        val two = write(series, "Echo.S01E02.1080p.mkv")
        detect(first)
        assertEquals("Which Echo is this?", entry(one).message)
        first.detach()

        val second = queue()
        val question = second.questions.value.getValue(entry(two).importKey)
        assertEquals(listOf("Echo (2019)", "Echo (2024)"), question.answers.map { it.pickedName })
        second.answer(entry(two).importKey, question.answers.last()).join()
        second.uploadAll()
        val third = queue()
        write(series, "Echo.S01E03.1080p.mkv")
        detect(third)
        third.uploadAll()
        assertEquals((1..3).map { "Series/Echo (2024)/Season 01/Echo S01E0$it.mkv" }.toSet(), onDrive())
    }

    @Test
    fun undoTakesAnAnswerBackForEveryFileThatIsNotOnDriveYet() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val one = write(series, "Echo.S01E01.1080p.mkv")
        val two = write(series, "Echo.S01E02.1080p.mkv")
        detect(queue)
        suspend fun items() = reviewItems(queue.entries.first(), queue.questions.value, queue.answered.value)
        assertEquals("one question for the show", 2, items().single().importKeys.size)

        val key = items().single().key
        queue.answer(key, items().single().question.answers.last()).join()
        assertEquals("Uploads as Echo (2024)", items().single().answered?.text)
        queue.uploadNext()
        queue.undo(queue.answered.value.single()).join()
        val (done, waiting) = listOf(entry(one), entry(two)).partition { it.state == ImportState.DONE }
        assertEquals(listOf(ImportState.NEEDS_REVIEW to null), waiting.map { it.state to it.targetFolderPath })
        assertEquals(1, done.size)
        assertEquals(waiting.map { it.importKey }, items().single().importKeys)
        assertTrue("nothing asked goes up", !queue.uploadNext())

        // The show isn't remembered: another answer counts.
        queue.answer(waiting.single().importKey, items().single().question.answers.first()).join()
        queue.uploadAll()
        assertEquals(setOf("Echo (2024)", "Echo (2019)"), drive.childrenOf("series").map { it.name }.toSet())
    }

    @Test
    fun dontUploadCountsForTheWholeQuestionAndCanBeTakenBackOrRetried() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        val file = write(movies, "Alpha.2018.1080p.mkv")
        detect(queue)
        val key = entry(file).importKey
        queue.dontUpload(key).join()
        assertEquals(ImportState.CANCELLED, entry(file).state)
        queue.undo(queue.answered.value.single()).join()
        assertEquals(ImportState.NEEDS_REVIEW, entry(file).state)
        queue.dontUpload(key).join()
        queue.retry(key).join()
        assertNull("asked again, not hidden by the old answer", reviewItems(queue.entries.first(), queue.questions.value, queue.answered.value).single().answered)
    }

    /** The show told and taken back isn't used for the next file either. */
    @Test
    fun afterUndoANewFileIsAskedAbout() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val one = write(series, "Echo.S01E01.1080p.mkv")
        detect(queue)
        val key = entry(one).importKey
        queue.answer(key, queue.questions.value.getValue(key).answers.last()).join()
        queue.undo(queue.answered.value.single()).join()
        val two = write(series, "Echo.S01E02.1080p.mkv")
        detect(queue)
        assertEquals(ImportState.NEEDS_REVIEW, entry(two).state)
        assertEquals("Which Echo is this?", entry(two).message)
    }

    /** The folder and the file name two shows: the answer settles it, instead of the same question again. */
    @Test
    fun theUsersShowCountsWhenTheFolderAndTheFileDisagree() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val file = write(series, "Californication.S01.1080p.WEB.H264-GRP/Solar.Opposites.S01E02.1080p-GRP.mkv")
        detect(queue)
        val key = entry(file).importKey
        val question = queue.questions.value.getValue(key)
        assertEquals(setOf("Californication (2007)", "Solar Opposites (2020)"), question.answers.map { it.pickedName }.toSet())
        queue.answer(key, question.answers.first { it.label == "Californication" }).join()
        assertTrue("not the same question again", queue.questions.value[key] != question)
        assertTrue(entry(file).message != question.title)
    }

    /** "Choose…" starts with what else has the file's title. */
    @Test
    fun chooseOffersTheOthersBeforeAnythingIsTyped() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        minutes = 40
        val file = write(movies, "Jumanji.The.Next.Level.2019.1080p.mkv")
        detect(queue)
        val key = entry(file).importKey
        assertTrue("already offered", queue.searchAnswers(key, "").isEmpty())
        assertEquals(1, queue.searchAnswers(key, "jumanji the next level").size)
    }

    /** What the version before the question card saved has no title: the file is looked up again. */
    @Test
    fun questionsSavedByAnOlderVersionAreAskedAgain() = runBlocking {
        val first = queue()
        first.setFolder(settings, ImportFolderKind.SERIES, series)
        val file = write(series, "Echo.S01E01.1080p.mkv")
        detect(first)
        first.detach()
        val key = entry(file).importKey
        File(dir, "import-answers.json").writeText(
            """{"shows":{"ted":{"tmdbId":9,"title":"Ted","year":2024,"folder":"Ted (2024)"}},"uploadAnyway":["x"],"questions":{${JSONObject.quote(key)}:{"showKey":"echo","canUploadAnyway":false,"answers":[{"label":"Echo (2019)"}]}}}"""
        )
        val saved = ImportAnswers(File(dir, "import-answers.json"))
        assertEquals("Ted", saved.show("ted")?.title)
        assertTrue(saved.mayUploadAnyway("x"))

        val second = queue()
        second.scanOnce()
        assertEquals("Which Echo is this?", second.questions.value.getValue(key).title)
    }

    /** Neither the file nor a folder says the show: the user finds it, for this download only. */
    @Test
    fun aFileWithoutAShowNameIsFoundByTheUser() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val file = write(series, "Season 1/S01E02.mkv")
        detect(queue)
        val key = entry(file).importKey
        assertEquals("Which series is this?", entry(file).message)
        queue.answer(key, queue.searchAnswers(key, "californication").single()).join()
        queue.uploadAll()
        assertEquals(setOf("Series/Californication (2007)/Season 01/Californication S01E02.mkv"), onDrive())
    }

    /** The show that is on Drive already is the one meant; its folder is used, not a second one made. */
    @Test
    fun aShowInTheLibraryNeedsNoQuestion() = runBlocking {
        drive.folder("Echo (2019)", "series")
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        write(series, "Echo.S01.1080p.WEB-GRP/Echo.S01E02.1080p.WEB-GRP.mkv")
        detect(queue)
        queue.uploadAll()
        assertEquals(setOf("Series/Echo (2019)/Season 01/Echo S01E02.mkv"), onDrive())
    }

    /** Boss's own file: the release counts the Halloween special as the season's twelfth episode. */
    @Test
    fun aNumberTheSeasonDoesntHaveIsAskedWithTheSpecialsOfThatTime() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.SERIES, series)
        val file = write(series, "Solar.Opposites.S03.1080p.WEB.H264-VARYG/Solar.Opposites.S03E12.1080p-VARYG.mkv")
        detect(queue)
        assertEquals("Which episode of Solar Opposites is this?", entry(file).message)
        assertEquals("Season 3 ends at episode 11.", queue.questions.value.getValue(entry(file).importKey).note)
        val answer = queue.questions.value.getValue(entry(file).importKey).answers.single()
        assertEquals("Special 2" to "A Sinister Halloween Special", answer.label to answer.note)
        val all = queue.searchAnswers(entry(file).importKey, "")
        assertEquals(listOf("S03E01", "Special 1"), listOf(all.first().label, all[11].label))
        assertEquals("the same place as the offered answer", answer, all.single { it.label == answer.label })
        queue.answer(entry(file).importKey, answer).join()
        queue.uploadAll()
        assertEquals(setOf("Series/Solar Opposites (2020)/Season 00/Solar Opposites S00E02.mkv"), onDrive())
    }

    @Test
    fun withoutTmdbNothingIsGuessedAndItGoesOnByItself() = runBlocking {
        offline = true
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        val file = write(movies, "Jumanji.The.Next.Level.2019.1080p.mkv")
        detect(queue)
        assertEquals("Waiting to be looked up on TMDB.", entry(file).message)
        assertNull(queue.questions.value[entry(file).importKey])

        offline = false
        now += 5 * 60_000
        queue.scanOnce()
        assertEquals(ImportState.QUEUED, entry(file).state)
        assertEquals("Jumanji The Next Level (2019).mkv", entry(file).fileName)
    }

    @Test
    fun existingDownloadsAreLookedUpOnlyWhenAsked() = runBlocking {
        val file = write(movies, "Jumanji.The.Next.Level.2019.1080p.mkv")
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        detect(queue)
        assertEquals(ImportState.SKIPPED, entry(file).state)
        queue.uploadExisting(settings, db, ImportFolderKind.MOVIES)
        queue.uploadAll()
        assertEquals(setOf("Films/Jumanji The Next Level (2019).mkv"), onDrive())
    }

    @Test
    fun aFileWithAnEmptyPartUploadsOnlyWhenTheUserSaysSo() = runBlocking {
        val queue = queue()
        queue.setFolder(settings, ImportFolderKind.MOVIES, movies)
        val file = write(movies, "Dune (2021).mkv", ByteArray(3 * 1024 * 1024).also { it.fill(1, 0, 1024 * 1024) })
        detect(queue)
        queue.uploadAll()
        assertEquals(ImportState.NEEDS_REVIEW, entry(file).state)
        assertTrue(queue.questions.value.getValue(entry(file).importKey).canUploadAnyway)
        assertEquals(33, queue.questions.value.getValue(entry(file).importKey).emptyPercent)
        assertTrue(onDrive().isEmpty())
        queue.uploadAnyway(entry(file).importKey).join()
        queue.uploadAll()
        assertEquals(setOf("Films/Dune (2021).mkv"), onDrive())
    }
}

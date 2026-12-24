package com.drivecinema.desktop.importer

import com.drivecinema.app.core.logging.AppLog
import com.drivecinema.desktop.host.PrivateFiles
import com.drivecinema.desktop.local.LibraryName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A TMDB show and its folder in the library ("Ted (2024)"). */
data class ShowChoice(val tmdbId: Int, val title: String, val year: Int?, val folderName: String)

/** One thing a waiting file may be: a film or an episode with its place on Drive, or a show, which answers for all its files. */
data class ImportAnswer(
    val label: String, val folderPath: String? = null, val fileName: String? = null, val show: ShowChoice? = null,
    /** What tells it from the others: "2018 · 96 min". */
    val note: String? = null,
    val posterPath: String? = null
) {
    /** How the user picked it: "Echo (2024)", or with what told it from the others: "Alpha, 2018 · 96 min", "Special 2, Christmas". */
    val pickedName: String
        get() = show?.folderName ?: note?.takeUnless { it.all(Char::isDigit) }?.let { "$label, $it" } ?: fileName?.substringBeforeLast('.') ?: label
}

/** What the user is asked about a file that needs review. */
data class ImportQuestion(
    val title: String,
    /** The best first. */
    val answers: List<ImportAnswer> = emptyList(),
    /** The show's name as the files say it: one answer counts for every file with it. */
    val showKey: String? = null,
    /** The file has an empty part: "Upload anyway". */
    val canUploadAnyway: Boolean = false,
    /** Why it is asked. */
    val note: String? = null,
    val posterPath: String? = null,
    /** The show, when only the episode is asked. */
    val show: ShowChoice? = null,
    /** The file's episode number and its season's last one, when the season ends before it. */
    val episode: Int? = null,
    val lastEpisode: Int? = null,
    /** The lengths that don't fit. */
    val fileSeconds: Int? = null,
    val filmSeconds: Int? = null,
    /** How far into the file its empty part is. */
    val emptyPercent: Int? = null
) {
    val asksShow: Boolean get() = showKey != null && show == null
}

/**
 * The open questions about import files, and the user's answers that go on counting (FEAT-029), in one JSON file in the
 * app's data directory. Losing it only means being asked again. [file]: null keeps them in memory (tests).
 */
class ImportAnswers(private val file: File?) {
    private val shows = HashMap<String, ShowChoice>()
    private val uploadAnyway = HashSet<String>()
    private val _questions = MutableStateFlow<Map<String, ImportQuestion>>(emptyMap())
    /** By the entry's importKey. */
    val questions: StateFlow<Map<String, ImportQuestion>> = _questions.asStateFlow()
    private val _posters = MutableStateFlow<Map<String, String>>(emptyMap())
    /** TMDB poster paths of the recognised files, by the entry's importKey. */
    val posters: StateFlow<Map<String, String>> = _posters.asStateFlow()

    private val _names = MutableStateFlow<Map<String, LibraryName>>(emptyMap())
    /** What the recognised downloads of folders that don't upload are (FEAT-030); the others' names are in the queue. */
    val names: StateFlow<Map<String, LibraryName>> = _names.asStateFlow()

    /** Files whose question an older version saved, without what the page shows now: to be looked up again. */
    var outdated: Set<String> = emptySet()
        private set

    init {
        file?.takeIf { it.exists() }?.let { saved ->
            runCatching { load(JSONObject(saved.readText())) }.onFailure { AppLog.w("ImportAnswers", "Unreadable ${saved.name}: ${it.message}") }
        }
    }

    @Synchronized
    fun show(showKey: String): ShowChoice? = shows[showKey]

    @Synchronized
    fun rememberShow(showKey: String, show: ShowChoice) {
        shows[showKey] = show
        save()
    }

    @Synchronized
    fun ask(importKey: String, question: ImportQuestion) {
        _questions.value += importKey to question
        save()
    }

    /** Answered, or not asked any more. */
    @Synchronized
    fun close(importKey: String) {
        if (importKey !in _questions.value) return
        _questions.value -= importKey
        save()
    }

    /** The user takes the answer to [asked] back. */
    @Synchronized
    fun forget(asked: Map<String, ImportQuestion>) {
        asked.forEach { (importKey, question) ->
            if (question.asksShow) shows -= question.showKey!!
            uploadAnyway -= importKey
        }
        save()
    }

    @Synchronized
    fun setPoster(importKey: String, posterPath: String) {
        if (_posters.value[importKey] == posterPath) return
        _posters.value += importKey to posterPath
        save()
    }

    @Synchronized
    fun rememberNames(names: Map<String, LibraryName>) {
        _names.value += names
        save()
    }

    /** [folder] is read as another kind now. */
    @Synchronized
    fun forgetNames(folder: String) {
        _names.value = _names.value.filterKeys { !isInFolder(it.substringBeforeLast('|').substringBeforeLast('|'), folder) }
        save()
    }

    @Synchronized
    fun mayUploadAnyway(importKey: String): Boolean = importKey in uploadAnyway

    @Synchronized
    fun allowUploadAnyway(importKey: String) {
        uploadAnyway += importKey
        _questions.value -= importKey
        save()
    }

    private fun save() {
        if (file == null) return
        val root = JSONObject()
            .put("shows", JSONObject().apply { shows.forEach { (key, show) -> put(key, toJson(show)) } })
            .put("uploadAnyway", JSONArray(uploadAnyway))
            .put("posters", JSONObject(_posters.value))
            .put("names", JSONObject().apply { _names.value.forEach { (key, name) -> put(key, JSONObject().put("folder", name.folderPath).put("file", name.fileName)) } })
            .put("questions", JSONObject().apply { _questions.value.forEach { (key, question) -> put(key, toJson(question)) } })
        PrivateFiles.write(file, root.toString().toByteArray())
    }

    private fun load(root: JSONObject) {
        root.getJSONObject("shows").let { json -> json.keySet().forEach { shows[it] = showOf(json.getJSONObject(it)) } }
        root.getJSONArray("uploadAnyway").let { json -> (0 until json.length()).forEach { uploadAnyway += json.getString(it) } }
        _posters.value = root.optJSONObject("posters")?.let { json -> json.keySet().associateWith { json.getString(it) } }.orEmpty()
        _names.value = root.optJSONObject("names")?.let { json ->
            json.keySet().associateWith { key -> json.getJSONObject(key).let { LibraryName(it.getString("folder"), it.getString("file")) } }
        }.orEmpty()
        val questions = root.getJSONObject("questions").let { json -> json.keySet().associateWith { json.getJSONObject(it) } }
        outdated = questions.filterValues { !it.has("title") }.keys
        _questions.value = (questions - outdated).mapValues { questionOf(it.value) }
    }

    // JSONObject leaves out what is null.
    private fun toJson(show: ShowChoice) =
        JSONObject().put("tmdbId", show.tmdbId).put("title", show.title).put("year", show.year).put("folder", show.folderName)

    private fun showOf(json: JSONObject) = ShowChoice(
        json.getInt("tmdbId"), json.getString("title"), json.optInt("year").takeIf { it != 0 }, json.getString("folder")
    )

    private fun toJson(question: ImportQuestion) = JSONObject()
        .put("title", question.title)
        .put("note", question.note)
        .put("poster", question.posterPath)
        .put("show", question.show?.let(::toJson))
        .put("episode", question.episode)
        .put("lastEpisode", question.lastEpisode)
        .put("fileSeconds", question.fileSeconds)
        .put("filmSeconds", question.filmSeconds)
        .put("emptyPercent", question.emptyPercent)
        .put("showKey", question.showKey)
        .put("canUploadAnyway", question.canUploadAnyway)
        .put("answers", JSONArray(question.answers.map { answer ->
            JSONObject().put("label", answer.label).put("folder", answer.folderPath).put("file", answer.fileName).put("show", answer.show?.let(::toJson))
                .put("note", answer.note).put("poster", answer.posterPath)
        }))

    private fun JSONObject.text(name: String) = optString(name).ifEmpty { null }
    private fun JSONObject.number(name: String) = if (has(name)) getInt(name) else null

    private fun questionOf(json: JSONObject) = ImportQuestion(
        title = json.getString("title"),
        note = json.text("note"),
        posterPath = json.text("poster"),
        show = json.optJSONObject("show")?.let(::showOf),
        episode = json.number("episode"),
        lastEpisode = json.number("lastEpisode"),
        fileSeconds = json.number("fileSeconds"),
        filmSeconds = json.number("filmSeconds"),
        emptyPercent = json.number("emptyPercent"),
        answers = json.getJSONArray("answers").let { array -> (0 until array.length()).map { array.getJSONObject(it) } }.map {
            ImportAnswer(it.getString("label"), it.text("folder"), it.text("file"), it.optJSONObject("show")?.let(::showOf), it.text("note"), it.text("poster"))
        },
        showKey = json.text("showKey"),
        canUploadAnyway = json.getBoolean("canUploadAnyway")
    )
}

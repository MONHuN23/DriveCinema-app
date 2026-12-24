package com.drivecinema.app.core.naming

import com.drivecinema.app.core.metadata.CachedTmdbEpisodeSource
import com.drivecinema.app.core.metadata.CandidateFile
import com.drivecinema.app.core.metadata.EpisodeIdentifier
import com.drivecinema.app.core.metadata.EpisodeTitleMatcher
import com.drivecinema.app.core.metadata.Identification
import com.drivecinema.app.core.metadata.IdentificationDecision
import com.drivecinema.app.core.metadata.IdentifyBatchOptions
import com.drivecinema.app.core.metadata.MatchEvidence
import com.drivecinema.app.core.metadata.TmdbClient
import com.drivecinema.app.core.metadata.TmdbEpisode
import com.drivecinema.app.core.metadata.TmdbMetadata
import com.drivecinema.app.core.metadata.TmdbSeason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.Normalizer

/** A file's folder and name. [folder] is whatever the caller tells folders apart by: a path, a Drive ID. */
data class FilePlace(val folder: String, val name: String) {
    /** Windows and Drive for desktop don't tell "Show.mkv" from "show.mkv", nor two spellings of "ő". */
    val key: Pair<String, String> get() = fold(folder) to fold(name)

    private fun fold(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase()
}

/** A file that is already there: a video, a subtitle or anything else a new name may collide with. */
data class StoredFile(val id: String, val place: FilePlace)

/** A subtitle that goes with its video: "x.hu.srt" next to "x.mkv" becomes "Show S01E04.hu.srt". */
data class CompanionSubtitleOp(val fileId: String, val from: FilePlace, val to: FilePlace)

data class RenameOp(val fileId: String, val from: FilePlace, val to: FilePlace, val companions: List<CompanionSubtitleOp>)

/**
 * What applying a batch does, worked out before anything is touched (FEAT-024; the PC carries it out in FEAT-025).
 * [steps] are the single moves in an order in which no name is ever taken: files that swap names, and names that only
 * change their capitals, go through a temporary one.
 */
data class BulkRenamePlan(
    val ops: List<RenameOp>,
    /** Left out, since the new name (or a subtitle's) is another file's: by video ID, the place that is taken. */
    val collisions: Map<String, FilePlace>,
    val steps: List<Step>
) {
    data class Step(val fileId: String, val from: FilePlace, val to: FilePlace)

    companion object {
        private val SUBTITLES = setOf("srt", "ass", "ssa", "vtt", "sub", "idx")

        /**
         * The plan for the files of [decisions] (those the user applies). [existing]: every file in the folders they are
         * in and go to. [targetFolder] turns a season folder's name into the caller's folder. [batchId] makes the
         * temporary names unique.
         */
        fun of(
            decisions: List<IdentificationDecision>,
            existing: Collection<StoredFile>,
            batchId: String,
            targetFolder: (seasonFolder: String?) -> String
        ): BulkRenamePlan {
            val videos = decisions.map { it.file }.associateBy { it.id }
            val others = existing.filter { it.id !in videos }
            val companions = companionsOf(decisions.map { it.file }, existing)
            val wanted = decisions.mapNotNull { decision ->
                val target = decision.target ?: return@mapNotNull null
                val to = FilePlace(targetFolder(target.seasonFolder), target.fileName)
                val stem = to.name.substringBeforeLast('.')
                RenameOp(decision.file.id, FilePlace(decision.file.folder, decision.file.name), to,
                    companions[decision.file.id].orEmpty().map { (file, suffix) ->
                        CompanionSubtitleOp(file.id, file.place, FilePlace(to.folder, stem + suffix))
                    })
            }

            // A file that has to stay keeps its place taken, which may stop another one: again until nothing changes.
            val collisions = mutableMapOf<String, FilePlace>()
            var ops = wanted
            do {
                val moving = ops.flatMap { op -> op.companions.map { it.fileId } + op.fileId }.toSet()
                val staying = (others.filter { it.id !in moving }.map { it.place } +
                    videos.values.filter { it.id !in moving }.map { FilePlace(it.folder, it.name) }).map { it.key }.toSet()
                val claims = ops.flatMap { op -> places(op) }.groupingBy { it.key }.eachCount()
                val stopped = ops.mapNotNull { op ->
                    places(op).firstOrNull { it.key in staying || claims.getValue(it.key) > 1 }?.let { op.fileId to it }
                }
                collisions += stopped
                ops = ops.filter { it.fileId !in collisions }
            } while (stopped.isNotEmpty())

            val changed = ops.filter { op -> op.from != op.to || op.companions.any { it.from != it.to } }
            return BulkRenamePlan(changed, collisions, steps(changed, batchId))
        }

        private fun places(op: RenameOp) = op.companions.map { it.to } + op.to

        /** Each video's subtitles and what follows its name in theirs (".en.forced.srt"); the longest video name wins. */
        fun companionsOf(videos: List<CandidateFile>, existing: Collection<StoredFile>): Map<String, List<Pair<StoredFile, String>>> {
            val byFolder = videos.groupBy { it.folder }
            return existing.filter { it.place.name.substringAfterLast('.', "").lowercase() in SUBTITLES }.mapNotNull { subtitle ->
                val name = subtitle.place.name
                byFolder[subtitle.place.folder].orEmpty()
                    .map { it to it.name.substringBeforeLast('.') }
                    .filter { (_, stem) -> name.startsWith("$stem.", ignoreCase = true) }
                    .maxByOrNull { (_, stem) -> stem.length }
                    ?.let { (video, stem) -> video.id to (subtitle to name.substring(stem.length)) }
            }.groupBy({ it.first }, { it.second })
        }

        private fun steps(ops: List<RenameOp>, batchId: String): List<Step> {
            val pending = ops.flatMap { op -> listOf(Step(op.fileId, op.from, op.to)) + op.companions.map { Step(it.fileId, it.from, it.to) } }
                .filter { it.from != it.to }.toMutableList()
            val steps = mutableListOf<Step>()
            while (pending.isNotEmpty()) {
                val occupied = pending.map { it.from.key }.toSet()
                val free = pending.filter { it.to.key !in occupied }
                if (free.isNotEmpty()) {
                    steps += free
                    pending -= free.toSet()
                } else {
                    // Only cycles are left (a name that changes its capitals is one of one file): step one file aside.
                    val first = pending.removeAt(0)
                    val aside = FilePlace(first.from.folder, "${first.from.name}.dc-tmp-$batchId")
                    steps += Step(first.fileId, first.from, aside)
                    pending += Step(first.fileId, aside, first.to)
                }
            }
            return steps
        }
    }
}

sealed interface BulkRenameState {
    data object Idle : BulkRenameState
    data object Loading : BulkRenameState
    /** TMDB couldn't be asked. */
    data object Failed : BulkRenameState
    data class Ready(
        val show: TmdbMetadata,
        val identification: Identification,
        /** The files to rename: the safe ones at first, then what the user ticks. */
        val checked: Set<String>
    ) : BulkRenameState {
        /** The files that keep their names until the user says what they are. */
        val needDecision: Int get() = identification.decisions.count { !it.autoChecked && it.file.id !in checked }

        fun canCheck(decision: IdentificationDecision): Boolean =
            decision.target != null && MatchEvidence.READBACK_FAILED !in decision.evidence

        fun plan(existing: Collection<StoredFile>, batchId: String, targetFolder: (String?) -> String): BulkRenamePlan =
            BulkRenamePlan.of(identification.decisions.filter { it.file.id in checked }, existing, batchId, targetFolder)
    }
}

/** The bulk organizer's state (FEAT-024): the files of one show, the user's answers, and what is to be renamed. */
class BulkRenameModel(private val scope: CoroutineScope, private val tmdb: TmdbClient) {

    // Kept for the screen's lifetime, so an answer from the user asks TMDB nothing again.
    private val source = CachedTmdbEpisodeSource(tmdb)
    private val identifier = EpisodeIdentifier(source)
    private val _state = MutableStateFlow<BulkRenameState>(BulkRenameState.Idle)
    val state: StateFlow<BulkRenameState> = _state.asStateFlow()

    private var job: Job? = null
    private var show: TmdbMetadata? = null
    private var files: List<CandidateFile> = emptyList()
    private var options = IdentifyBatchOptions()
    /** The user's ticks (file ID to on or off), which stay when the files are read again. */
    private var ticks: Map<String, Boolean> = emptyMap()

    /** [folderTitle]: the series folder's title, when the files are in one already. [picks]: answers given before. */
    fun load(show: TmdbMetadata, files: List<CandidateFile>, folderTitle: String? = null, picks: Map<String, List<TmdbEpisode>> = emptyMap()) {
        this.show = show
        this.files = files
        options = IdentifyBatchOptions(folderTitle = folderTitle, picks = picks)
        ticks = emptyMap()
        _state.value = BulkRenameState.Loading
        identify(findOtherTitles = true)
    }

    fun retry() {
        _state.value = BulkRenameState.Loading
        identify(findOtherTitles = true)
    }

    /** The same files, with more known about them (FEAT-026); the user's picks stay. */
    fun update(files: List<CandidateFile>) {
        // A tick was for the name shown then: not for whatever the file is taken for now.
        val changed = files.toSet() - this.files.toSet()
        ticks = ticks - changed.filter { ticks[it.id] == true }.map { it.id }.toSet()
        this.files = files
        identify()
    }

    /** The season of the files that don't say theirs; null: ask again. */
    fun setSeason(season: Int?) {
        options = options.copy(season = season)
        identify()
    }

    /** The user says what file [fileId] is; null takes it back. */
    fun pick(fileId: String, episodes: List<TmdbEpisode>?) {
        options = options.copy(picks = if (episodes.isNullOrEmpty()) options.picks - fileId else options.picks + (fileId to episodes))
        ticks = ticks - fileId
        identify()
    }

    /** What [pick] can choose from: the show's seasons and a season's episodes (a season already read asks nothing). */
    suspend fun seasons(): List<TmdbSeason> = show?.let { source.seasons(it.tmdbId).getOrNull() }.orEmpty()

    suspend fun episodes(season: Int): Result<List<TmdbEpisode>> =
        show?.let { source.episodes(it.tmdbId, season) } ?: Result.success(emptyList())

    /** Forgets the files. */
    fun clear() {
        job?.cancel()
        show = null
        _state.value = BulkRenameState.Idle
    }

    fun setChecked(fileId: String, checked: Boolean) {
        ticks = ticks + (fileId to checked)
        _state.update { if (it is BulkRenameState.Ready) it.copy(checked = checkedOf(it)) else it }
    }

    private fun checkedOf(ready: BulkRenameState.Ready): Set<String> = ready.identification.decisions
        .filter { ready.canCheck(it) && (ticks[it.file.id] ?: it.autoChecked) }.map { it.file.id }.toSet()

    private fun identify(findOtherTitles: Boolean = false) {
        val show = show ?: return
        job?.cancel()
        job = scope.launch {
            if (findOtherTitles) {
                // Only a help: without it a file named in Hungarian may need the user's eye.
                val hungarian = tmdb.getTvDetails(show.tmdbId, EpisodeTitleMatcher.HUNGARIAN_CODE).getOrNull()?.title
                options = options.copy(otherTitles = listOfNotNull(hungarian?.ifBlank { null }))
            }
            _state.value = identifier.identify(show, files, options).fold(
                onSuccess = { found -> BulkRenameState.Ready(show, found, emptySet()).let { it.copy(checked = checkedOf(it)) } },
                onFailure = { BulkRenameState.Failed }
            )
        }
    }
}

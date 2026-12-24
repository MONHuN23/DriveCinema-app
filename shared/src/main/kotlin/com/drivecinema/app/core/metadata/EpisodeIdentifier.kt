package com.drivecinema.app.core.metadata

import java.time.LocalDate

/** A video to identify, wherever it is stored. */
data class CandidateFile(
    /** A path or a Drive file ID. */
    val id: String,
    val name: String,
    /** Where it is: whatever the caller tells folders apart by (a path, a Drive ID). Files of one folder are read together. */
    val folder: String,
    /** Its season folder's name; null directly in the series folder, or for a loose file. */
    val seasonFolderName: String? = null,
    /** From Drive's listing or the file's header; null when unknown. */
    val durationSeconds: Int? = null,
    /** From Drive's listing; null when unknown. */
    val sizeBytes: Long? = null,
    /** What the file's header says (FEAT-026); null when it wasn't read. */
    val container: ContainerInfo? = null,
    /** What OpenSubtitles knows the file as, by its hash. */
    val hashMatches: List<HashMatch> = emptyList(),
    /** The first lines of the subtitles next to it ([SubtitleCueReader]). */
    val subtitleTexts: List<String> = emptyList()
)

/** Why a file is taken for an episode, or ([blocks]) why the user has to look at it first. */
enum class MatchEvidence(val blocks: Boolean = false) {
    /** The name has the season and the episode ("S02E07", "2. évad 7. rész"). */
    PARSED_SEASON_EPISODE,
    /** The season is known without the name: the season folder's, the one the user gave, or the show's only one. */
    FOLDER_SEASON,
    /** Another file of the folder is numbered in the same way, or the name has nothing but the number and its episode's title. */
    FOLDER_CONSENSUS,
    /** A number counted through the seasons ("One Piece - 1171"). */
    RUNNING_NUMBER_MAPPED,
    AIR_DATE_MATCH,
    EXACT_TITLE_EN,
    EXACT_TITLE_HU,
    EXACT_TITLE_ORIG,
    /** The title is similar; never enough alone. */
    FUZZY_TITLE,
    /** The file is as long as TMDB says (±20%). */
    RUNTIME_CORROBORATED,
    /** The title or the numbers in the file's header. */
    CONTAINER_TAG,
    /** OpenSubtitles knows the file as this episode; its users may be wrong, so never enough alone. */
    OPENSUBTITLES_HASH,
    /** The subtitles show the title in the first minutes; never enough alone. */
    SUBTITLE_TEXT_CUE,
    USER_PICKED,

    /** The folder and the file name different seasons. */
    SEASON_CONFLICT(true),
    /** The title in the name is another episode's. */
    TITLE_CONFLICT(true),
    /** The file's header, or OpenSubtitles, says another episode than the name. */
    CLUE_CONFLICT(true),
    /** More than 35% longer or shorter than TMDB says: another episode, or two in one file. */
    RUNTIME_CONFLICT(true),
    /** Another file of the batch is the same episode. */
    DUPLICATE_TARGET(true),
    /** A file with several episodes. */
    MULTI_EPISODE(true),
    /** A number without a season, in a show with several. */
    AMBIGUOUS_SEASON(true),
    /** Another episode's title fits (nearly) as well. */
    AMBIGUOUS_TITLE_MARGIN(true),
    /** Read as a special from "Specials/", "SP01" or "OVA 1"; TMDB may number its specials in another way. */
    SPECIALS_INFERRED(true),
    /** In an "Extras" or "Sample" folder, or a sample itself: maybe not the episode, only something about it. */
    EXTRA_VIDEO(true),
    /** The app wouldn't read the new name as this episode. */
    READBACK_FAILED(true)
}

data class IdentificationDecision(
    val file: CandidateFile,
    /** Several for a double episode; empty when the file couldn't be identified. */
    val episodes: List<TmdbEpisode>,
    val evidence: Set<MatchEvidence>,
    /** The season folder and name to use; null without an episode. */
    val target: FolderCheck.Suggestion?,
    /** Safe to apply without a question (docs/research/episode-identification.md §6.3). */
    val autoChecked: Boolean,
    /** Other episodes it may be, to offer with the question: the other reading of a conflict, each season's "04". */
    val alternatives: List<TmdbEpisode> = emptyList()
)

data class IdentifyBatchOptions(
    /** The season of the files whose name and folder have none. */
    val season: Int? = null,
    /** The series folder's title, when it isn't the show's ("Bleach Thousand-Year Blood War"). */
    val folderTitle: String? = null,
    /** The show's other names ("Totál Szívás"), which aren't part of an episode's title. */
    val otherTitles: List<String> = emptyList(),
    /** The user's own answers by file ID. */
    val picks: Map<String, List<TmdbEpisode>> = emptyMap(),
    val today: LocalDate = LocalDate.now()
)

data class Identification(
    val decisions: List<IdentificationDecision>,
    /** Aired episodes no file is, of the seasons the files belong to. */
    val missing: List<TmdbEpisode>,
    /** The episodes' Hungarian titles by [TmdbEpisode.key], of the seasons that were read. */
    val hungarianTitles: Map<Pair<Int, Int>, String>
)

/**
 * Tells which episodes of a known show a batch of files are, and the names to give them (FEAT-024): the numbers in the
 * names, read with the app's own rules ([SeriesLayout], [SeriesEpisodeMatcher]), then the titles in English, Hungarian
 * and the show's own language, checked against the lengths. Asks only TMDB; renames nothing. Every reason is named
 * ([MatchEvidence]), and only a file with firm evidence and nothing against it is [IdentificationDecision.autoChecked].
 */
class EpisodeIdentifier(private val source: TmdbEpisodeSource) {

    private class Reading(val file: CandidateFile) {
        var season: Int? = null
        var episode: Int? = null
        var lastEpisode: Int? = null
        var date: LocalDate? = null
        var title: String? = null
        var titleLength = 0
        var beforeNumber = ""
        var episodes: List<TmdbEpisode> = emptyList()
        val alternatives = mutableListOf<TmdbEpisode>()
        val evidence = mutableSetOf<MatchEvidence>()

        val pairs: List<Pair<Int, Int>>
            get() = season?.let { s -> episode?.let { e -> (e..(lastEpisode ?: e)).map { s to it } } }.orEmpty()
    }

    private class RequestFailed(cause: Throwable) : Exception(cause)

    /** Fails when TMDB can't be asked: "not found" must not mean "offline". */
    suspend fun identify(
        show: TmdbMetadata,
        files: List<CandidateFile>,
        options: IdentifyBatchOptions = IdentifyBatchOptions()
    ): Result<Identification> = try {
        Result.success(Batch(show, options).identify(files))
    } catch (e: RequestFailed) {
        Result.failure(e.cause!!)
    }

    private inner class Batch(private val show: TmdbMetadata, private val options: IdentifyBatchOptions) {
        private val tvId = show.tmdbId
        private val folderTitle = options.folderTitle ?: show.title
        private val showTitles = (listOf(show.title, folderTitle) + options.otherTitles).distinct()
        private val titles = EpisodeTitleMatcher(showTitles)
        private val showNames = showTitles.map { EpisodeTitleMatcher.normalize(it) }
        private val originalLanguage = show.originalLanguage?.takeIf { it !in TITLES_NOT_ASKED_IN }
        private val hungarian = mutableMapOf<Pair<Int, Int>, String>()
        private val namedSeasons = mutableMapOf<Int, List<EpisodeTitleMatcher.Named>>()
        private lateinit var seasons: List<TmdbSeason>

        private fun <T> Result<T>.orFail(): T = getOrElse { throw RequestFailed(it) }

        private suspend fun episodesOf(season: Int): List<TmdbEpisode> =
            if (seasons.any { it.seasonNumber == season }) source.episodes(tvId, season).orFail() else emptyList()

        suspend fun identify(files: List<CandidateFile>): Identification {
            seasons = source.seasons(tvId).orFail()
            val readings = files.groupBy { it.folder to it.seasonFolderName }.flatMap { (folder, inFolder) ->
                val keys = SeriesLayout.episodeKeys(folder.second, inFolder.map { it.name }, folderTitle)
                inFolder.map { file -> Reading(file).also { if (file.id !in options.picks) read(it, keys.getValue(file.name)) } }
            }

            val matcher = SeriesEpisodeMatcher(source)
            val pairs = readings.flatMap { it.pairs }.distinct()
            val match = matcher.match(tvId, show.title, folderTitle, pairs)
            // The matcher takes a failed request for a season without episodes.
            if (match.arc != null) episodesOf(match.arc.seasonNumber) else pairs.map { it.first }.distinct().forEach { episodesOf(it) }

            for (reading in readings) {
                val picked = options.picks[reading.file.id]
                if (picked != null) {
                    reading.episodes = picked
                    reading.evidence += MatchEvidence.USER_PICKED
                    continue
                }
                reading.episodes = reading.pairs.mapNotNull { match.episodes[it] }.ifEmpty { listOfNotNull(airedOn(reading)) }
            }
            for (reading in readings.filter { it.file.id !in options.picks }) {
                byTitle(reading, match)
                byClues(reading, match)
                consensus(reading, readings)
                runtime(reading)
            }

            val namer = EpisodeNamer(show, match.arc, match.order, seasons, source)
            val taken = readings.flatMap { it.episodes }.groupingBy { it.key }.eachCount()
            for (reading in readings) {
                if (reading.episodes.any { taken.getValue(it.key) > 1 }) reading.evidence += MatchEvidence.DUPLICATE_TARGET
            }
            val targets = readings.filter { it.episodes.isNotEmpty() }.associateWith { reading ->
                namer.suggest(
                    reading.episodes.first(), LibraryNames.extensionOf(reading.file.name)?.lowercase() ?: "mkv",
                    last = reading.episodes.last().takeIf { reading.episodes.size > 1 }
                )
            }
            readBack(targets, matcher)

            val have = readings.flatMap { it.episodes }.distinctBy { it.key }
            val haveKeys = have.map { it.key }.toSet()
            have.map { it.seasonNumber }.distinct().forEach { named(it) } // the Hungarian titles for the preview
            return Identification(
                decisions = readings.map { reading ->
                    val target = targets[reading]
                    IdentificationDecision(
                        reading.file, reading.episodes, reading.evidence, target,
                        autoChecked = target != null && reading.evidence.none { it.blocks } && isFirm(reading),
                        alternatives = (reading.alternatives - reading.episodes.toSet()).distinctBy { it.key }.take(MAX_ALTERNATIVES)
                    )
                }.let { decisions ->
                    val byFile = decisions.associateBy { it.file }
                    files.map { byFile.getValue(it) }
                },
                missing = namer.seasonsWith(have).filter { it.key !in haveKeys && FolderCheck.aired(it, options.today) },
                hungarianTitles = hungarian
            )
        }

        /** The season and the number in the name, and what they are worth. */
        private suspend fun read(reading: Reading, key: EpisodeKey) {
            val file = reading.file
            val evidence = reading.evidence
            val name = titles.withoutShow(file.name.substringBeforeLast('.'))
            val specialsFolder = file.seasonFolderName?.let { MediaFilenameParser.isSpecialsFolder(it) } == true
            val folderSeason = key.season.takeIf { file.seasonFolderName != null && !key.seasonFolderWithoutNumber }
            val ownSeason = key.fileSeason ?: seasonBeforeNumber(file.name, key)
            val special = if (ownSeason == null) SPECIAL.find(name)?.groupValues?.get(1)?.toInt() else null

            reading.title = titles.titleIn(file.name, key)?.takeIf { !SPELLED.matches(it) || it.startsWith("part") }
            reading.beforeNumber = titles.beforeNumber(file.name, key)
            if (file.seasonFolderName?.let { EXTRAS.containsMatchIn(it) } == true || SAMPLE.containsMatchIn(name)) {
                evidence += MatchEvidence.EXTRA_VIDEO
            }
            if (key.pattern != EpisodeNamePattern.SEASON_EPISODE) reading.date = dateIn(name)
            reading.episode = when {
                reading.date != null -> null
                special != null -> special
                key.pattern != EpisodeNamePattern.NONE -> key.episode
                else -> spelledNumber(name)
            }
            val number = reading.episode
            if (number != null && special == null && key.lastEpisode != null) {
                reading.lastEpisode = key.lastEpisode
                evidence += MatchEvidence.MULTI_EPISODE
            }

            if (ownSeason != null && number != null) evidence += MatchEvidence.PARSED_SEASON_EPISODE
            if (folderSeason != null && special == null) evidence += MatchEvidence.FOLDER_SEASON
            when {
                special != null || specialsFolder && ownSeason == null -> {
                    reading.season = 0
                    evidence += MatchEvidence.SPECIALS_INFERRED
                }
                ownSeason != null -> {
                    reading.season = ownSeason
                    if (folderSeason != null && folderSeason != ownSeason || specialsFolder && ownSeason != 0) {
                        evidence += MatchEvidence.SEASON_CONFLICT
                        if (folderSeason != null) reading.alternatives += episodesOf(folderSeason).filter { it.episodeNumber == number }
                    }
                }
                folderSeason != null -> reading.season = folderSeason
                options.season != null -> {
                    reading.season = options.season
                    evidence += MatchEvidence.FOLDER_SEASON
                }
                number != null -> withoutSeason(reading, key, number)
            }
        }

        /** A number alone: the show's only season, or counted through all of them; else only the user can tell. */
        private suspend fun withoutSeason(reading: Reading, key: EpisodeKey, number: Int) {
            val real = seasons.filter { it.seasonNumber >= 1 && it.episodeCount > 0 }.sortedBy { it.seasonNumber }
            val only = real.singleOrNull()
            // TMDB may keep several real seasons in one ("Jujutsu Kaisen"): "07.mkv" may be any season's.
            if (only != null && TmdbEpisodeMapping.broadcastParts(episodesOf(only.seasonNumber)).size == 1) {
                reading.season = only.seasonNumber
                reading.evidence += MatchEvidence.FOLDER_SEASON
                return
            }
            if (key.pattern == EpisodeNamePattern.RUNNING_NUMBER) {
                // "Friends - 101" is more likely season 1, episode 1 than the 101st.
                val inHundreds = real.any { it.seasonNumber == number / 100 && number % 100 in 1..it.episodeCount }
                // Longer than any season, or TMDB itself numbers the episodes through (One Piece), or there is one season.
                val counted = only != null && showBeforeNumber(reading.file.name) in showNames ||
                    number > (real.maxOfOrNull { it.episodeCount } ?: 0) && !inHundreds ||
                    real.size > 1 && (episodesOf(real[1].seasonNumber).minOfOrNull { it.episodeNumber } ?: 1) > 1
                val place = if (counted) TmdbEpisodeMapping.absoluteEpisode(real, number) else null
                val episode = place?.let { (season, index) -> episodesOf(season).sortedBy { it.episodeNumber }.getOrNull(index) }
                if (episode != null) {
                    reading.season = episode.seasonNumber
                    reading.episode = episode.episodeNumber
                    reading.evidence += MatchEvidence.RUNNING_NUMBER_MAPPED
                    return
                }
            }
            reading.evidence += MatchEvidence.AMBIGUOUS_SEASON
            // A long show isn't read whole for this: nobody chooses from twenty seasons' "04".
            if (real.size <= MAX_ALTERNATIVES) reading.alternatives +=
                if (only != null) TmdbEpisodeMapping.broadcastParts(episodesOf(only.seasonNumber)).mapNotNull { it.getOrNull(number - 1) }
                else real.flatMap { season -> episodesOf(season.seasonNumber).filter { it.episodeNumber == number } }
        }

        private fun showBeforeNumber(fileName: String) =
            EpisodeTitleMatcher.normalize(MediaFilenameParser.parseEpisode(fileName).cleanShowName)

        /** The 2 of "Jujutsu Kaisen 2 - 07", "Show S2 - 07" and "Show 2nd Season - 07"; not a number of the show's name. */
        private fun seasonBeforeNumber(fileName: String, key: EpisodeKey): Int? {
            if (key.pattern != EpisodeNamePattern.RUNNING_NUMBER) return null
            val before = showBeforeNumber(fileName)
            if (before in showNames) return null
            return SEASON_AT_END.find(before)?.groupValues?.drop(1)?.firstNotNullOfOrNull { it.toIntOrNull() }?.takeIf { it in 1..30 }
        }

        private suspend fun airedOn(reading: Reading): TmdbEpisode? {
            val date = reading.date ?: return null
            val started = seasons.filter { it.seasonNumber >= 1 }
                .filter { season -> season.airDate?.let { it <= date.toString() } != false }
                .sortedByDescending { it.airDate ?: "" }
            for (season in started) {
                val aired = episodesOf(season.seasonNumber).filter { it.airDate == date.toString() }
                if (aired.size > 1) return null
                aired.firstOrNull()?.let { episode ->
                    reading.evidence += MatchEvidence.AIR_DATE_MATCH
                    return episode
                }
            }
            return null
        }

        /** [season]'s episodes with every title they may be named by. */
        private suspend fun named(season: Int): List<EpisodeTitleMatcher.Named> = namedSeasons.getOrPut(season) {
            // Only a help: without a translation the English titles still count.
            suspend fun translated(language: String) = if (seasons.none { it.seasonNumber == season }) emptyMap()
            else source.episodes(tvId, season, language).getOrElse { emptyList() }.associate { it.key to it.name }

            val inHungarian = translated(EpisodeTitleMatcher.HUNGARIAN_CODE).also { hungarian += it }
            val original = originalLanguage?.let { translated(it) }.orEmpty()
            episodesOf(season).map { episode ->
                EpisodeTitleMatcher.Named(episode, buildMap {
                    put(EpisodeTitleMatcher.ENGLISH, episode.name)
                    inHungarian[episode.key]?.let { put(EpisodeTitleMatcher.HUNGARIAN, it) }
                    original[episode.key]?.let { put(ORIGINAL, it) }
                })
            }
        }

        /** Checks the episode against the title in the name, or finds it by the title. */
        private suspend fun byTitle(reading: Reading, match: SeriesEpisodeMatcher.Match) {
            val title = reading.title ?: return
            val evidence = reading.evidence
            if (reading.episodes.isNotEmpty()) {
                val own = reading.episodes.map { it.key }
                fun isOwn(found: EpisodeTitleMatcher.Found?) = found != null && found.episodes.any { it.key in own }
                val near = titles.match(title, reading.episodes.map { it.seasonNumber }.distinct().flatMap { named(it) })
                // The other seasons are asked only for a title that its own one doesn't have, and not for the show's
                // unknown name in front of the number ("BrBa S02E04").
                val found = near?.takeIf { it.exact || isOwn(it) }
                    ?: if (EpisodeTitleMatcher.normalize(title) in reading.beforeNumber) return
                    else titles.match(title, seasons.flatMap { named(it.seasonNumber) }) ?: return
                if (isOwn(found)) titleEvidence(reading, found)
                else if (found.exact && !found.ambiguous && found.length >= FIRM_TITLE) {
                    evidence += MatchEvidence.TITLE_CONFLICT
                    reading.alternatives += found.episode
                }
                return
            }
            // The file's own season first; every season only for a title that isn't there.
            val season = reading.season
            val inSeason = when {
                season == null || match.arc != null -> emptyList()
                season in match.order -> match.order.getValue(season).let { own ->
                    val keys = own.map { it.key }.toSet()
                    own.map { it.seasonNumber }.distinct().flatMap { named(it) }.filter { it.episode.key in keys }
                }
                else -> named(season)
            }
            val here = titles.match(title, inSeason)?.takeIf { it.exact }
            val found = here ?: titles.match(title, seasons.flatMap { named(it.seasonNumber) }) ?: return
            titleEvidence(reading, found)
            reading.episodes = listOf(found.episode)
            reading.alternatives += found.episodes
            if (found.ambiguous) evidence += MatchEvidence.AMBIGUOUS_TITLE_MARGIN
            if (here == null && inSeason.isNotEmpty() && inSeason.none { it.episode.key == found.episode.key }) {
                evidence += MatchEvidence.SEASON_CONFLICT
            }
            // A number that says something else: a season TMDB doesn't have, or another episode.
            if (reading.episode != null) {
                if (season == null && reading.episode == found.episode.episodeNumber) evidence -= MatchEvidence.AMBIGUOUS_SEASON
                else evidence += MatchEvidence.TITLE_CONFLICT
            }
        }

        /** What the file itself says, for a name that says nothing ("VID_0001") or as a check of one that does (FEAT-026). */
        private suspend fun byClues(reading: Reading, match: SeriesEpisodeMatcher.Match) {
            reading.file.container?.let { byContainer(it) }?.let { (episodes, title) ->
                use(reading, episodes, MatchEvidence.CONTAINER_TAG, title, match)
            }
            byHash(reading.file)?.let { use(reading, listOf(it), MatchEvidence.OPENSUBTITLES_HASH, null, match) }
            // Someone may only say a title: no reason to doubt what is known already.
            bySubtitles(reading.file)?.takeIf { reading.episodes.isEmpty() || isCounter(reading) || reading.episodes.any { own -> own.key == it.key } }
                ?.let { use(reading, listOf(it), MatchEvidence.SUBTITLE_TEXT_CUE, null, match) }
        }

        /** The number in the name is a camera's, a disc's or a part of random characters: not the episode's. */
        private fun isNumberless(reading: Reading) =
            CAMERA_OR_DISC.matches(reading.beforeNumber) || RANDOM.matches(reading.file.name.substringBeforeLast('.').lowercase())

        /** The name has only such a number, and no title. */
        private fun isCounter(reading: Reading) = reading.episode != null && isNumberless(reading) &&
            MatchEvidence.PARSED_SEASON_EPISODE !in reading.evidence && reading.evidence.none { it in EXACT_TITLES }

        private fun use(
            reading: Reading, episodes: List<TmdbEpisode>, clue: MatchEvidence, title: EpisodeTitleMatcher.Found?, match: SeriesEpisodeMatcher.Match
        ) {
            val evidence = reading.evidence
            val own = reading.episodes.map { it.key }
            val isCounter = isCounter(reading)
            if (episodes.none { it.key in own }) {
                if (own.isNotEmpty() && !isCounter) {
                    // A short title, or one of several episodes, proves nothing against the name.
                    if (title == null || !title.ambiguous && title.length >= FIRM_TITLE) {
                        evidence += MatchEvidence.CLUE_CONFLICT
                        reading.alternatives += episodes
                    }
                    return
                }
                val episode = episodes.first()
                val number = reading.episode
                when {
                    number == null -> Unit
                    isCounter || reading.season == null && number == episode.episodeNumber -> evidence -= MatchEvidence.AMBIGUOUS_SEASON
                    else -> evidence += MatchEvidence.CLUE_CONFLICT
                }
                if (isCounter) reading.episode = null
                val season = reading.season
                val isInSeason = season == null || match.arc != null ||
                    match.order[season]?.any { it.key == episode.key } ?: (season == episode.seasonNumber)
                if (!isInSeason) evidence += MatchEvidence.SEASON_CONFLICT
                if (episodes.size > 1) evidence += MatchEvidence.AMBIGUOUS_TITLE_MARGIN
                reading.episodes = listOf(episode)
                reading.alternatives += episodes
            }
            evidence += clue
            title?.let { titleEvidence(reading, it) }
        }

        private fun isThisShow(title: String) = EpisodeTitleMatcher.normalize(title).let { it in showNames || YEAR_AT_END.replace(it, "") in showNames }

        /** The episodes the header names, by their title or their numbers; the title may also be a whole release name. */
        private suspend fun byContainer(info: ContainerInfo): Pair<List<TmdbEpisode>, EpisodeTitleMatcher.Found?>? {
            if (info.show != null && !isThisShow(info.show)) return null
            val name = info.title?.let { "$it.mkv" }
            val key = name?.let { SeriesLayout.episodeKeys(null, listOf(it), folderTitle).getValue(it) }
                ?.takeIf { it.pattern == EpisodeNamePattern.SEASON_EPISODE }
            if (key != null) {
                val show = MediaFilenameParser.parseEpisode(name).cleanShowName
                if (show.isNotBlank() && !isThisShow(show)) return null
            }
            val season = info.season ?: key?.fileSeason
            val number = info.episode ?: key?.episode
            val found = name?.let {
                titles.exactly(titles.withoutShow(info.title), allNamed())
                    ?: titles.titleIn(it, key ?: SeriesLayout.episodeKey(null, it))?.let { title -> titles.exactly(title, allNamed()) }
            }
            if (found != null) return (found.episodes.filter { it.key == season to number }.ifEmpty { found.episodes }) to found
            if (season == null || number == null) return null
            return episodesOf(season).firstOrNull { it.episodeNumber == number }?.let { listOf(it) to null }
        }

        /** Only of this show, by its ID; by its name only when the length fits too. */
        private suspend fun byHash(file: CandidateFile): TmdbEpisode? {
            val here = file.hashMatches.filter { match -> match.showTmdbId?.let { it == tvId } ?: (match.showTitle?.let(::isThisShow) == true) }
            val (season, number) = here.map { it.season to it.episode }.distinct().singleOrNull() ?: return null
            val episode = episodesOf(season).firstOrNull { it.episodeNumber == number } ?: return null
            if (here.any { it.showTmdbId != null }) return episode
            return episode.takeIf { (lengthDifference(file, listOf(episode)) ?: return null) <= RUNTIME_FITS }
        }

        private suspend fun bySubtitles(file: CandidateFile): TmdbEpisode? {
            if (file.subtitleTexts.isEmpty()) return null
            val all = allNamed()
            return file.subtitleTexts.mapNotNull { titles.exactly(titles.withoutShow(it), all) }
                .filter { !it.ambiguous && it.length >= FIRM_TITLE }.map { it.episode }.distinctBy { it.key }.singleOrNull()
        }

        private suspend fun allNamed() = seasons.flatMap { named(it.seasonNumber) }

        private fun titleEvidence(reading: Reading, found: EpisodeTitleMatcher.Found) {
            reading.titleLength = found.length
            if (!found.exact) reading.evidence += MatchEvidence.FUZZY_TITLE
            else for (language in found.languages) reading.evidence += when (language) {
                EpisodeTitleMatcher.ENGLISH -> MatchEvidence.EXACT_TITLE_EN
                EpisodeTitleMatcher.HUNGARIAN -> MatchEvidence.EXACT_TITLE_HU
                else -> MatchEvidence.EXACT_TITLE_ORIG
            }
        }

        private fun consensus(reading: Reading, all: List<Reading>) {
            if (reading.episode == null || isNumberless(reading)) return
            val alike = all.count {
                it.file.folder == reading.file.folder && it.episode != null && it.beforeNumber == reading.beforeNumber
            }
            if (alike > 1 || reading.title == null || reading.evidence.any { it in EXACT_TITLES }) {
                reading.evidence += MatchEvidence.FOLDER_CONSENSUS
            }
        }

        /** How far the file's length is from the episodes', as a part of theirs; null when either is unknown. */
        private suspend fun lengthDifference(file: CandidateFile, episodes: List<TmdbEpisode>): Double? {
            val length = file.durationSeconds ?: return null
            // An episode group's episodes may come without their length.
            val expected = episodes.map { episode ->
                episode.runtimeSeconds ?: episodesOf(episode.seasonNumber).firstOrNull { it.key == episode.key }?.runtimeSeconds ?: return null
            }.sum()
            return if (expected <= 0) null else Math.abs(length - expected).toDouble() / expected
        }

        private suspend fun runtime(reading: Reading) {
            val difference = lengthDifference(reading.file, reading.episodes) ?: return
            if (difference <= RUNTIME_FITS) reading.evidence += MatchEvidence.RUNTIME_CORROBORATED
            if (difference > RUNTIME_CONFLICTS) reading.evidence += MatchEvidence.RUNTIME_CONFLICT
        }

        private fun isFirm(reading: Reading): Boolean {
            val evidence = reading.evidence
            val seasonAndNumber = MatchEvidence.FOLDER_SEASON in evidence && MatchEvidence.FOLDER_CONSENSUS in evidence
            val title = evidence.any { it in EXACT_TITLES } && reading.titleLength >= FIRM_TITLE &&
                (MatchEvidence.RUNTIME_CORROBORATED in evidence || MatchEvidence.FOLDER_SEASON in evidence)
            return seasonAndNumber || title || evidence.any { it in FIRM }
        }

        /** Reads all the new names together, as the sync will. */
        private suspend fun readBack(targets: Map<Reading, FolderCheck.Suggestion>, matcher: SeriesEpisodeMatcher) {
            val keys = targets.values.groupBy { it.seasonFolder }.flatMap { (folder, inFolder) ->
                SeriesLayout.episodeKeys(folder, inFolder.map { it.fileName }, folderTitle).map { (name, key) -> (folder to name) to key }
            }.toMap()
            val match = matcher.match(tvId, show.title, folderTitle, keys.values.flatMap { it.pairs }.distinct())
            for ((reading, target) in targets) {
                val read = keys.getValue(target.seasonFolder to target.fileName).pairs.map { match.episodes[it]?.key }
                if (read != reading.episodes.map { it.key }) reading.evidence += MatchEvidence.READBACK_FAILED
            }
        }
    }

    private companion object {
        const val ORIGINAL = "original"
        const val MAX_ALTERNATIVES = 4
        const val RUNTIME_FITS = 0.20
        const val RUNTIME_CONFLICTS = 0.35
        /** A shorter title ("Fly") may be anything. */
        const val FIRM_TITLE = 5

        val EXACT_TITLES = setOf(MatchEvidence.EXACT_TITLE_EN, MatchEvidence.EXACT_TITLE_HU, MatchEvidence.EXACT_TITLE_ORIG)
        val FIRM = setOf(
            MatchEvidence.PARSED_SEASON_EPISODE, MatchEvidence.RUNNING_NUMBER_MAPPED,
            MatchEvidence.AIR_DATE_MATCH, MatchEvidence.USER_PICKED
        )

        /** English and Hungarian are always asked; titles in other scripts are hardly ever in a file's name. */
        val TITLES_NOT_ASKED_IN = setOf(
            "en", "hu", "ja", "zh", "cn", "ko", "ru", "uk", "bg", "sr", "mk", "be", "el", "he", "ar", "fa", "ur", "hi", "ta", "te", "th", "ka"
        )

        // These read names without accents and capitals (EpisodeTitleMatcher.fold).
        val SPECIAL = Regex("""(?<![a-z\d])(?:sp|ova|oad|specials?|kulonkiadas)[ ._\-]*(\d{1,3})(?![\dpi])""")
        val EXTRAS = Regex("""(?<!\p{L})(?:extras?|bonus|samples?|trailers?|featurettes?|deleted scenes|extrák)(?!\p{L})""", RegexOption.IGNORE_CASE)
        val SAMPLE = Regex("""(?<![a-z\d])sample(?![a-z\d])""")
        /** "VID_0001", "Disc1_t03": the order of recording or of a disc, not an episode. */
        val CAMERA_OR_DISC = Regex("""(?:vid|video|img|mov|mvi|dsc|clip|track|title|(?:(?:disc|disk|dvd|bd) ?\d* ?)?t)""")
        /** "a7f9c2d1", "550e8400-e29b-41d4-a716-446655440000". */
        val RANDOM = Regex("""(?=.*\d[a-f])[\da-f]{6,}(?:-[\da-f]{4,})*""")
        val DATE = Regex("""(?<!\d)((?:19|20)\d{2})[._\- ](\d{2})[._\- ](\d{2})(?!\d)""")
        val SEASON_AT_END = Regex("""(?:^| )(?:s|season |evad )?0?(\d{1,2})$|(?:^| )(\d{1,2})(?:st|nd|rd|th)? (?:season|evad)$""")

        val YEAR_AT_END = Regex(""" (?:19|20)\d{2}$""")

        val NUMBER_WORDS = listOf(
            "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen",
            "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty"
        )
        val ROMAN_NUMBERS = listOf(
            "i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x",
            "xi", "xii", "xiii", "xiv", "xv", "xvi", "xvii", "xviii", "xix", "xx"
        )
        val SPELLED = Regex("""(?<![a-z\d])(?:episode|ep|part|chapter)[ ._\-]+([a-z]+)(?![a-z\d])""")

        /** "Episode Five", "Part II". */
        fun spelledNumber(name: String): Int? = SPELLED.findAll(name).firstNotNullOfOrNull { match ->
            val word = match.groupValues[1]
            maxOf(NUMBER_WORDS.indexOf(word), ROMAN_NUMBERS.indexOf(word)).takeIf { it >= 0 }?.plus(1)
        }

        fun dateIn(name: String): LocalDate? = DATE.find(name)?.groupValues?.drop(1)?.map { it.toInt() }
            ?.let { (year, month, day) -> runCatching { LocalDate.of(year, month, day) }.getOrNull() }
    }
}

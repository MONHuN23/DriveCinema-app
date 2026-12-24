package com.drivecinema.app.core.metadata

import java.text.Normalizer

/**
 * Finds the episode whose title is in a file's name (FEAT-024): "A kék ég.mkv", "Ozymandias (HUNSUB 720p).mp4",
 * "Show 2. évad 5. rész - Törés.mkv". Accents, articles, case and punctuation don't matter; the names of the show
 * ([showTitles], in every language known) and release tags are left out. An exact title may be trusted, a similar one
 * is only a suggestion.
 */
class EpisodeTitleMatcher(showTitles: Collection<String>) {

    /** An episode and its titles by language ("en" to "Breakage", "hu" to "Törés"). */
    data class Named(val episode: TmdbEpisode, val titles: Map<String, String>)

    data class Found(
        /** The episodes with this title, the best one for a similar title. */
        val episodes: List<TmdbEpisode>,
        /** False: the title is only similar, or had something else after it ("felina_v2_final"). */
        val exact: Boolean,
        /** Another episode fits (nearly) as well. */
        val ambiguous: Boolean,
        /** The languages the title is exact in. */
        val languages: Set<String>,
        /** Letters and digits compared: a short title ("Fly") proves little. */
        val length: Int
    ) {
        val episode: TmdbEpisode get() = episodes.first()
    }

    private val showNames = showTitles.map { title -> fold(title).split(NOT_WORD).filter { it.isNotEmpty() } }
        .filter { it.isNotEmpty() }.distinct().sortedByDescending { it.size }
        .map { words -> Regex("""^[^a-z\d]*${words.joinToString("[^a-z\\d]*") { Regex.escape(it) }}(?![a-z\d])""") }

    // The same few hundred titles are compared with every file.
    private val normalized = HashMap<String, String>()
    private fun norm(title: String) = normalized.getOrPut(title) { normalize(title) }

    /** Lower case, without accents, and without the show's name in front. */
    fun withoutShow(name: String): String {
        val folded = fold(name)
        return showNames.firstNotNullOfOrNull { it.find(folded) }?.let { folded.substring(it.range.last + 1) } ?: folded
    }

    /** What [fileName] says besides the show, the episode's number ([key]) and release tags; null when nothing. */
    fun titleIn(fileName: String, key: EpisodeKey): String? {
        val plain = PARENTHESES.replace(BRACKETS.replace(fold(fileName.substringBeforeLast('.')), " ")) { match ->
            val words = match.groupValues[1].split(NOT_WORD).filter { it.isNotEmpty() }
            if (words.any { isTag(it) } || words.all { it.all(Char::isDigit) }) " " else " ${match.groupValues[1]} "
        }
        val name = withoutShow(plain)
        val marker = MARKER.find(name) ?: if (key.pattern == EpisodeNamePattern.NONE) null else numberOf(key).find(name)
        val parts = if (marker == null) listOf(name) else listOf(name.substring(marker.range.last + 1), name.substring(0, marker.range.first))
        return parts.firstNotNullOfOrNull { withoutTags(SEASON.replace(it, " ")) }
    }

    /** What is before the episode's number in [fileName]: the same in files that are numbered in the same way. */
    fun beforeNumber(fileName: String, key: EpisodeKey): String {
        val name = withoutShow(fileName.substringBeforeLast('.'))
        val number = MARKER.find(name) ?: numberOf(key).find(name) ?: return normalize(name)
        return normalize(BRACKETS.replace(name.substring(0, number.range.first), " "))
    }

    private fun numberOf(key: EpisodeKey) = Regex("""(?<!\d)0*(?:${key.season * 100 + key.episode}|${key.episode})(?:v\d)?(?!\d)""")

    private fun withoutTags(text: String): String? {
        val cut = MediaFilenameParser.stripReleaseTags(text) ?: return null
        val hadTags = cut != text.trim()
        val words = cut.split(NOT_TITLE).filter { word -> word.any { it.isLetterOrDigit() } }.toMutableList()
        while (words.isNotEmpty()) {
            val last = words.last()
            if (LANGUAGE_TAG.matches(last)) {
                words.removeLast()
                if (words.lastOrNull() == "magyar") words.removeLast()
            } else if (hadTags && MediaFilenameParser.WEAK_RELEASE_TAG.matches(last)) words.removeLast()
            else break
        }
        return words.joinToString(" ").ifEmpty { null }
    }

    private fun isTag(word: String) = MediaFilenameParser.STRONG_RELEASE_TAG.matches(word) ||
        MediaFilenameParser.WEAK_RELEASE_TAG.matches(word) || LANGUAGE_TAG.matches(word)

    /** The episode of [episodes] that [title] (from [titleIn]) names; null when none is close. */
    fun match(title: String, episodes: List<Named>): Found? {
        val wanted = normalize(title)
        if (wanted.isEmpty()) return null
        withTitle(wanted, episodes, exact = true)?.let { return it }
        val words = wanted.split(' ')
        val kept = words.dropLastWhile { NOISE.matches(it) }
        if (kept.isNotEmpty() && kept.size < words.size) {
            withTitle(kept.joinToString(" "), episodes, exact = false)?.let { return it }
        }
        val ranked = episodes.map { named -> named to (named.titles.values.maxOfOrNull { similarity(wanted, norm(it)) } ?: 0.0) }
            .sortedByDescending { it.second }
        val (best, score) = ranked.firstOrNull() ?: return null
        if (score < SIMILAR) return null
        val second = ranked.firstOrNull { it.first.episode.key != best.episode.key }?.second ?: 0.0
        return Found(listOf(best.episode), exact = false, ambiguous = score - second < MARGIN, emptySet(), wanted.length)
    }

    /** The episodes of [episodes] with exactly this title. */
    fun exactly(title: String, episodes: List<Named>): Found? =
        normalize(title).takeIf { it.isNotEmpty() }?.let { withTitle(it, episodes, exact = true) }

    private fun withTitle(wanted: String, episodes: List<Named>, exact: Boolean): Found? {
        val hits = episodes.filter { named -> named.titles.values.any { norm(it) == wanted } }
        if (hits.isEmpty() || GENERIC.matches(wanted)) return null
        val found = hits.map { it.episode }.distinctBy { it.key }
        val languages = hits.flatMap { hit -> hit.titles.filterValues { norm(it) == wanted }.keys }.toSet()
        return Found(found, exact, ambiguous = found.size > 1, languages, wanted.length)
    }

    companion object {
        const val ENGLISH = "en"
        const val HUNGARIAN = "hu"
        /** TMDB's language code for the Hungarian titles. */
        const val HUNGARIAN_CODE = "hu-HU"

        /** The least similarity of a suggested title, and how far the next one must be. To be tuned on real files. */
        private const val SIMILAR = 0.75
        private const val MARGIN = 0.15

        private val ACCENTS = Regex("""\p{M}+""")
        private val NOT_WORD = Regex("""[^\p{L}\d]+""")
        private val NOT_TITLE = Regex("""[\s._\-–]+""")
        private val BRACKETS = Regex("""\[[^\]]*]""")
        private val PARENTHESES = Regex("""\(([^)]*)\)""")
        private val APOSTROPHES = Regex("""['’`]""")
        private val ARTICLES = setOf("the", "a", "an", "az")
        private val LANGUAGE_TAG = Regex("hun|hu|hun-?sub|hun-?dub|eng|eng-?sub|subs?|dual|szinkron(?:os|izalt)?|felirat(?:os|ozott)?")
        private val NOISE = Regex("""v\d|final|vegleges|uj|new|copy|masolat|javitott|fixed|full|teljes""")

        /** What TMDB gives an episode without a title: "Episode 5", "5. epizód". */
        private val GENERIC = Regex("""(?:episode|epizod|resz|folge) \d+|\d+ (?:episode|epizod|resz)|tba|tbd|\d+""")

        private val SEASON = Regex("""(?<![a-z\d])(?:(?:season|evad)[ ._\-]*\d{1,2}|\d{1,2}[ ._\-]*evad|s\d{1,2})(?![a-z\d])""")

        /** An episode's number as its name writes it, several episodes too; or its air date. In [fold]ed text. */
        private val MARKER = Regex(
            """(?<![a-z\d])(?:""" +
                """(?:19|20)\d{2}[._\- ]\d{2}[._\- ]\d{2}|""" +
                """\d{1,2} ?x ?\d{1,4}(?:(?:-\d{1,2})?x\d{2}|-\d{2}(?![a-z\d]))*|""" +
                """\d{1,4}[ ._]*(?:resz|epizod)|""" +
                """(?:s\d{1,2}[ ._\-]*)?(?:episode|epizod|ep|e)[ ._\-]*\d{1,4}(?:[ ._]*[-–&+]?[ ._]*(?:s\d{1,2}[ ._]*)?ep?\d{1,4}|-\d{2}(?![a-z\d]))*""" +
                """)(?:v\d)?(?![a-z\d])"""
        )

        /** Lower case without accents: "Törés" -> "tores". */
        fun fold(text: String): String = ACCENTS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase()

        /** A title as it is compared: [fold]ed words without articles and punctuation. */
        fun normalize(title: String): String {
            val words = fold(title).replace(APOSTROPHES, "").replace("&", " and ").split(NOT_WORD).filter { it.isNotEmpty() }
            return words.filter { it !in ARTICLES }.ifEmpty { words }.joinToString(" ")
        }

        /** 0..1: spelling or shared words, whichever fits better; all of a longer title's words in the name is near 1. */
        private fun similarity(wanted: String, title: String): Double {
            if (title.isEmpty() || GENERIC.matches(title)) return 0.0
            val a = wanted.split(' ').toSet()
            val b = title.split(' ').toSet()
            val common = a.count { it in b }
            val words = if (b.size >= 2 && title.length >= 8 && common == b.size) 0.9 else common.toDouble() / (a.size + b.size - common)
            val longer = maxOf(wanted.length, title.length)
            // Too different in length to be spelled alike.
            if (longer - minOf(wanted.length, title.length) > longer * (1 - SIMILAR)) return words
            return maxOf(words, 1 - distance(wanted, title).toDouble() / longer)
        }

        /** Levenshtein distance. */
        private fun distance(a: String, b: String): Int {
            var row = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val next = IntArray(b.length + 1)
                next[0] = i
                for (j in 1..b.length) {
                    next[j] = minOf(next[j - 1] + 1, row[j] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                }
                row = next
            }
            return row[b.length]
        }
    }
}

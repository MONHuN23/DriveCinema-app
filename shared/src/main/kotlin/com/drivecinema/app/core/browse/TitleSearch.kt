package com.drivecinema.app.core.browse

import java.text.Normalizer

/** What a search found: [hits] best match first, then titles [similar] to the best one. */
data class TitleSearchResult(val hits: List<TitleCard> = emptyList(), val similar: List<TitleCard> = emptyList())

/** One tile of "Browse by genre", with a picture from one of its titles. */
data class GenreTile(val genre: String, val count: Int, val backdropPath: String?)

enum class SearchKind(val label: String) { ALL("All"), FILMS("Films"), SERIES("Series") }

/** What a search screen shows: titles with [text] in them, or those of a [genre] picked from the tiles. */
data class TitleQuery(val text: String = "", val genre: String? = null, val kind: SearchKind = SearchKind.ALL) {
    val isBlank: Boolean get() = genre == null && text.isBlank()
    /** What stands in the search field. */
    val words: String get() = genre ?: text
}

/** Search in the titles already in memory: accents, case and punctuation don't matter ("pokemon", "spider man"). */
object TitleSearch {

    /** What [query]'s words or genre find; its [TitleQuery.kind] narrows the screen, not the search (see [ofKind]). */
    fun find(query: TitleQuery, library: List<TitleCard>): TitleSearchResult =
        if (query.genre != null) byGenre(query.genre, library) else byText(query.text, library)

    fun ofKind(cards: List<TitleCard>, kind: SearchKind): List<TitleCard> =
        if (kind == SearchKind.ALL) cards else cards.filter { it.isSeries == (kind == SearchKind.SERIES) }

    fun byText(query: String, library: List<TitleCard>): TitleSearchResult {
        val wanted = fold(query).trim()
        if (wanted.isEmpty()) return TitleSearchResult()
        val hits = library.mapNotNull { card -> rank(fold(card.title), wanted)?.let { card to it } }
            .sortedWith(compareBy<Pair<TitleCard, Int>> { it.second }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.title })
            .map { it.first }
        val found = hits.mapTo(mutableSetOf()) { it.key }
        return TitleSearchResult(hits, hits.firstOrNull()?.let { best -> relatedTitles(best, library.filter { it.key !in found }) }.orEmpty())
    }

    /** Every title of [genre], best rated first. */
    fun byGenre(genre: String, library: List<TitleCard>): TitleSearchResult =
        TitleSearchResult(library.filter { genre in it.genres }.sortedByDescending { it.voteAverage ?: 0.0 })

    /** Where [query] is in [title], to mark it. */
    fun matchIn(title: String, query: String): IntRange? {
        val wanted = fold(query).trim()
        val folded = fold(title)
        if (wanted.isEmpty() || folded.length != title.length) return null
        val word = " $folded".indexOf(" $wanted")
        val start = if (word >= 0) word else folded.indexOf(wanted)
        return if (start < 0) null else start until start + wanted.length
    }

    /** The most frequent genres; each picture is used once. */
    fun genreTiles(library: List<TitleCard>, limit: Int = 8): List<GenreTile> {
        val used = mutableSetOf<String>()
        return library.flatMap { card -> card.genres.distinct().map { it to card } }
            .groupBy({ it.first }, { it.second })
            .entries.sortedWith(compareByDescending<Map.Entry<String, List<TitleCard>>> { it.value.size }.thenBy { it.key })
            .take(limit)
            .map { (genre, cards) ->
                val pictures = cards.sortedByDescending { it.voteAverage ?: 0.0 }.mapNotNull { it.backdropPath }
                GenreTile(genre, cards.size, (pictures.firstOrNull { it !in used } ?: pictures.firstOrNull())?.also { used += it })
            }
    }

    /** [recent] with [query] first: each once, the newest [MAX_RECENT]. */
    fun withRecent(recent: List<String>, query: String): List<String> {
        val text = query.trim()
        if (fold(text).trim().length < 2) return recent
        return (listOf(text) + recent.filter { fold(it).trim() != fold(text).trim() }).take(MAX_RECENT)
    }

    const val MAX_RECENT = 6

    /** Titles starting with the words go first, then a word starting with them, then anywhere; null: not found. */
    private fun rank(title: String, wanted: String): Int? = when {
        title.startsWith(wanted) -> 0
        " $wanted" in title -> 1
        wanted in title -> 2
        else -> null
    }

    /** One plain lower-case character for each of [text]'s, so places in it stay the same: "Amélie!" → "amelie ". */
    private fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFC).map { char ->
        val base = if (char.code < 0x80) char else Normalizer.normalize(char.toString(), Normalizer.Form.NFD).first()
        val plain = base.lowercaseChar()
        if (plain.isLetterOrDigit()) plain else ' '
    }.joinToString("")
}

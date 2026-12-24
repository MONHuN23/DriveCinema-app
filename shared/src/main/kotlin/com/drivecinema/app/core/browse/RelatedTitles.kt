package com.drivecinema.app.core.browse

private const val MAX_RELATED = 12

/** A shared title word counts like this many shared genres: a sequel goes before a merely similar film. */
private const val TITLE_WEIGHT = 3

private val TitleStopWords = setOf(
    "the", "and", "for", "with", "from", "part", "movie", "film", "chapter", "egy", "meg", "resz", "rész"
)

private fun genreSet(card: TitleCard): Set<String> = card.genres.mapTo(mutableSetOf()) { it.lowercase() }

private fun titleWords(title: String): Set<String> =
    title.lowercase().split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { word -> word.length >= 3 && word !in TitleStopWords && !word.all(Char::isDigit) }
        .toSet()

/**
 * IMP-006: "More Like This" from the titles already in memory (no network): shared genres and title words, best first.
 * Titles with nothing in common are left out, and so are the films of [card]'s own collection: they have their own row.
 */
fun relatedTitles(card: TitleCard, library: List<TitleCard>): List<TitleCard> {
    val genres = genreSet(card)
    val words = titleWords(card.title)
    val collectionId = card.movie?.collectionId
    return library.asSequence()
        .filter { it.key != card.key && (collectionId == null || it.movie?.collectionId != collectionId) }
        .map { other ->
            val sharedTitle = if (titleWords(other.title).any { it in words }) TITLE_WEIGHT else 0
            other to genreSet(other).count { it in genres } + sharedTitle
        }
        .filter { it.second > 0 }
        .sortedWith(
            compareByDescending<Pair<TitleCard, Int>> { it.second }
                .thenByDescending { it.first.voteAverage ?: 0.0 }
                .thenBy { it.first.title }
        )
        .take(MAX_RELATED)
        .map { it.first }
        .toList()
}

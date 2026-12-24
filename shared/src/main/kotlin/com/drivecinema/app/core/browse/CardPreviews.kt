package com.drivecinema.app.core.browse

/** FEAT-022: whether a film plays in its card while the pointer (PC) or the focus (TV) rests on it. */
enum class PreviewMode(val label: String) {
    OFF("Off"), MUTED("Muted"), SOUND("With sound");

    companion object {
        /** The mode saved under its [name]; null when none was. */
        fun of(name: String?): PreviewMode? = entries.find { it.name == name }
    }
}

/** What a card's preview plays. A preview saves nothing: no watch progress, no facts about the copy. */
object CardPreviews {
    const val MAX_MILLIS = 20_000L

    /** The film, or the video that was started; null for a series and a collection, which aren't one video. */
    fun itemId(card: TitleCard): String? = card.resume?.id ?: card.movie?.id

    /** A started video goes on where it was left ([resumeMs]). A film that wasn't starts a tenth in: its first minutes are logos. */
    fun startMs(card: TitleCard, resumeMs: Long): Long =
        if (resumeMs > 0) resumeMs else (card.movie?.runtimeSeconds ?: 0) * 1000L / 10
}

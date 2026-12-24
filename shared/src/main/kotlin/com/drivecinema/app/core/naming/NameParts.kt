package com.drivecinema.app.core.naming

import com.drivecinema.app.core.metadata.VideoFiles

/**
 * A library name cut into the parts the screens colour (FEAT-011): the title in white, what the app looks for in blue
 * (the year, or the season and episode number), the folders before it and the file type in grey. Joined, the parts are
 * the name again.
 */
data class NamePart(val text: String, val kind: Kind) {
    enum class Kind { PATH, TITLE, KEY, FILE_TYPE }
}

object NameParts {
    /** "S02E04" anywhere, or "Season 02", "(2014)" or a fansub number ("- 1086") at the end of a name without its file type. */
    private val key = Regex("""(?<=^Season )\d+$|\(\d{4}\)$|S\d{2,}E\d{2,}|(?<= - )\d{2,}$""", RegexOption.IGNORE_CASE)
    private val fileType = Regex("\\.(${VideoFiles.VIDEO_EXTENSIONS.joinToString("|")})$", RegexOption.IGNORE_CASE)

    fun of(name: String): List<NamePart> {
        // A folder's path ends with a slash: "Series/Breaking Bad (2008)/".
        val end = if (name.endsWith('/')) "/" else ""
        val whole = name.removeSuffix(end)
        val path = whole.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        val last = whole.substring(path.length)
        val type = fileType.find(last)?.value.orEmpty()
        val stem = last.removeSuffix(type)
        val found = key.find(stem)?.range ?: IntRange(stem.length, stem.length - 1)
        return listOf(
            NamePart(path, NamePart.Kind.PATH),
            NamePart(stem.substring(0, found.first), NamePart.Kind.TITLE),
            NamePart(stem.substring(found), NamePart.Kind.KEY),
            NamePart(stem.substring(found.last + 1), NamePart.Kind.TITLE),
            NamePart(type, NamePart.Kind.FILE_TYPE),
            NamePart(end, NamePart.Kind.PATH)
        ).filter { it.text.isNotEmpty() }
    }
}

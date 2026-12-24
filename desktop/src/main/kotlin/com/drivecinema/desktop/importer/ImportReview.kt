package com.drivecinema.desktop.importer

import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import kotlinx.coroutines.Job
import java.io.File

/** An answer the user gave, with the question of each file (by importKey) it was given for. */
class AnsweredQuestion(val asked: Map<String, ImportQuestion>, /** "Uploads as Alpha (2018)" */ val text: String, internal val work: Job? = null)

/** One question on the import page: about one file, or about a show and all its waiting files. */
data class ReviewItem(val importKeys: List<String>, val question: ImportQuestion, val fileName: String, val answered: AnsweredQuestion?, val canUndo: Boolean) {
    val key: String get() = importKeys.first()
    /** A file may be asked about twice: its show, then its episode. */
    val id: String get() = "$key ${question.title}"
}

/** The open questions and the ones just answered, in the order their files came. */
fun reviewItems(entries: List<ImportQueueEntity>, questions: Map<String, ImportQuestion>, answered: List<AnsweredQuestion>): List<ReviewItem> {
    val byKey = entries.associateBy { it.importKey }
    val open = questions.filter { (key, question) -> byKey[key]?.state == ImportState.NEEDS_REVIEW && answered.none { it.asked[key] == question } }
    val groups = open.entries.groupBy { (key, question) -> if (question.asksShow) "show ${question.showKey}" else key }.values
        .map { group -> group.associate { it.key to it.value } to null } + answered.map { it.asked to it }
    return groups.mapNotNull { (asked, answer) ->
        val files = asked.keys.mapNotNull { byKey[it] }.sortedWith(compareBy({ it.createdAt }, { it.localPath }))
        val first = files.firstOrNull() ?: return@mapNotNull null
        first to ReviewItem(files.map { it.importKey }, asked.getValue(first.importKey), File(first.localPath).name, answer, files.any { it.state != ImportState.DONE })
    }.sortedWith(compareBy({ it.first.createdAt }, { it.first.localPath })).map { it.second }
}

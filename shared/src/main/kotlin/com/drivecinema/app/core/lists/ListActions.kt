package com.drivecinema.app.core.lists

import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.TitleList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What the screens do with the lists. [scope] is the app's, so leaving a screen doesn't stop a change. */
class ListActions(private val lists: UserLists, private val scope: CoroutineScope) {

    fun setOnList(listId: String, card: TitleCard, onList: Boolean) {
        scope.launch { lists.setOnList(listId, card, onList) }
    }

    /** Makes a list, with [first] on it. A blank [name] makes none. */
    fun create(name: String, first: TitleCard? = null, onCreated: (listId: String) -> Unit = {}) {
        scope.launch {
            val listId = lists.create(name) ?: return@launch
            if (first != null) lists.setOnList(listId, first, true)
            onCreated(listId)
        }
    }

    fun rename(listId: String, name: String) {
        scope.launch { lists.rename(listId, name) }
    }

    fun delete(listId: String) {
        scope.launch { lists.delete(listId) }
    }
}

/** The list button of [card]'s page and the menu it opens. */
data class ListMenu(val card: TitleCard, val options: List<Option>) {
    data class Option(val listId: String, val name: String, val isOn: Boolean)

    val isOnAny: Boolean get() = options.any { it.isOn }

    /** "Add to list", "In Watchlist", "In 2 lists". */
    val label: String
        get() {
            val on = options.filter { it.isOn }
            return when (on.size) {
                0 -> "Add to list"
                1 -> "In ${on.single().name}"
                else -> "In ${on.size} lists"
            }
        }
}

fun listMenu(card: TitleCard, lists: List<TitleList>) = ListMenu(card, lists.map { ListMenu.Option(it.id, it.name, card in it) })

/** The question before a list is deleted, on every device. */
object DeleteListTexts {
    fun title(name: String) = "Delete “$name”?"
    const val TEXT = "The films and series on it stay in your library."
    const val CONFIRM = "Delete list"
}

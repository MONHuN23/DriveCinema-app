package com.drivecinema.app.ui.search

import androidx.compose.runtime.saveable.listSaver
import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.drivecinema.app.core.browse.SearchKind
import com.drivecinema.app.core.browse.TitleQuery
import com.drivecinema.app.core.browse.TitleSearch
import com.drivecinema.app.core.metadata.CatalogFilter
import com.drivecinema.app.core.metadata.CatalogSort
import com.drivecinema.app.core.metadata.FormatCategory
import com.drivecinema.app.ui.player.WatchState

/** The search page's recent searches, newest first. Per device. */
@Stable
class RecentSearches(saved: List<String> = emptyList(), private val save: (List<String>) -> Unit = {}) {
    var words: List<String> by mutableStateOf(saved)
        private set

    /** [query] led to something: a result was opened or played. A picked genre has its own tile. */
    fun add(query: TitleQuery) {
        val next = TitleSearch.withRecent(words, query.text)
        if (next == words) return
        words = next
        save(next)
    }

    companion object {
        private const val KEY = "recent_searches"

        fun from(context: Context): RecentSearches {
            val prefs = context.applicationContext.getSharedPreferences("drivecinema_settings", Context.MODE_PRIVATE)
            return RecentSearches(prefs.getString(KEY, null).orEmpty().lines().filter { it.isNotBlank() }) {
                prefs.edit().putString(KEY, it.joinToString("\n")).apply()
            }
        }
    }
}

internal val TitleQuerySaver = listSaver<TitleQuery, Any?>(
    save = { listOf(it.text, it.genre, it.kind) },
    restore = { TitleQuery(it[0] as String, it[1] as String?, it[2] as SearchKind) }
)

internal val CatalogFilterSaver = listSaver<CatalogFilter, Any?>(
    save = { listOf(it.format, it.genre, it.watchState, it.sort) },
    restore = { CatalogFilter(it[0] as FormatCategory, it[1] as String?, it[2] as WatchState?, it[3] as CatalogSort) }
)

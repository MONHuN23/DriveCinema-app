package com.drivecinema.app.ui.collections

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** "Group collections" (FEAT-017): whether the Films grid shows a collection as one stack. Per device. */
@Stable
class CollectionGrouping(saved: Boolean = true, private val save: (Boolean) -> Unit = {}) {
    var isOn: Boolean by mutableStateOf(saved)
        private set

    fun turn(on: Boolean) {
        isOn = on
        save(on)
    }

    companion object {
        private const val KEY = "group_collections"

        fun from(context: Context): CollectionGrouping {
            val prefs = context.applicationContext.getSharedPreferences("drivecinema_settings", Context.MODE_PRIVATE)
            return CollectionGrouping(prefs.getBoolean(KEY, true)) { prefs.edit().putBoolean(KEY, it).apply() }
        }
    }
}

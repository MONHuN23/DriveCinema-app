package com.drivecinema.app.core.devicesync

import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.UserListEntity
import org.json.JSONObject

/**
 * One device's lists in the Drive app folder, `lists-<deviceId>.json` (FEAT-016), next to its [SyncFile] and with the
 * same rule: each device writes only its own file. [items] have shared keys only (`ListKeys.isShared`), no file names.
 * Older apps ask for `progress-` files only, so they never see it.
 */
data class ListSyncFile(val lists: Set<UserListEntity>, val items: Set<ListItemEntity>) {
    companion object {
        const val FILE_PREFIX = "lists-"

        fun fileName(deviceId: String): String = "$FILE_PREFIX$deviceId${SyncFile.FILE_SUFFIX}"

        /** The device ID in a list file's name, or null when the name isn't one of ours. */
        fun deviceIdOf(fileName: String): String? =
            fileName.takeIf { it.startsWith(FILE_PREFIX) && it.endsWith(SyncFile.FILE_SUFFIX) }
                ?.removePrefix(FILE_PREFIX)?.removeSuffix(SyncFile.FILE_SUFFIX)?.takeIf { it.isNotEmpty() }
    }
}

/** JSON for [ListSyncFile]. A file from a newer app or a broken file reads as null; a broken entry is skipped. */
object ListSyncFileCodec {
    const val FORMAT = 1

    fun encode(file: ListSyncFile): String {
        val lists = JSONObject()
        for (list in file.lists) {
            // A null leaves the field out.
            lists.put(list.listId, JSONObject().put("n", list.name).put("c", list.createdAt).put("u", list.updatedAt).put("d", list.deletedAt))
        }
        val items = JSONObject()
        for ((listId, rows) in file.items.groupBy { it.listId }) {
            val json = JSONObject()
            for (row in rows) json.put(row.itemKey, JSONObject().put("a", row.addedAt).put("u", row.updatedAt).put("r", row.removedAt))
            items.put(listId, json)
        }
        return JSONObject().put("format", FORMAT).put("lists", lists).put("items", items).toString()
    }

    fun decode(text: String): ListSyncFile? = runCatching {
        val root = JSONObject(text)
        if (root.optInt("format", -1) != FORMAT) return null
        val lists = root.objects("lists").mapNotNull { (id, o) ->
            val name = o.optString("n").ifBlank { return@mapNotNull null }
            UserListEntity(id, name, createdAt = o.optLong("c"), updatedAt = o.optLong("u"), deletedAt = o.time("d"))
        }
        val itemsByList = root.optJSONObject("items") ?: JSONObject()
        val items = itemsByList.keys().asSequence().toList().flatMap { listId ->
            itemsByList.objects(listId).map { (key, o) ->
                ListItemEntity(listId, key, addedAt = o.optLong("a"), updatedAt = o.optLong("u"), removedAt = o.time("r"))
            }
        }
        ListSyncFile(lists.toSet(), items.toSet())
    }.getOrNull()

    private fun JSONObject.objects(name: String): List<Pair<String, JSONObject>> {
        val json = optJSONObject(name) ?: return emptyList()
        return json.keys().asSequence().toList().mapNotNull { key -> json.optJSONObject(key)?.let { key to it } }
    }

    private fun JSONObject.time(key: String): Long? = optLong(key, 0L).takeIf { it > 0L }
}

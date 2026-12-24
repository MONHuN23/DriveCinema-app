package com.drivecinema.desktop.library

import com.drivecinema.app.core.browse.PreviewMode
import com.drivecinema.desktop.host.HostSettings
import com.drivecinema.desktop.importer.ImportSettings
import com.drivecinema.desktop.local.FolderKind
import com.drivecinema.desktop.local.LibraryFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** The Drive folder used as the library for one Google account. */
data class LibraryFolderSetting(val folderId: String, val folderName: String)

/**
 * Small non-secret settings in `settings.json` in the app data directory. The library folder is kept per
 * Google account, so signing in with another account never shows the wrong folder.
 */
class DesktopSettings(private val file: File) : ImportSettings, HostSettings {

    /** Milestone Q: "Sync with my devices" in the account menu, off by default. */
    @Synchronized
    fun deviceSyncEnabled(): Boolean = read().optBoolean(DEVICE_SYNC, false)

    @Synchronized
    fun setDeviceSyncEnabled(enabled: Boolean) {
        val root = read()
        root.put(DEVICE_SYNC, enabled)
        write(root)
    }

    /** Milestone Q: this install's name in the Drive app folder, made on first use. */
    @Synchronized
    fun deviceSyncId(): String {
        val root = read()
        root.optString(DEVICE_SYNC_ID).takeIf { it.isNotEmpty() }?.let { return it }
        val id = com.drivecinema.app.core.devicesync.DeviceSyncIdentity.newDeviceId()
        root.put(DEVICE_SYNC_ID, id)
        write(root)
        return id
    }

    /** Milestone O: the "Skip intro" switch in the account menu, on by default (D3). Off = no lookups at all. */
    @Synchronized
    fun skipIntroEnabled(): Boolean = read().optBoolean(SKIP_INTRO, true)

    @Synchronized
    fun setSkipIntroEnabled(enabled: Boolean) {
        val root = read()
        root.put(SKIP_INTRO, enabled)
        write(root)
    }

    /** FEAT-022: whether a film plays in its card under the pointer, muted by default. */
    @Synchronized
    fun previewMode(): PreviewMode = PreviewMode.of(read().optString(PREVIEWS)) ?: PreviewMode.MUTED

    @Synchronized
    fun setPreviewMode(mode: PreviewMode) {
        val root = read()
        root.put(PREVIEWS, mode.name)
        write(root)
    }

    /** FEAT-017: "Group collections" on the Films page, on by default. */
    @Synchronized
    fun groupsCollections(): Boolean = read().optBoolean(GROUP_COLLECTIONS, true)

    @Synchronized
    fun setGroupsCollections(on: Boolean) {
        val root = read()
        root.put(GROUP_COLLECTIONS, on)
        write(root)
    }

    /** FEAT-013: the search page's recent searches, newest first. */
    @Synchronized
    fun recentSearches(): List<String> {
        val array = read().optJSONArray(RECENT_SEARCHES) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optString(it).takeIf { text -> text.isNotEmpty() } }
    }

    @Synchronized
    fun setRecentSearches(searches: List<String>) {
        val root = read()
        root.put(RECENT_SEARCHES, org.json.JSONArray(searches))
        write(root)
    }

    @Synchronized
    override fun allowVpn(): Boolean = read().optJSONObject(HOST)?.optBoolean(ALLOW_VPN) ?: false

    @Synchronized
    override fun setAllowVpn(allowed: Boolean) {
        val root = read()
        val host = root.optJSONObject(HOST) ?: JSONObject().also { root.put(HOST, it) }
        host.put(ALLOW_VPN, allowed)
        write(root)
    }

    @Synchronized
    override fun importPaused(): Boolean = read().optJSONObject(IMPORT)?.optBoolean(PAUSED) ?: false

    @Synchronized
    override fun setImportPaused(paused: Boolean) = updateImport { it.put(PAUSED, paused) }

    @Synchronized
    override fun importClearedAt(): Long = read().optJSONObject(IMPORT)?.optLong(CLEARED_AT) ?: 0L

    @Synchronized
    override fun setImportClearedAt(ms: Long) = updateImport { it.put(CLEARED_AT, ms) }

    @Synchronized
    override fun uploadLimit(): Long = read().optJSONObject(IMPORT)?.optLong(UPLOAD_LIMIT) ?: 0L

    @Synchronized
    override fun setUploadLimit(bytesPerSecond: Long) = updateImport { it.put(UPLOAD_LIMIT, bytesPerSecond) }

    private fun updateImport(change: (JSONObject) -> Unit) {
        val root = read()
        val import = root.optJSONObject(IMPORT) ?: JSONObject().also { root.put(IMPORT, it) }
        change(import)
        write(root)
    }

    /** The folders on this computer (not per account: they belong to the machine). */
    private val _folders = MutableStateFlow(read().let { root -> root.optJSONArray(FOLDERS)?.let(::foldersOf) ?: carriedOver(root) })
    override val folders: StateFlow<List<LibraryFolder>> = _folders.asStateFlow()

    @Synchronized
    override fun setFolders(folders: List<LibraryFolder>) {
        val root = read()
        root.put(FOLDERS, JSONArray(folders.map { JSONObject().put("path", it.path).put("kind", it.kind.name).put("stream", it.stream).put("upload", it.upload) }))
        write(root)
        _folders.value = folders
    }

    private fun foldersOf(array: JSONArray) = (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull { json ->
        val path = json.optString("path").ifEmpty { return@mapNotNull null }
        val kind = FolderKind.entries.firstOrNull { it.name == json.optString("kind") } ?: FolderKind.BOTH
        LibraryFolder(path, kind, json.optBoolean("stream"), json.optBoolean("upload"))
    }

    /**
     * FEAT-030: the lists of the three pages before the Folders page. Nothing uploads or is shared that wasn't: only the
     * import folders upload, and only the local ones stream, when sharing was on. The old keys stay for an older version.
     */
    private fun carriedOver(root: JSONObject): List<LibraryFolder> {
        val sharing = root.optJSONObject(HOST)?.optBoolean(SHARING) ?: false
        val import = root.optJSONObject(IMPORT)
        val local = root.optJSONArray(LOCAL_FOLDERS)?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty()
            .filter { it.isNotEmpty() }.map { LibraryFolder(it, FolderKind.BOTH, stream = sharing) }
        val uploading = listOf("MOVIES" to FolderKind.FILMS, "SERIES" to FolderKind.SERIES).mapNotNull { (key, kind) ->
            import?.optString(key)?.ifEmpty { null }?.let { LibraryFolder(it, kind, upload = true) }
        }
        return local.map { folder -> uploading.firstOrNull { it.dir == folder.dir }?.copy(stream = folder.stream) ?: folder } +
            uploading.filter { folder -> local.none { it.dir == folder.dir } }
    }

    @Synchronized
    override fun keptSeparate(): Set<String> =
        read().optJSONArray(KEPT_SEPARATE)?.let { array -> (0 until array.length()).map { array.optString(it) } }.orEmpty().toSet()

    @Synchronized
    override fun keepSeparate(sourceKey: String) {
        val root = read()
        root.put(KEPT_SEPARATE, JSONArray(keptSeparate() + sourceKey))
        write(root)
    }

    @Synchronized
    fun libraryFolder(accountEmail: String): LibraryFolderSetting? {
        val entry = read().optJSONObject(LIBRARY_FOLDERS)?.optJSONObject(accountEmail.lowercase()) ?: return null
        val id = entry.optString("id").takeIf { it.isNotEmpty() } ?: return null
        return LibraryFolderSetting(id, entry.optString("name"))
    }

    @Synchronized
    fun setLibraryFolder(accountEmail: String, setting: LibraryFolderSetting) {
        val root = read()
        val folders = root.optJSONObject(LIBRARY_FOLDERS) ?: JSONObject().also { root.put(LIBRARY_FOLDERS, it) }
        folders.put(accountEmail.lowercase(), JSONObject().put("id", setting.folderId).put("name", setting.folderName))
        write(root)
    }

    private fun read(): JSONObject =
        if (file.exists()) runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() } else JSONObject()

    private fun write(root: JSONObject) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeText(root.toString(2))
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }

    private companion object {
        const val LIBRARY_FOLDERS = "libraryFolders"
        const val FOLDERS = "folders"
        const val KEPT_SEPARATE = "keptSeparate"
        /** Before [FOLDERS]: only read, once. The import folders (MOVIES, SERIES) and [SHARING] too. */
        const val LOCAL_FOLDERS = "localFolders"
        const val IMPORT = "import"
        const val PAUSED = "paused"
        const val CLEARED_AT = "clearedAt"
        const val UPLOAD_LIMIT = "uploadLimit"
        /** Task I.2: whether VPN (Tailscale) addresses may connect. */
        const val HOST = "host"
        const val SHARING = "sharing"
        const val ALLOW_VPN = "allowVpn"
        const val SKIP_INTRO = "skipIntro"
        const val GROUP_COLLECTIONS = "groupCollections"
        const val PREVIEWS = "previews"
        const val RECENT_SEARCHES = "recentSearches"
        const val DEVICE_SYNC = "deviceSync"
        const val DEVICE_SYNC_ID = "deviceSyncId"
    }
}

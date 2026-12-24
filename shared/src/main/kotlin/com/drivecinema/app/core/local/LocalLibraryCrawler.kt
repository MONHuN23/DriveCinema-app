package com.drivecinema.app.core.local

import com.drivecinema.app.core.metadata.ExtraVideos
import com.drivecinema.app.core.metadata.FilmLayout
import com.drivecinema.app.core.metadata.MediaFilenameParser
import com.drivecinema.app.core.metadata.MovieParseResult
import com.drivecinema.app.core.metadata.SeriesLayout
import com.drivecinema.app.core.sync.FolderQueueCrawler

/** One entry of a local folder listing (Android: Storage Access Framework; desktop: the file system). */
data class LocalDocument(
    val documentId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long? = null
) {
    val isFolder: Boolean get() = mimeType == FOLDER_MIME_TYPE

    companion object {
        /** Android's `DocumentsContract.Document.MIME_TYPE_DIR`; the desktop source uses it for folders too. */
        const val FOLDER_MIME_TYPE = "vnd.android.document/directory"
    }
}

/**
 * Reads a local folder tree. [treeUri] identifies the library folder (Android: the SAF tree URI; desktop: the
 * folder's `file:` URI). Abstracted so the crawler can be tested without a device.
 */
interface DocumentTreeSource {
    fun rootDocumentId(treeUri: String): String
    fun listChildren(treeUri: String, parentDocumentId: String): List<LocalDocument>
    /** The playable URI for a document inside the tree (`content://` or `file:`; also the watch-progress key). */
    fun documentUri(treeUri: String, documentId: String): String
}

data class LocalVideo(
    /** Playable URI (`content://` on Android, `file:` on desktop) — the source key and progress key for this copy. */
    val sourceKey: String,
    val fileName: String,
    val sizeBytes: Long?,
    /** The film's title and year, from the file's name or its folder's ([FilmLayout]). */
    val film: MovieParseResult = MediaFilenameParser.parseMovie(fileName)
)

data class LocalEpisode(val video: LocalVideo, val season: Int, val episode: Int, val title: String?)

data class LocalShow(val folderName: String, val title: String, val year: Int?, val episodes: List<LocalEpisode>)

data class LocalLibrary(val films: List<LocalVideo>, val shows: List<LocalShow>) {
    val isEmpty: Boolean get() = films.isEmpty() && shows.all { it.episodes.isEmpty() }
}

/**
 * Crawls a local library folder with exactly the same layout rules as Google Drive (see the in-app Setup
 * Guide): videos directly in the root and anywhere under "Films" are films; "Series/<Show>/<Season n>/" holds
 * episodes, season from the folder name, episode from SxxEyy. A video named like an episode ("Show.S01E04...")
 * outside Series/ (e.g. when a show's own folder was added) becomes an episode of that show, never a film.
 * Samples and trailers ([ExtraVideos]) are left out.
 * Any listing failure throws, so a partial crawl is never treated as the full library.
 */
class LocalLibraryCrawler(private val source: DocumentTreeSource) {

    fun crawl(treeUri: String): LocalLibrary {
        val rootId = source.rootDocumentId(treeUri)
        val rootChildren = source.listChildren(treeUri, rootId)
        val films = mutableListOf<LocalVideo>()
        val shows = mutableListOf<LocalShow>()
        // Episodes found outside Series/, grouped by the show name in their file names.
        val looseEpisodes = linkedMapOf<String, MutableList<LocalEpisode>>()

        fun addFilmOrEpisode(doc: LocalDocument, film: MovieParseResult = MediaFilenameParser.parseMovie(doc.name)) {
            val marked = MediaFilenameParser.parseMarkedEpisode(doc.name)
            if (marked == null) {
                films += toVideo(treeUri, doc).copy(film = film)
            } else {
                looseEpisodes.getOrPut(marked.cleanShowName) { mutableListOf() } +=
                    LocalEpisode(toVideo(treeUri, doc), marked.season, marked.episode, marked.episodeTitle)
            }
        }

        rootChildren.filter { isVideo(it, null) }.forEach { addFilmOrEpisode(it) }

        rootChildren.firstOrNull { it.isFolder && it.name.trim().equals("Films", ignoreCase = true) }?.let { filmsFolder ->
            val queue = ArrayDeque<LocalDocument>().apply { add(filmsFolder) }
            while (queue.isNotEmpty()) {
                val folder = queue.removeFirst()
                val children = source.listChildren(treeUri, folder.documentId)
                val folderName = folder.name.takeIf { folder != filmsFolder }
                val names = FilmLayout.read(folderName, children.filter { isVideo(it, folderName) }.map { it.name })
                for (child in children) {
                    when {
                        child.isFolder -> queue.add(child)
                        isVideo(child, folderName) -> addFilmOrEpisode(child, names.getValue(child.name))
                    }
                }
            }
        }

        rootChildren.firstOrNull { it.isFolder && it.name.trim().equals("Series", ignoreCase = true) }?.let { seriesFolder ->
            for (showFolder in source.listChildren(treeUri, seriesFolder.documentId).filter { it.isFolder }) {
                val parsedShow = MediaFilenameParser.parseFolder(showFolder.name)
                val episodes = mutableListOf<LocalEpisode>()
                fun addEpisodes(seasonFolderName: String?, files: List<LocalDocument>) {
                    val keys = SeriesLayout.episodeKeys(seasonFolderName, files.map { it.name }, parsedShow.cleanTitle)
                    for (file in files) {
                        val key = keys.getValue(file.name)
                        episodes += LocalEpisode(toVideo(treeUri, file), key.season, key.episode, key.episodeTitle)
                    }
                }
                val children = source.listChildren(treeUri, showFolder.documentId)
                addEpisodes(null, children.filter { isVideo(it, showFolder.name) })
                for (child in children.filter { it.isFolder }) {
                    addEpisodes(child.name, source.listChildren(treeUri, child.documentId).filter { isVideo(it, child.name) })
                }
                shows += LocalShow(showFolder.name, parsedShow.cleanTitle, parsedShow.year, episodes)
            }
        }

        for ((showName, episodes) in looseEpisodes) {
            val parsedShow = MediaFilenameParser.parseMovie(showName)
            shows += LocalShow(showName, parsedShow.cleanTitle, parsedShow.year, episodes)
        }

        return LocalLibrary(films, shows)
    }

    private fun isVideo(doc: LocalDocument, folderName: String?): Boolean =
        !doc.isFolder && FolderQueueCrawler.isVideo(doc.mimeType, doc.name) && !ExtraVideos.isExtra(doc.name, folderName)

    private fun toVideo(treeUri: String, doc: LocalDocument) =
        LocalVideo(source.documentUri(treeUri, doc.documentId), doc.name, doc.sizeBytes)
}

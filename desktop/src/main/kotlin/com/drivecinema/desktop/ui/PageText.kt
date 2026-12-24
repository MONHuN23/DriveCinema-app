package com.drivecinema.desktop.ui

import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.core.metadata.MediaInfoFormat
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.desktop.host.PairedDevice
import com.drivecinema.desktop.local.LibraryFolder
import com.drivecinema.desktop.local.LocalFolderStatus
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Task P.6: the words the desktop's settings pages show, kept out of the composables so they can be tested (the
// desktop has no Compose UI-test library).

/**
 * [text] in at most [maxChars] characters, cut in the middle: a path keeps its drive and its last folders, a file name
 * its start and its extension ("C:\Users\Janix\Vid…\Breaking Bad\Season 01"). The end gets the larger share.
 */
fun middleEllipsis(text: String, maxChars: Int): String {
    require(maxChars >= 5) { "Too short to shorten: $maxChars" }
    if (text.length <= maxChars) return text
    val keep = maxChars - 1
    val head = keep * 2 / 5
    return text.take(head) + "…" + text.takeLast(keep - head)
}

private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)
private val dayMonthYear = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH)
private val time = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

/** "today", "yesterday", "on 21 October", or "on 21 October 2025" in another year. */
fun friendlyDay(epochMillis: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val day = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when {
        day == today -> "today"
        day == today.minusDays(1) -> "yesterday"
        day.year == today.year -> "on " + day.format(dayMonth)
        else -> "on " + day.format(dayMonthYear)
    }
}

/** "today at 12:49", "yesterday at 09:03", "on 27 October": the time only while it still helps. */
fun friendlyDateTime(epochMillis: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val day = friendlyDay(epochMillis, now, zone)
    return if (day.startsWith("on ")) day else "$day at ${Instant.ofEpochMilli(epochMillis).atZone(zone).format(time)}"
}

/** "Last seen today at 12:49", or when it was paired if it hasn't connected since. */
fun pairedDeviceLine(pairedAt: Long, lastSeenAt: Long?, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String =
    if (lastSeenAt != null) "Last seen ${friendlyDateTime(lastSeenAt, now, zone)}" else "Paired ${friendlyDay(pairedAt, now, zone)}"

private fun count(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** "96 films, 118 series. Updated today at 10:08." */
fun librarySummary(films: Int, series: Int, updatedAt: Long?, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String =
    "${count(films, "film", "films")}, ${count(series, "series", "series")}." + (updatedAt?.let { " Updated ${friendlyDateTime(it, now, zone)}." } ?: "")

/** The account menu's shorter line: "214 titles · Updated 10:08". */
fun libraryMenuLine(titles: Int, updatedAt: Long?, zone: ZoneId = ZoneId.systemDefault()): String =
    listOfNotNull(count(titles, "title", "titles"), updatedAt?.let { "Updated ${Instant.ofEpochMilli(it).atZone(zone).format(time)}" }).joinToString(" · ")

/** What a paired device is, for its icon. */
enum class DeviceKind { PHONE, TV, PC }

private val tvWords = setOf("tv", "bravia", "shield", "chromecast", "aftmm", "aftka", "aftr")
/** "DriveCinema desktop" is what a computer sends when it can't read its host name. */
private val pcWords = setOf("desktop", "laptop")
private val tvMakers = setOf("tcl", "hisense", "philips", "sony", "sharp", "toshiba", "thomson", "skyworth", "panasonic")

/**
 * A guess from the name a device paired with (pairing sends no type). Phones and TVs send "Maker Model" ("Google
 * Pixel 9a"), a computer its host name, which has no space ("DESKTOP-ELT3101", "janix-ubuntu"). A TV says so in its
 * name ("NVIDIA SHIELD Android TV") or is a TV maker's model that starts with the screen size ("TCL 55C6K").
 */
fun deviceKind(name: String): DeviceKind {
    val words = name.trim().lowercase(Locale.ROOT).split(' ', '-', '_').filter { it.isNotEmpty() }
    return when {
        !name.trim().contains(' ') || words.any { it in pcWords } -> DeviceKind.PC
        words.any { it in tvWords || it.endsWith("tv") } -> DeviceKind.TV
        words.first() in tvMakers && words.getOrNull(1)?.matches(Regex("\\d{2}[a-z].*")) == true -> DeviceKind.TV
        else -> DeviceKind.PHONE
    }
}

/** An import queue row's state chip, or null while its text says it all ([queueDetails]). */
fun importChip(state: ImportState): Pair<String, DcStatusKind>? = when (state) {
    ImportState.UPLOADING, ImportState.SKIPPED -> null
    ImportState.QUEUED -> "Waiting" to DcStatusKind.Neutral
    ImportState.DONE -> "Uploaded" to DcStatusKind.Success
    ImportState.NEEDS_REVIEW -> "Needs review" to DcStatusKind.Warning
    ImportState.FAILED -> "Failed" to DcStatusKind.Warning
    ImportState.CANCELLED -> "Cancelled" to DcStatusKind.Neutral
}

/** The one thing a queue row offers. */
enum class ImportRowAction(val label: String) { CANCEL("Cancel"), RETRY("Retry"), REVIEW("Review") }

fun importRowAction(state: ImportState): ImportRowAction? = when (state) {
    ImportState.QUEUED, ImportState.UPLOADING -> ImportRowAction.CANCEL
    ImportState.FAILED, ImportState.CANCELLED -> ImportRowAction.RETRY
    ImportState.NEEDS_REVIEW -> ImportRowAction.REVIEW
    ImportState.SKIPPED, ImportState.DONE -> null
}

/** What happened to a queue row's file, or null. */
fun queueDetails(entry: ImportQueueEntity): String? = entry.message?.takeIf { it.isNotEmpty() }

/** The local file's name when it gets another one on Drive (FEAT-029), or null. */
fun originalName(entry: ImportQueueEntity): String? = File(entry.localPath).name.takeIf { it != entry.fileName }

/** A recognised file by its title, "Dune (2021)"; any other by its file name. */
fun libraryTitle(entry: ImportQueueEntity): String = if (originalName(entry) == null) entry.fileName else entry.fileName.substringBeforeLast('.')

/** "14.7 of 47.3 GB", with both units while they differ. */
fun uploadedOf(entry: ImportQueueEntity): String {
    val total = MediaInfoFormat.sizeLabel(entry.sizeBytes).orEmpty()
    val done = MediaInfoFormat.sizeLabel(entry.bytesUploaded) ?: "0 MB"
    return if (done.substringAfterLast(' ') == total.substringAfterLast(' ')) "${done.substringBeforeLast(' ')} of $total" else "$done of $total"
}

/** What else is in the queue: "2 waiting, 1 failed"; null when that is nothing, or only what is done. */
fun queueLine(states: List<ImportState>): String? = listOf(
    ImportState.QUEUED to "waiting", ImportState.NEEDS_REVIEW to "to review", ImportState.FAILED to "failed", ImportState.CANCELLED to "cancelled"
).mapNotNull { (state, word) -> states.count { it == state }.takeIf { it > 0 }?.let { "$it $word" } }.joinToString(", ").ifEmpty { null }

private fun videos(status: LocalFolderStatus): List<String> {
    val episodes = (status.videoCount ?: 0) - status.filmCount
    return listOfNotNull(count(status.filmCount, "film", "films").takeIf { status.filmCount > 0 }, count(episodes, "episode", "episodes").takeIf { episodes > 0 })
}

/** A folder card's line: "1 film", "2 films · 95 episodes", "Not connected · uploads wait". */
fun foundText(folder: LibraryFolder, status: LocalFolderStatus?, isScanning: Boolean): String = when {
    status?.isAvailable == false -> if (folder.upload) "Not connected · uploads wait" else "Not connected"
    status?.videoCount == null -> if (isScanning) "Looking for videos…" else "Not read yet"
    status.videoCount == 0 -> "No videos"
    else -> videos(status).joinToString(" · ")
}

/** "95 episodes are already here", asked when Upload is switched on. */
fun existingTitle(status: LocalFolderStatus?): String = when (status?.videoCount) {
    null -> "Some videos may already be here"
    1 -> "${videos(status).single()} is already here"
    else -> "${videos(status).joinToString(" and ")} are already here"
}

/** "TV" while it is the only one; the device's own name tells several apart. */
fun deviceLabel(device: PairedDevice, all: List<PairedDevice>): String {
    val kind = deviceKind(device.name)
    return if (all.count { deviceKind(it.name) == kind } > 1) device.name else when (kind) { DeviceKind.TV -> "TV"; DeviceKind.PHONE -> "Phone"; DeviceKind.PC -> "PC" }
}

/** The account menu's note on Folders: "2 left" while uploads run or wait, or null. */
fun importLeft(states: List<ImportState>): String? =
    states.count { it == ImportState.UPLOADING || it == ImportState.QUEUED }.takeIf { it > 0 }?.let { "$it left" }

/** The last folder of [path] ("Season 01" of "D:\Series\Show\Season 01"), the folder row's title. */
fun folderName(path: String): String = path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\').ifEmpty { path }

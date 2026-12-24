package com.drivecinema.desktop.ui

import com.drivecinema.app.core.database.entity.ImportQueueEntity
import com.drivecinema.app.core.database.entity.ImportState
import com.drivecinema.app.ui.design.DcStatusKind
import com.drivecinema.desktop.local.LibraryFolder
import com.drivecinema.desktop.local.LocalFolderStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Task P.6: the words on the desktop's settings pages (pure; the desktop has no Compose UI-test library). */
class PageTextTest {

    private val utc = ZoneOffset.UTC
    private fun at(text: String) = LocalDateTime.parse(text).toInstant(utc).toEpochMilli()
    private val now = at("2026-10-28T15:30:00")

    @Test
    fun longPathsAndFileNamesAreShortenedInTheMiddle() {
        val path = "C:\\Users\\Janix\\Videos\\Downloads\\Series\\Breaking Bad\\Season 01"
        val short = middleEllipsis(path, 40)
        assertEquals(40, short.length)
        assertTrue(short, short.startsWith("C:\\Users\\Janix"))
        assertTrue(short, short.endsWith("Breaking Bad\\Season 01"))
        assertEquals(1, short.count { it == '…' })

        val file = "Stranger.Things.S04E07.Chapter.Seven.The.Massacre.at.Hawkins.Lab.2160p.mkv"
        assertTrue(middleEllipsis(file, 30).endsWith("2160p.mkv"))
        assertEquals("Short.mkv", middleEllipsis("Short.mkv", 30))
    }

    @Test
    fun datesReadAsTodayYesterdayOrADay() {
        assertEquals("today", friendlyDay(at("2026-10-28T09:00:00"), now, utc))
        assertEquals("yesterday", friendlyDay(at("2026-10-27T23:59:00"), now, utc))
        assertEquals("on 21 October", friendlyDay(at("2026-10-21T10:00:00"), now, utc))
        assertEquals("on 3 December 2025", friendlyDay(at("2025-12-03T10:00:00"), now, utc))

        assertEquals("today at 12:49", friendlyDateTime(at("2026-10-28T12:49:00"), now, utc))
        assertEquals("yesterday at 09:03", friendlyDateTime(at("2026-10-27T09:03:00"), now, utc))
        assertEquals("on 27 September", friendlyDateTime(at("2026-09-27T12:49:00"), now, utc))
    }

    @Test
    fun aPairedDeviceSaysWhenItWasLastSeen() {
        assertEquals(
            "Last seen today at 12:49",
            pairedDeviceLine(at("2026-10-21T10:00:00"), at("2026-10-28T12:49:00"), now, utc)
        )
        assertEquals("Paired yesterday", pairedDeviceLine(at("2026-10-27T10:00:00"), null, now, utc))
    }

    @Test
    fun theDeviceIconIsGuessedFromItsName() {
        assertEquals(DeviceKind.PHONE, deviceKind("Google Pixel 9a"))
        assertEquals(DeviceKind.PHONE, deviceKind("Xiaomi 2201117TG"))
        assertEquals(DeviceKind.PHONE, deviceKind("Sony XQ-DQ54"))
        assertEquals(DeviceKind.TV, deviceKind("TCL 55C6K"))
        assertEquals(DeviceKind.TV, deviceKind("NVIDIA SHIELD Android TV"))
        assertEquals(DeviceKind.TV, deviceKind("Xiaomi MiTV-AXSO0"))
        assertEquals(DeviceKind.PC, deviceKind("DESKTOP-ELT3101"))
        assertEquals(DeviceKind.PC, deviceKind("janix-ubuntu"))
        assertEquals(DeviceKind.PC, deviceKind("DriveCinema desktop"))
    }

    @Test
    fun everyQueueStateHasAChipAndAtMostOneAction() {
        assertEquals("Waiting" to DcStatusKind.Neutral, importChip(ImportState.QUEUED))
        assertNull(importChip(ImportState.UPLOADING))
        assertEquals("Uploaded" to DcStatusKind.Success, importChip(ImportState.DONE))
        assertEquals("Needs review" to DcStatusKind.Warning, importChip(ImportState.NEEDS_REVIEW))
        assertEquals("Failed" to DcStatusKind.Warning, importChip(ImportState.FAILED))
        assertEquals("Cancelled" to DcStatusKind.Neutral, importChip(ImportState.CANCELLED))
        assertNull(importChip(ImportState.SKIPPED))

        assertEquals(ImportRowAction.CANCEL, importRowAction(ImportState.UPLOADING))
        assertEquals(ImportRowAction.CANCEL, importRowAction(ImportState.QUEUED))
        assertEquals(ImportRowAction.RETRY, importRowAction(ImportState.FAILED))
        assertEquals(ImportRowAction.REVIEW, importRowAction(ImportState.NEEDS_REVIEW))
        assertNull(importRowAction(ImportState.SKIPPED))
        assertNull(importRowAction(ImportState.DONE))
    }

    @Test
    fun aQueueRowSaysWhatTheFileIsAndWhyItWaits() {
        val entry = ImportQueueEntity(
            importKey = "k", localPath = "D:\\in\\Ted.S01E02.mkv", fileName = "Ted.S01E02.mkv", sizeBytes = 1_503_238_553, lastModifiedMs = 1,
            targetFolderPath = "Series/Ted (2024)/Season 01", libraryRootId = "root", state = ImportState.QUEUED
        )
        assertNull(queueDetails(entry))
        assertEquals("No SxxEyy in the name", queueDetails(entry.copy(targetFolderPath = null, state = ImportState.NEEDS_REVIEW, message = "No SxxEyy in the name")))
        assertNull(originalName(entry))
        assertEquals("Ted S01E02", libraryTitle(entry.copy(fileName = "Ted S01E02.mkv")))
        assertEquals("Ted.S01E02.mkv", originalName(entry.copy(fileName = "Ted S01E02.mkv")))
        assertEquals("0 MB of 1.4 GB", uploadedOf(entry))
        assertEquals("1.0 of 1.4 GB", uploadedOf(entry.copy(bytesUploaded = 1L shl 30)))
    }

    @Test
    fun thePageAndTheMenuSayHowManyAreLeft() {
        val states = listOf(ImportState.DONE, ImportState.UPLOADING, ImportState.QUEUED, ImportState.SKIPPED, ImportState.NEEDS_REVIEW)
        assertEquals("1 waiting, 1 to review", queueLine(states - ImportState.UPLOADING))
        assertNull(queueLine(listOf(ImportState.DONE, ImportState.SKIPPED)))
        assertEquals("2 left", importLeft(states))
        assertNull(importLeft(listOf(ImportState.DONE, ImportState.SKIPPED)))
    }

    @Test
    fun theLibrarySaysWhatIsInItAndWhenItWasRead() {
        assertEquals("96 films, 1 series. Updated today at 10:08.", librarySummary(96, 1, at("2026-10-28T10:08:00"), now, utc))
        assertEquals("1 film, 0 series.", librarySummary(1, 0, null, now, utc))
        assertEquals("214 titles · Updated 10:08", libraryMenuLine(214, at("2026-10-28T10:08:00"), utc))
    }

    @Test
    fun aFolderSaysWhatIsInIt() {
        assertEquals("Season 01", folderName("D:\\Series\\Show\\Season 01\\"))
        assertEquals("Films", folderName("/home/janix/Videos/Films"))
        val folder = LibraryFolder("D:\\Films", upload = true)
        val found = LocalFolderStatus("D:\\Films", isAvailable = true, videoCount = 96, filmCount = 1)
        assertEquals("1 film · 95 episodes", foundText(folder, found, false))
        assertEquals("1 film and 95 episodes are already here", existingTitle(found))
        assertEquals("95 episodes are already here", existingTitle(found.copy(videoCount = 95, filmCount = 0)))
        assertEquals("1 film is already here", existingTitle(found.copy(videoCount = 1)))
        assertEquals("No videos", foundText(folder, found.copy(videoCount = 0, filmCount = 0), false))
        assertEquals("Not connected · uploads wait", foundText(folder, found.copy(isAvailable = false), false))
        assertEquals("Not connected", foundText(folder.copy(upload = false), found.copy(isAvailable = false), false))
        assertEquals("Looking for videos…", foundText(folder, found.copy(videoCount = null), true))
    }

    @Test
    fun pairShowsWhatIsMissing() {
        assertEquals("AB3D4E", pairingCodeInput("ab-3d 4e5"))
        assertEquals("Find the PC, or type its address", pairBlockedReason("", "AB3D4E"))
        assertEquals("Enter all 6 characters of the code", pairBlockedReason("192.168.1.20", "AB3"))
        assertNull(pairBlockedReason("192.168.1.20", "AB3D4E"))
    }
}

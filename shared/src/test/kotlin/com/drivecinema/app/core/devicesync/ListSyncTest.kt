package com.drivecinema.app.core.devicesync

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.drivecinema.app.core.browse.TitleCard
import com.drivecinema.app.core.browse.titleLists
import com.drivecinema.app.core.database.DriveCinemaDatabase
import com.drivecinema.app.core.database.entity.ListItemEntity
import com.drivecinema.app.core.database.entity.MediaItemEntity
import com.drivecinema.app.core.database.entity.MediaType
import com.drivecinema.app.core.database.entity.UserListEntity
import com.drivecinema.app.core.database.entity.UserListEntity.Companion.WATCHLIST_ID
import com.drivecinema.app.core.lists.UserLists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** FEAT-016: lists on a phone and a TV, synced through one (fake) Drive app folder. */
class ListSyncTest {
    private class FakeAppFolder : AppFolder {
        val files = LinkedHashMap<String, Pair<String, String>>() // id → (name, content)
        var writes = 0
        var modifiedTime: String? = null

        override suspend fun listSyncFiles(accessToken: String) = files.map { (id, file) -> AppDataFile(id, file.first, modifiedTime) }
        override suspend fun download(fileId: String, accessToken: String) = files.getValue(fileId).second
        override suspend fun create(name: String, content: String, accessToken: String): String {
            writes++
            return "f${files.size}".also { files[it] = name to content }
        }
        override suspend fun update(fileId: String, content: String, accessToken: String) {
            writes++
            files[fileId] = files.getValue(fileId).first to content
        }
        fun listFile(deviceId: String) = files.values.firstOrNull { it.first == "lists-$deviceId.json" }?.second
    }

    private inner class Device(val id: String) {
        private val dir = Files.createTempDirectory("drivecinema-listsync").toFile()
        val db = Room.databaseBuilder<DriveCinemaDatabase>(name = File(dir, "test.db").absolutePath)
            .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
        val lists = UserLists(db.userListDao()) { now }
        private val sync = DeviceSync(db.deviceSyncDao(), db.userListDao(), folder, DeviceSyncIdentity(id, id, "test")) { now }

        suspend fun sync() = assertTrue(sync.run("token") is DeviceSyncResult.Synced)
        suspend fun put(title: TitleCard, onList: Boolean = true, listId: String = WATCHLIST_ID) {
            now++
            lists.setOnList(listId, title, onList)
        }
        suspend fun shown() = titleLists(db.userListDao().allLists(), db.userListDao().allItems(), library)
            .associate { list -> list.name to list.cards.map { it.title } }
        fun close() { db.close(); dir.deleteRecursively() }
    }

    private val folder = FakeAppFolder()
    private var now = 1_761_740_000_000L
    private val phone = Device("phone")
    private val tv = Device("tv")

    private fun film(id: String, tmdbId: Int?) = TitleCard(movie = MediaItemEntity(id, MediaType.MOVIE, id, parentFolderId = "f", tmdbId = tmdbId))
    private val alien = film("Alien", 348)
    private val dune = film("Dune", 438631)
    private val library = listOf(alien, dune)

    @After
    fun tearDown() {
        phone.close()
        tv.close()
    }

    @Test
    fun aDeviceWithoutListsWritesNoListFile() = runBlocking {
        phone.sync()
        assertNull(folder.listFile("phone"))
    }

    @Test
    fun changesReachTheOtherDeviceAndThenNothingIsWritten() = runBlocking {
        phone.put(alien)
        val horror = phone.lists.create("Horror")!!
        phone.put(alien, listId = horror)
        phone.sync(); tv.sync()
        assertEquals(mapOf("Watchlist" to listOf("Alien"), "Horror" to listOf("Alien")), tv.shown())

        tv.put(alien, onList = false)
        tv.put(dune)
        now++
        tv.lists.rename(horror, "Scary")
        tv.sync(); phone.sync()
        assertEquals(mapOf("Watchlist" to listOf("Dune"), "Scary" to listOf("Alien")), phone.shown())

        tv.sync(); phone.sync()
        folder.writes = 0
        repeat(2) { tv.sync(); phone.sync() }
        assertEquals(0, folder.writes)
    }

    @Test
    fun anOldFileDoesNotBringARemovedTitleBack() = runBlocking {
        phone.put(alien)
        phone.sync(); tv.sync()
        tv.put(alien, onList = false)
        tv.sync()
        // The phone stays off: its file still has the title.
        repeat(2) { tv.sync() }
        assertEquals(emptyList<String>(), tv.shown()["Watchlist"])
        phone.sync()
        assertEquals(emptyList<String>(), phone.shown()["Watchlist"])
    }

    @Test
    fun aDeletedListComesBackOnlyForATitleAddedLater() = runBlocking {
        val list = phone.lists.create("Family")!!
        phone.put(alien, listId = list)
        phone.sync(); tv.sync()

        now++
        phone.lists.delete(list)
        phone.sync(); tv.sync()
        assertFalse("Family" in tv.shown())

        // Offline, the TV added to the list after the phone deleted it.
        tv.put(dune, listId = list)
        tv.sync(); phone.sync()
        assertEquals(listOf("Dune", "Alien"), phone.shown()["Family"])
        assertEquals(phone.shown(), tv.shown())
    }

    @Test
    fun localTitlesAndWrongClocksStayOnTheirDevice() = runBlocking {
        phone.put(film("local:movie-hash", null))
        phone.sync()
        assertNull("nothing to share", folder.listFile("phone"))

        val future = now + 2 * ProgressMerge.MAX_FUTURE_MS
        folder.files["z"] = "lists-fast.json" to
            ListSyncFileCodec.encode(ListSyncFile(emptySet(), setOf(ListItemEntity(WATCHLIST_ID, "tmdb:movie:348", future, future))))
        phone.put(dune)
        phone.sync(); tv.sync()
        assertEquals(listOf("Dune"), tv.shown()["Watchlist"])
        assertFalse("local:" in folder.listFile("phone")!!)
    }

    /** BUG-017: what was done while the clock was days ahead, and later changes of the same titles, never left the device. */
    @Test
    fun changesMadeWithAFastClockSyncOnceItIsRight() = runBlocking {
        val right = now
        now += 3 * ProgressMerge.MAX_FUTURE_MS
        phone.put(dune)
        phone.put(alien)
        val horror = phone.lists.create("Horror")!!
        phone.put(dune, listId = horror)
        val gone = phone.lists.create("Gone")!!
        phone.put(alien, listId = gone)
        phone.lists.delete(gone)

        now = right
        phone.put(dune, onList = false, listId = horror)
        now += 10_000
        folder.modifiedTime = java.time.Instant.ofEpochMilli(now + 2 * ProgressMerge.MAX_FUTURE_MS).toString()
        folder.files["p"] = "progress-pc.json" to "{"
        val before = phone.db.userListDao().allItems()
        phone.sync()
        assertEquals("this clock is the wrong one", before, phone.db.userListDao().allItems())

        folder.modifiedTime = null
        phone.sync(); tv.sync()
        assertEquals(mapOf("Watchlist" to listOf("Alien", "Dune"), "Horror" to emptyList()), tv.shown())
        assertEquals(tv.shown(), phone.shown())

        now += 10_000
        tv.put(alien, onList = false)
        tv.sync(); phone.sync()
        assertEquals("a later change on another device wins", listOf("Dune"), phone.shown()["Watchlist"])
    }

    @Test
    fun aClearedDatabaseGetsItsListsBackAndUnreadableFilesAreSkipped() = runBlocking {
        phone.put(alien)
        phone.sync()
        folder.files["x"] = "lists-newer.json" to """{"format":9,"items":{"watchlist":{"tmdb:movie:438631":{"a":5,"u":5}}}}"""
        folder.files["y"] = "lists-broken.json" to "{"
        val fresh = Device("phone")
        folder.writes = 0
        fresh.sync()
        assertEquals(listOf("Alien"), fresh.shown()["Watchlist"])
        assertNull(fresh.db.userListDao().allItems().find { it.itemKey == "tmdb:movie:438631" })
        assertEquals("nothing new to upload", 0, folder.writes)
        fresh.close()
    }

    @Test
    fun theFileReadsBackAsItWas() {
        val file = ListSyncFile(
            setOf(UserListEntity("u_1", "Ünnepi \"filmek\"", 1, 2), UserListEntity("u_2", "Gone", 1, 3, deletedAt = 3)),
            setOf(ListItemEntity(WATCHLIST_ID, "tmdb:movie:1", 1, 1), ListItemEntity("u_1", "drive:series:x", 2, 4, removedAt = 4))
        )
        assertEquals(file, ListSyncFileCodec.decode(ListSyncFileCodec.encode(file)))
        assertEquals("tv", ListSyncFile.deviceIdOf(ListSyncFile.fileName("tv")))
        assertNull(ListSyncFile.deviceIdOf(SyncFile.fileName("tv")))
        assertNull(SyncFile.deviceIdOf(ListSyncFile.fileName("tv")))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun aChangedListSyncsOnceTheUserStops() = runTest {
        var enabled = true
        var syncs = 0
        val controller = DeviceSyncController(
            switch = object : DeviceSyncSwitch {
                override fun isEnabled() = enabled
                override fun setEnabled(enabled: Boolean) = Unit
            },
            needsPermissionText = "",
            accessToken = { "token" },
            sync = { syncs++; DeviceSyncResult.Synced(0, 0, false, 0) }
        )
        val changes = MutableStateFlow<Long?>(1)
        val job = launch { controller.syncListChanges(changes) }
        advanceTimeBy(60_000)
        assertEquals("the lists as the app started with them", 0, syncs)
        for (at in 2L..4L) { changes.value = at; advanceTimeBy(1_000) }
        assertEquals(0, syncs)
        advanceTimeBy(DeviceSyncController.LIST_CHANGE_DELAY_MS); runCurrent()
        assertEquals(1, syncs)

        enabled = false
        changes.value = 5
        advanceTimeBy(60_000)
        assertEquals("sync is off", 1, syncs)
        job.cancel()
    }
}

package com.drivecinema.app.core.devicesync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

/** FEAT-031: a phone and a TV ask for folders, a PC makes them, through one (fake) Drive app folder. */
class FolderWishesTest {
    private class FakeAppFolder : AppFolder {
        val files = LinkedHashMap<String, Pair<String, String>>()
        var writes = 0
        override suspend fun listSyncFiles(accessToken: String) = files.map { (id, file) -> AppDataFile(id, file.first, null) }
        override suspend fun download(fileId: String, accessToken: String) = files.getValue(fileId).second
        override suspend fun create(name: String, content: String, accessToken: String): String {
            writes++
            return "f${files.size}".also { files[it] = name to content }
        }
        override suspend fun update(fileId: String, content: String, accessToken: String) {
            writes++
            files[fileId] = files.getValue(fileId).first to content
        }
    }

    private val folder = FakeAppFolder()
    private var now = 1_000_000L
    private val phone = FolderWishes(null) { now }
    private val tv = FolderWishes(null) { now }
    private val pc = FolderWishes(null) { now }
    private val made = mutableListOf<String>()
    private var maker: FolderMaker? = { path -> made += path.joinToString("/"); null }

    private suspend fun FolderWishes.sync() {
        val id = when (this) { phone -> "phone"; tv -> "tv"; else -> "pc" }
        sync(folder.listSyncFiles("t"), folder, id, "t", isPc = this === pc, maker = maker)
    }
    private fun FolderWishes.stateOf(path: String) = FolderWishes.stateOf(file.value, path)

    private val dune = "Films/Dune (2021)"
    private val ted = "Series/Ted (2024)/Season 01"

    @Test
    fun thePcMakesEachFolderOnceAndTheAskingDevicesHearOfIt() = runBlocking {
        phone.ask(listOf(dune, ted)); phone.sync()
        now++
        tv.ask(listOf(dune)); tv.sync()
        assertEquals(FolderWishState.Waiting, phone.stateOf(dune))
        pc.sync(); pc.sync()
        assertEquals(listOf(dune, ted), made)
        phone.sync(); tv.sync()
        assertEquals(FolderWishState.Ready, phone.stateOf(dune))
        assertEquals(FolderWishState.Ready, phone.stateOf(ted))
        assertEquals(FolderWishState.Ready, tv.stateOf(dune))
        assertNull(tv.stateOf(ted))

        val writes = folder.writes
        phone.sync(); tv.sync(); pc.sync()
        assertEquals("nothing changed, nothing is written", writes, folder.writes)
    }

    @Test
    fun aCancelledWishIsNotMade() = runBlocking {
        phone.ask(listOf(dune)); phone.sync()
        phone.cancel(dune); phone.sync()
        pc.sync()
        assertEquals(emptyList<String>(), made)
        assertNull(phone.stateOf(dune))
    }

    @Test
    fun aPcThatCannotWriteKeepsTheWishesOpen() = runBlocking {
        val works = maker
        phone.ask(listOf(dune, ted)); phone.sync()
        maker = null
        pc.sync()
        assertEquals(setOf(dune, ted), pc.unanswered.value)
        maker = { throw IOException("offline") }
        pc.sync(); phone.sync()
        assertEquals(FolderWishState.Waiting, phone.stateOf(dune))
        maker = works
        pc.sync()
        assertEquals(listOf(dune, ted), made)
        assertTrue(pc.unanswered.value.isEmpty())
    }

    @Test
    fun aRefusedWishSaysWhyAndCanBeAskedAgain() = runBlocking {
        val works = maker
        maker = { "Two folders have this name." }
        phone.ask(listOf(dune)); phone.sync(); pc.sync(); phone.sync()
        assertEquals(FolderWishState.Failed("Two folders have this name."), phone.stateOf(dune))
        maker = works
        phone.ask(listOf(dune))
        assertEquals(FolderWishState.Waiting, phone.stateOf(dune))
        phone.sync(); pc.sync(); phone.sync()
        assertEquals(FolderWishState.Ready, phone.stateOf(dune))
        assertEquals(listOf(dune), made)
    }

    @Test
    fun answeredWishesAreForgottenAfterAMonth() = runBlocking {
        phone.ask(listOf(dune)); phone.sync(); pc.sync(); phone.sync()
        now += 31L * 24 * 60 * 60 * 1000
        phone.sync(); pc.sync()
        assertNull(phone.stateOf(dune))
        assertEquals(FolderWishFile(), pc.file.value)
        assertEquals(listOf(dune), made)
    }

    @Test
    fun wishesOutliveTheAppAndOtherFilesAreSkipped() = runBlocking {
        val dir = Files.createTempDirectory("drivecinema-wishes").toFile()
        try {
            val store = File(dir, "wishes.json")
            FolderWishes(store) { now }.ask(listOf(ted))
            assertEquals(FolderWishState.Waiting, FolderWishes(store).stateOf(ted))
            store.writeText("{")
            assertNull(FolderWishes(store).stateOf(ted))
        } finally {
            dir.deleteRecursively()
        }
        folder.files["x"] = "folders-newer.json" to """{"format":9,"wishes":{"Films/X (2020)":5}}"""
        folder.files["y"] = "folders-broken.json" to "{"
        pc.sync()
        assertEquals(emptyList<String>(), made)
        val file = FolderWishFile(mapOf(dune to 1L), mapOf(ted to FolderAnswer(1, 2, "no"), dune to FolderAnswer(3, 4)))
        assertEquals(file, FolderWishFile.decode(file.encode()))
    }
}

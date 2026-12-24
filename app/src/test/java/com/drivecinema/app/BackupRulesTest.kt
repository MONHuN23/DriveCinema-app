package com.drivecinema.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Files encrypted with AndroidKeyStore keys can't be decrypted elsewhere, so they must never leave the device. */
class BackupRulesTest {
    private val encryptedFiles = File("src/main/java").walk()
        .filter { it.extension == "kt" }
        .flatMap { Regex("\"(\\w+\\.enc)\"").findAll(it.readText()).map { match -> match.groupValues[1] } }
        .toSet()

    private fun assertAllExcluded(section: String, where: String) {
        for (name in encryptedFiles) {
            assertTrue("$where must exclude $name", section.contains("<exclude domain=\"file\" path=\"$name\" />"))
        }
    }

    @Test
    fun everyEncryptedFileIsLeftOutOfBackupAndTransfer() {
        assertTrue(
            encryptedFiles.containsAll(
                listOf("auth_credentials.enc", "paired_hosts.enc", "linked_tvs.enc", "linked_phones.enc")
            )
        )
        assertAllExcluded(File("src/main/res/xml/backup_rules.xml").readText(), "backup_rules")
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        for (tag in listOf("cloud-backup", "device-transfer")) {
            assertAllExcluded(rules.substringAfter("<$tag>").substringBefore("</$tag>"), tag)
        }
    }
}

package com.drivecinema.desktop.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** BUG-042: Fedora's own VLC (ffmpeg-free) can't decode HEVC / E-AC-3 / DTS; RPM Fusion's ffmpeg can. */
class FedoraCodecsTest {

    private val fedoraTools: (String) -> Boolean = { it == "rpm" || it == "dnf" }

    @Test
    fun fedoraWithOnlyFfmpegFreeIsMissingTheCodecs() {
        assertTrue(FedoraCodecs.check("Linux", fedoraTools, installed = { it == "libavcodec-free" }))
    }

    @Test
    fun rpmFusionFfmpegIsEnough() {
        // After `dnf swap`, ffmpeg-libs replaces libavcodec-free; a machine with both is fine too.
        assertFalse(FedoraCodecs.check("Linux", fedoraTools, installed = { it == "ffmpeg-libs" }))
        assertFalse(FedoraCodecs.check("Linux", fedoraTools, installed = { it == "ffmpeg-libs" || it == "libavcodec-free" }))
        assertFalse(FedoraCodecs.check("Linux", fedoraTools, installed = { it == "libavcodec-free" || it == "libavcodec-freeworld" }))
    }

    @Test
    fun otherSystemsNeverAsk() {
        val onlyFree: (String) -> Boolean = { it == "libavcodec-free" }
        assertFalse(FedoraCodecs.check("Windows 11", { true }, onlyFree))
        assertFalse(FedoraCodecs.check("Mac OS X", { true }, onlyFree))
        assertFalse(FedoraCodecs.check("Linux", { it == "apt-get" }, onlyFree)) // Debian/Ubuntu: no rpm, no dnf
        assertFalse(FedoraCodecs.check("Linux", { it == "rpm" }, onlyFree)) // rpm without dnf (e.g. openSUSE)
        assertFalse(FedoraCodecs.check("Linux", fedoraTools, installed = { false })) // no ffmpeg at all: VLC decides
    }

    @Test
    fun oneCommandBehindOnePasswordDialogEnablesRpmFusionAndSwapsFfmpeg() {
        val command = FedoraCodecs.COMMAND
        assertEquals(listOf("pkexec", "/bin/sh", "-c"), command.take(3))
        assertEquals(4, command.size)
        val script = command[3]
        assertTrue(script.contains("rpm -q --quiet rpmfusion-free-release || dnf install -y https://mirrors.rpmfusion.org/free/fedora/"))
        // The swap only runs once RPM Fusion is there.
        assertTrue(script.contains("} && dnf swap -y ffmpeg-free ffmpeg --allowerasing"))
        assertFalse("nonfree isn't needed for ffmpeg", script.contains("nonfree"))
    }

    @Test
    fun aDismissedPasswordDialogIsACancelNotAFailure() {
        assertEquals(VlcInstaller.Result.Cancelled, VlcInstaller.install(FedoraCodecs.COMMAND) { 126 to "" })
        assertEquals(VlcInstaller.Result.Installed, VlcInstaller.install(FedoraCodecs.COMMAND) { 0 to "Complete!" })
        val failed = VlcInstaller.install(FedoraCodecs.COMMAND) { 1 to "Updating and loading repositories:\nError: Unable to find a match: ffmpeg\n" }
        assertTrue(failed is VlcInstaller.Result.Failed && failed.detail.endsWith("Error: Unable to find a match: ffmpeg"))
    }
}

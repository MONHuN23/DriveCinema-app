package com.drivecinema.desktop.player

import java.util.concurrent.TimeUnit

/**
 * BUG-042: Fedora's own VLC is built on `ffmpeg-free`, which has no HEVC (H.265), E-AC-3 or DTS decoder. Most films and
 * series then play nothing: VLC reads the whole file in seconds and stops, as if it had finished. The fix is RPM
 * Fusion's full `ffmpeg` in place of `ffmpeg-free`; [COMMAND] does that behind one password dialog. Nothing is bundled
 * with DriveCinema, and VLC picks the new libavcodec up after a restart.
 */
object FedoraCodecs {
    private const val RPM_FUSION_FREE_RELEASE =
        "https://mirrors.rpmfusion.org/free/fedora/rpmfusion-free-release-\$(rpm -E %fedora).noarch.rpm"

    /** One pkexec call, so one password: enable RPM Fusion (free) unless it already is, then swap the ffmpeg packages. */
    val COMMAND = listOf(
        "pkexec", "/bin/sh", "-c",
        "{ rpm -q --quiet rpmfusion-free-release || dnf install -y $RPM_FUSION_FREE_RELEASE; } && " +
            "dnf swap -y ffmpeg-free ffmpeg --allowerasing"
    )
    const val MANUAL_HINT = "You can also run in a terminal:\n" +
        "sudo dnf install $RPM_FUSION_FREE_RELEASE\n" +
        "sudo dnf swap ffmpeg-free ffmpeg --allowerasing"

    @Volatile
    private var missing: Boolean? = null

    @Volatile
    private var skipped = false

    /**
     * True on Fedora while only `ffmpeg-free` is installed, until the user chooses "Play anyway" for this session.
     * Checked once (runs `rpm`, blocking: call off the UI thread), see [recheck].
     */
    val isMissing: Boolean
        get() = !skipped && (missing ?: recheck())

    /** Checks again, e.g. after "Install codecs" finished. */
    fun recheck(): Boolean = check().also { missing = it }

    /** "Play anyway": don't ask again until DriveCinema restarts. */
    fun skipForThisSession() {
        skipped = true
    }

    /**
     * RPM Fusion's `ffmpeg-libs` replaces Fedora's `libavcodec-free`, and its `libavcodec-freeworld` adds the codecs beside
     * it: either is enough. Other distros have none of them, so they never ask.
     */
    internal fun check(
        osName: String = System.getProperty("os.name").orEmpty(),
        onPath: (String) -> Boolean = VlcInstaller::isOnPath,
        installed: (String) -> Boolean = ::rpmInstalled
    ): Boolean =
        osName.startsWith("Linux") && onPath("rpm") && onPath("dnf") &&
            installed("libavcodec-free") && !installed("ffmpeg-libs") && !installed("libavcodec-freeworld")

    private fun rpmInstalled(name: String): Boolean = try {
        val process = ProcessBuilder("rpm", "-q", "--quiet", name)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        if (process.waitFor(10, TimeUnit.SECONDS)) process.exitValue() == 0 else false.also { process.destroyForcibly() }
    } catch (e: Exception) {
        false
    }
}

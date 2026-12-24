package com.drivecinema.app.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Test

/** BUG-027: samples and trailers of downloads, and titles that only have the word. */
class ExtraVideosTest {

    @Test
    fun samplesAndTrailersOfDownloads() {
        listOf(
            "Jumanji.The.Next.Level.2019.2160p.UHD.BluRay.HYBRID.REMUX.DTS-X.7.1.DoVi-HDR.HEVC.HuN-GOODWILL.Sample.mkv",
            "sample.cal.bdrip-denzo.mkv", "sample.mkv", "Sample-Film.mkv", "film-sample.mkv", "Film.720p.sample.mkv",
            "Film (2019) Trailer 2.mkv", "Film.2019-trailer.mkv", "trailer.mp4", "1917.sample.mkv",
            "Show.S01E04.sample.mkv", "Show.S01E04.1080p.WEB-GRP.sample.mkv", "show.s01e04.720p-grp-sample.mkv", "The.Sample.2010.1080p-GRP.sample.mkv"
        ).forEach { assertEquals(it, true, ExtraVideos.isExtra(it)) }
        listOf("Sample", "samples", "Trailers").forEach { assertEquals(it, true, ExtraVideos.isExtra("Film.2019.1080p.mkv", it)) }
    }

    @Test
    fun titlesWithTheWord() {
        listOf(
            "Sample (2019).mkv", "The Sample (2010).mkv", "Sample.People.2000.DVDRip.mkv", "Trailer Park Boys S01E01.mkv", "Trailer.Park.Boys.mkv",
            "Trailer Park Boys The Movie (2006).mkv", "Show S01E04 The Sample.mkv", "Show.S01E04.The.Sample.1080p.WEB.mkv", "Show S02E03 - Trailer Trash.mkv",
            "05 - The Trailer.mkv", "Free Samples (2012).mkv", "Resample.mkv", "Film (2019).mkv"
        ).forEach { assertEquals(it, false, ExtraVideos.isExtra(it)) }
        assertEquals(false, ExtraVideos.isExtra("Sample.mkv", "Sample (2019)"))
        assertEquals("its own sample", true, ExtraVideos.isExtra("Sample.2019.1080p-GRP.sample.mkv", "Sample (2019)"))
    }
}

package com.drivecinema.app.core.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPairingListeningTest {
    @Test
    fun anUnknownIpShowsNoAddressAndSaysWhatToCheck() {
        val listening = TvPairingListening.of(null, TvPairingServer.DEFAULT_PORT)
        assertNull(listening.address)
        assertTrue(listening.status.contains("Wi-Fi"))
        assertTrue("No made-up IP", !Regex("\\d+\\.\\d+\\.\\d+").containsMatchIn(listening.status))
    }

    @Test
    fun theAddressCarriesThePortOnlyWhenItIsNotTheDefault() {
        assertEquals("10.0.0.5", TvPairingListening.of("10.0.0.5", TvPairingServer.DEFAULT_PORT).address)
        assertEquals("10.0.0.5:40000", TvPairingListening.of("10.0.0.5", 40000).address)
    }
}

package com.drivecinema.app.core.pairing

/** What the TV's pairing dialog says once the server listens. [address] is null when there is no IP to type. */
data class TvPairingListening(val address: String?, val status: String) {
    companion object {
        fun of(ip: String?, port: Int): TvPairingListening = if (ip == null) {
            TvPairingListening(null, "Couldn't read this TV's IP address. Check the Wi-Fi connection, then try again.")
        } else {
            TvPairingListening(
                address = if (port == TvPairingServer.DEFAULT_PORT) ip else "$ip:$port",
                status = "Listening on Wi-Fi ($ip:$port)..."
            )
        }
    }
}

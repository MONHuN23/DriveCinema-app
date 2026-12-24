package com.drivecinema.desktop.security

class InMemoryCredentialStore(private var stored: StoredCredentials? = null) : CredentialStore {
    override val description = "memory"
    override val isSystemKeyring = false
    override fun load() = stored
    override fun save(credentials: StoredCredentials) { stored = credentials }
    override fun clear() { stored = null }
}

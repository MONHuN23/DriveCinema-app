package com.drivecinema.app.core.player

import android.content.Context
import android.util.Log
import com.drivecinema.app.MainActivity
import com.drivecinema.app.core.auth.GoogleAuthManager
import com.drivecinema.app.core.security.AuthCredentialStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The Drive access token for streaming: [cachedAccessToken] until Drive refuses it, then a refreshed one. Blocking. */
class AccessTokenProvider(
    private val context: Context,
    // Written by the token refresh callback, read on ExoPlayer's loader thread (report F-11).
    @Volatile private var cachedAccessToken: String
) : TokenProvider {
    private val credentialStore = AuthCredentialStore(context)
    private val authManager = GoogleAuthManager()

    override fun getAccessToken(): String {
        if (cachedAccessToken.isNotEmpty()) return cachedAccessToken
        return forceRefresh()
    }

    @Synchronized
    override fun forceRefresh(): String {
        val creds = credentialStore.getCredentials()
        if (creds != null && creds.refreshToken.isNotEmpty()) {
            var token = ""
            val latch = CountDownLatch(1)
            authManager.refreshAccessToken(context, MainActivity.GOOGLE_CLIENT_ID, creds.refreshToken) { result ->
                result.fold(
                    onSuccess = { refreshedToken ->
                        token = refreshedToken
                        cachedAccessToken = refreshedToken
                        Log.i(TAG, "Access token refreshed successfully")
                    },
                    onFailure = { error -> Log.e(TAG, "Token refresh failed: ${error.message}", error) }
                )
                latch.countDown()
            }
            try {
                latch.await(10, TimeUnit.SECONDS)
            } catch (e: InterruptedException) {
                Log.e(TAG, "Token refresh interrupted", e)
            }
            if (token.isNotEmpty()) return token
        }
        return cachedAccessToken
    }

    private companion object {
        const val TAG = "AccessTokenProvider"
    }
}

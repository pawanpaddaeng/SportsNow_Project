package com.example.cpen321application.user

import android.content.Context
import android.util.Log
import com.example.cpen321application.core.network.ServerApi
import com.example.cpen321application.core.session.AuthTokenStore
import com.example.cpen321application.core.session.Session
import com.example.cpen321application.core.session.jwtToken
import com.example.cpen321application.user.dto.RegisterNotifRequest
import com.example.cpen321application.user.dto.readAuthResponse
import com.google.android.gms.tasks.Task
import com.google.firebase.messaging.FirebaseMessaging
import com.google.gson.JsonParseException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import kotlin.coroutines.resume

// result of trying to register this device for push notifications
enum class NotifRegistrationResult {
    // the server saved this device's Firebase token
    REGISTERED,
    // nothing to do right now (Firebase not set up or server unreachable), the user stays signed in
    SKIPPED,
    // the server didn't accept it, the user is sent back to sign in
    FAILED
}

/*
    Sends this device's Firebase token to the server (POST api/register_notif)
    so the user can get push notifications. Runs at app start when a saved JWT
    exists and after sign in / sign up. Session.call renews an expired JWT
    silently and sends the user to sign in if the session can't be used.
    unregister deletes the Firebase token once the user is signed out
 */
object NotificationRegistration {
    private const val TAG = "NotifRegistration"

    // signing in right after signing out waits for the old token to be deleted, so it gets a new one
    private val tokenLock = Mutex()

    suspend fun register(context: Context): NotifRegistrationResult {
        val fcmToken = getFirebaseToken() ?: return NotifRegistrationResult.SKIPPED

        return try {
            val response = Session.call(context) { authorization ->
                ServerApi.userService.registerNotif(
                    authorization = authorization,
                    request = RegisterNotifRequest(fcmToken = fcmToken)
                )
            } ?: return NotifRegistrationResult.FAILED

            if (readAuthResponse(response)?.msg == "success") {
                NotifRegistrationResult.REGISTERED
            } else {
                // server_error or an unreadable reply: start over from sign in
                Session.requireSignIn()
                NotifRegistrationResult.FAILED
            }
        } catch (e: IOException) {
            Log.w(TAG, "Could not reach the server to register notifications", e)
            NotifRegistrationResult.SKIPPED
        } catch (e: JsonParseException) {
            Log.w(TAG, "Could not read the server's reply to registering notifications", e)
            NotifRegistrationResult.SKIPPED
        }
    }

    /*  deletes this device's Firebase token, so it stops getting the signed out user's
        notifications. The server removes the token when Firebase rejects its next push to
        it. Needs no JWT, so it also works after the session ended. A failure (e.g. no
        connection) is only logged, the next app launch without a session tries again
     */
    suspend fun unregister() {
        tokenLock.withLock {
            val deleted = awaitFirebase { it.deleteToken() }
            if (deleted?.isSuccessful == false) {
                Log.w(TAG, "Could not delete the Firebase token", deleted.exception)
            }
        }
    }

    /*  sends a token Firebase just replaced (onNewToken). This can run while the
        app is closed, so it can't renew an expired session or show sign in: it
        only sends the token if a saved JWT exists and ignores failures. The next
        app launch runs register() again, which handles renewal
     */
    suspend fun registerNewToken(context: Context, fcmToken: String) {
        val jwt = jwtToken ?: AuthTokenStore.load(context) ?: return
        try {
            val response = ServerApi.userService.registerNotif(
                authorization = "Bearer $jwt",
                request = RegisterNotifRequest(fcmToken = fcmToken)
            )
            Log.d(TAG, "Sent new Firebase token, server reply: ${readAuthResponse(response)?.msg}")
        } catch (e: IOException) {
            Log.w(TAG, "Could not send the new Firebase token", e)
        } catch (e: JsonParseException) {
            Log.w(TAG, "Could not read the server's reply to the new Firebase token", e)
        }
    }

    // this device's Firebase token, or null if Firebase isn't set up (no google-services.json)
    private suspend fun getFirebaseToken(): String? = tokenLock.withLock {
        awaitFirebase { it.token }?.takeIf { it.isSuccessful }?.result
    }

    // waits for a Firebase task to finish or fail, or returns null if Firebase isn't set up
    private suspend fun <T> awaitFirebase(start: (FirebaseMessaging) -> Task<T>): Task<T>? {
        return try {
            suspendCancellableCoroutine { continuation ->
                start(FirebaseMessaging.getInstance()).addOnCompleteListener { task ->
                    continuation.resume(task)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            // FirebaseMessaging.getInstance() throws this when no FirebaseApp was set up
            Log.w(TAG, "Firebase is not set up", e)
            null
        }
    }
}

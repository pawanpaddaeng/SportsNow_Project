package com.example.cpen321application.testutil

import androidx.test.platform.app.InstrumentationRegistry
import com.example.cpen321application.BuildConfig
import com.example.cpen321application.core.session.AuthTokenStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

// how long a call to the server may take
private const val CALL_TIMEOUT_SECONDS = 10L

/*  User A, the account signed in to the app on this emulator, calling the server's interface
    directly. The tests run inside the app, so they read the token the app saved when the
    tester signed in, and need nothing passed to them. Used to find User A's user_id for the
    test's SQL, and the chat User A shares with a friend
 */
object SignedInUser {
    private val token: String
        get() = AuthTokenStore.load(InstrumentationRegistry.getInstrumentation().targetContext)
            ?: error("No user is signed in to the app, sign in on the emulator first")

    // the signed in user's user_id
    fun userId(): Int = call("GET", "api/users/me", body = null).getJSONObject("user").getInt("user_id")

    // the chat_id of the chat the signed in user shares with their friend called name
    fun friendChatId(name: String): Int {
        val friends = call("GET", "api/friends", body = null).getJSONArray("friends")
        val friend = (0 until friends.length()).map { friends.getJSONObject(it) }
            .firstOrNull { "${it.getString("first_name")} ${it.getString("last_name")}" == name }
            ?: error("$name isn't a friend of the signed in user")
        return friend.getInt("chat_id")
    }

    // calls the server as the signed in user and returns its reply, failing the test if it isn't a success
    private fun call(method: String, path: String, body: JSONObject?): JSONObject {
        val request = Request.Builder()
            .url(BuildConfig.API_BASE_URL.trimEnd('/') + "/" + path)
            .header("Authorization", "Bearer $token")
            .method(method, body?.toString()?.toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { response ->
            val reply = response.body?.string().orEmpty()
            check(response.isSuccessful) { "$method /$path failed with ${response.code}: $reply" }
            return JSONObject(reply)
        }
    }

    private val JSON = "application/json".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
}

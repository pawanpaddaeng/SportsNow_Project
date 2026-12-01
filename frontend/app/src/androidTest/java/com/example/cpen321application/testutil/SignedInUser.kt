package com.example.cpen321application.testutil

import androidx.test.platform.app.InstrumentationRegistry
import com.example.cpen321application.BuildConfig
import com.example.cpen321application.core.session.AuthTokenStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

// how long a call to the server may take
private const val CALL_TIMEOUT_SECONDS = 10L

/*  User A, the account signed in to the app on this emulator, calling the server's interface
    directly. The tests run inside the app, so they read the token the app saved when the
    tester signed in, and need nothing passed to them. Used to put User A and User B back in
    the state a test starts from, and to tell User B who User A is
 */
object SignedInUser {
    private val token: String
        get() = AuthTokenStore.load(InstrumentationRegistry.getInstrumentation().targetContext)
            ?: error("No user is signed in to the app, sign in on the emulator first")

    // the signed in user's first and last name, as other users find them in search
    fun fullName(): String {
        val user = call("GET", "api/users/me", body = null).getJSONObject("user")
        return "${user.getString("f_name")} ${user.getString("l_name")}"
    }

    // the user with exactly this name as search sends them, with friendship_status, null if nobody has it
    fun findUser(name: String): JSONObject? {
        val query = URLEncoder.encode(name, "UTF-8")
        val users = call("GET", "api/users/search?q=$query", body = null).getJSONArray("users")
        return (0 until users.length()).map { users.getJSONObject(it) }
            .firstOrNull { "${it.getString("first_name")} ${it.getString("last_name")}" == name }
    }

    fun sendFriendRequest(userId: Int) {
        call("POST", "api/friends/requests", JSONObject().put("user_id", userId))
    }

    // declines the pending request the user sent to the signed in user
    fun declineFriendRequestFrom(userId: Int) {
        val requests = call("GET", "api/friends/requests", body = null).getJSONArray("requests")
        val request = (0 until requests.length()).map { requests.getJSONObject(it) }
            .firstOrNull { it.getJSONObject("sender").getInt("user_id") == userId }
            ?: error("User $userId has no pending friend request to the signed in user")
        call("PATCH", "api/friends/requests/${request.getInt("request_id")}", JSONObject().put("decision", "decline"))
    }

    fun removeFriend(userId: Int) {
        call("DELETE", "api/friends/$userId", body = null)
    }

    // calls the server as the signed in user and returns its reply, failing the test if it isn't a success.
    // OkHttp, since HttpURLConnection can't send PATCH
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

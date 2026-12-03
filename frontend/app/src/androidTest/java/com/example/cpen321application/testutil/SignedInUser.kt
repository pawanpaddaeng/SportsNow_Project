package com.example.cpen321application.testutil

import androidx.test.platform.app.InstrumentationRegistry
import com.example.cpen321application.BuildConfig
import com.example.cpen321application.core.session.AuthTokenStore
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit

// how long a call to the server may take
private const val CALL_TIMEOUT_SECONDS = 10L

// every game the tests make has a title starting with this, so they can find and cancel them again
const val TEST_GAME_PREFIX = "E2E "

/*  User A, the account signed in to the app on this emulator, calling the server's public
    interface directly, as the app does. The tests run inside the app, so they read the token
    the app saved when the tester signed in, and use the app's own API_BASE_URL, so this works
    with any back end, local or deployed. It never changes the back end in any way User A
    couldn't in the app: it's used to set up and clean up User A's own games, friendships and
    requests quickly, and to check what User B did
 */
object SignedInUser {
    private val token: String
        get() = AuthTokenStore.load(InstrumentationRegistry.getInstrumentation().targetContext)
            ?: error("No user is signed in to the app, sign in on the emulator first")

    private fun me(): JSONObject = call("GET", "api/users/me").getJSONObject("user")

    // the signed in user's first and last name, as other users find them in search
    fun fullName(): String {
        val user = me()
        return "${user.getString("f_name")} ${user.getString("l_name")}"
    }

    // the user with exactly this name as search sends them, with friendship_status, null if nobody has it
    fun findUser(name: String): JSONObject? {
        val query = URLEncoder.encode(name, "UTF-8")
        val users = call("GET", "api/users/search?q=$query").getJSONArray("users")
        return users.objects().firstOrNull { "${it.getString("first_name")} ${it.getString("last_name")}" == name }
    }

    fun isFriend(userId: Int): Boolean =
        call("GET", "api/friends").getJSONArray("friends").objects().any { it.getInt("user_id") == userId }

    fun sendFriendRequest(userId: Int) {
        call("POST", "api/friends/requests", JSONObject().put("user_id", userId))
    }

    // declines the pending request the user sent to the signed in user, if there is one
    fun declineFriendRequestFrom(userId: Int) {
        val request = call("GET", "api/friends/requests").getJSONArray("requests").objects()
            .firstOrNull { it.getJSONObject("sender").getInt("user_id") == userId } ?: return
        call("PATCH", "api/friends/requests/${request.getInt("request_id")}", JSONObject().put("decision", "decline"))
    }

    fun removeFriend(userId: Int) {
        call("DELETE", "api/friends/$userId")
    }

    /*  makes the signed in user and the user called name not friends, and declines the user's
        request if they sent one. Returns false if the signed in user has a request pending to
        them, which only they can answer
     */
    fun resetFriendshipWith(name: String): Boolean {
        val user = findUser(name) ?: error("No user is named $name")
        val userId = user.getInt("user_id")
        when (user.getString("friendship_status")) {
            "friends" -> removeFriend(userId)
            "request_received" -> declineFriendRequestFrom(userId)
            "request_sent" -> return false
        }
        return true
    }

    /*  creates a game organized by the signed in user, as the app's form does, starting
        daysAhead days from now at spot, with room for 10 players. Returns its id
     */
    fun createGame(title: String, sport: String, spot: TestPoint, daysAhead: Long): Int {
        val body = JSONObject()
            .put("title", title)
            .put("sport", sport)
            .put("description", "Made by the E2E tests")
            .put("starts_at", Instant.now().plusSeconds(daysAhead * 24 * 60 * 60).toString())
            .put("location_name", "$title Court")
            .put("address", "E2E test address")
            .put("latitude", spot.latitude)
            .put("longitude", spot.longitude)
            .put("max_players", 10)
            .put("skill_level", "any")
        return call("POST", "api/games", body).getJSONObject("game").getInt("game_id")
    }

    // the game as the server sends it, with status and has_started
    fun game(gameId: Int): JSONObject = call("GET", "api/games/$gameId").getJSONObject("game")

    // the games the signed in user organized, and the ones they joined
    fun organizedGames(): List<JSONObject> = myGames("organized_games")
    fun joinedGames(): List<JSONObject> = myGames("joined_games")

    private fun myGames(key: String): List<JSONObject> {
        val reply = call("GET", "api/games/mine")
        return if (reply.has(key)) reply.getJSONArray(key).objects() else emptyList()
    }

    // the games Discover shows near spot
    fun discoverGames(spot: TestPoint): List<JSONObject> {
        val reply = call("GET", "api/games/discover?lat=${spot.latitude}&lng=${spot.longitude}")
        if (!reply.has("games")) return emptyList()
        return reply.getJSONArray("games").objects().map { it.getJSONObject("game") }
    }

    // the game called title that Discover shows near spot, null if it doesn't
    fun discoverGame(title: String, spot: TestPoint): JSONObject? =
        discoverGames(spot).firstOrNull { it.getString("title") == title }

    // the join requests waiting for the signed in user, who organizes the game
    fun pendingJoinRequests(gameId: Int): List<JSONObject> =
        call("GET", "api/games/$gameId/join-requests").getJSONArray("requests").objects()

    fun cancelGame(gameId: Int) {
        call("POST", "api/games/$gameId/cancel")
    }

    // cancels the signed in user's test games that are still on, so they don't pile up on a shared back end
    fun cancelTestGames() {
        organizedGames()
            .filter { it.getString("title").startsWith(TEST_GAME_PREFIX) }
            .filter { it.getString("status") == "scheduled" && !it.getBoolean("has_started") }
            .forEach { cancelGame(it.getInt("game_id")) }
    }

    // calls the server as the signed in user and returns its reply, failing the test if it isn't a success
    private fun call(method: String, path: String, body: JSONObject? = null): JSONObject {
        val request = Request.Builder()
            .url(BuildConfig.API_BASE_URL.trimEnd('/') + "/" + path)
            .header("Authorization", "Bearer $token")
            // OkHttp needs a body for POST, PATCH and PUT, so those send {} when there's nothing to send
            .method(method, (body ?: JSONObject().takeIf { method != "GET" && method != "DELETE" })?.toString()?.toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { response ->
            val reply = response.body?.string().orEmpty()
            check(response.isSuccessful) { "$method /$path failed with ${response.code}: $reply" }
            return JSONObject(reply)
        }
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    private val JSON = "application/json".toMediaType()

    private val client = OkHttpClient.Builder()
        .connectTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
}

package com.example.cpen321application.testutil

import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.example.cpen321application.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.rules.ExternalResource
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/*  how the E2E tests ask scripts/run-e2e-user-b, running in a second terminal, for help.
    Must match LogTag, SqlResultFile and SqlFailed in the helper:
      - "RUN SQL: files/<name>": the test saves its SQL in the app's files first. The helper
        reads the file with run-as, runs it in the MySQL container, and writes SQL_DONE.
      - "TOKEN FOR: <Google id>": the helper makes a sign-in token for that test user in the
        backend container (backend/tests/e2e/makeTestToken.ts) and writes the token.
      - "USER B: <step>": the helper shows a manual tester the step.
    The helper writes its answer, or SQL_FAILED, to RESULT_FILE, which the test reads with a
    shell command
 */
const val E2E_LOG_TAG = "E2ETest"
private const val SQL_FILE_NAME = "e2e-test.sql"
private const val RESULT_FILE = "/data/local/tmp/e2e-sql-result"
private const val SQL_DONE = "done"
private const val SQL_FAILED = "failed"

// how long the helper may take to answer a request
private const val HELPER_TIMEOUT_MILLIS = 60_000L

// how often the test checks again for the helper's answer, which usually comes within a second or two
private const val RECHECK_MILLIS = 200L

// how long the server may take to answer a message sent with sendAs
private const val SEND_TIMEOUT_MILLIS = 30_000L

// the port of the backend's chat WebSocket when the app talks to it directly, without Caddy, as ChatConnection does
private const val CHAT_SOCKET_PORT = 8080
private const val CLOSE_NORMAL = 1000

// metres in one degree of latitude on the sphere MySQL's ST_Distance_Sphere measures on (radius 6,370,986 m)
private const val METRES_PER_DEGREE_SQL = "(6370986 * PI() / 180)"

// what a test fails with when scripts/run-e2e-user-b doesn't answer
private const val HELPER_NOT_RUNNING = "The helper scripts/run-e2e-user-b isn't running, so the test's data " +
    "couldn't be saved. In a second terminal, run .\\scripts\\run-e2e-user-b.ps1 (Windows) or " +
    "./scripts/run-e2e-user-b.sh (macOS/Linux) from the repository folder, then run the tests again"

/*  the E2E tests' link to scripts/run-e2e-user-b. Each test keeps the SQL that saves its data
    before it and removes it after it in its own file, and runs it with runSql
 */
object E2eHelper {
    private val device: UiDevice get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    // User A's user_id, the @a of every test's SQL
    private val userAId: Int by lazy { SignedInUser.userId() }

    // set once the helper didn't answer, kept for the rest of the run, so the remaining tests fail straight away
    private var helperMissing = false

    // tokens made for test users since the test data was last saved, by Google id
    private val tokens = mutableMapOf<String, String>()

    /*  the helper saves the test data in the local MySQL container, so the app must use the
        local backend too. The local backend is plain HTTP on port 3000 (no Caddy), the deployed
        one is HTTPS, so an https:// address means the app would never see the saved data
     */
    fun usesLocalBackend(): Boolean = Uri.parse(BuildConfig.API_BASE_URL).scheme == "http"

    fun requireLocalBackend() {
        if (!usesLocalBackend()) {
            throw AssertionError(
                "The E2E tests need the local backend, but the app uses \"${BuildConfig.API_BASE_URL}\". " +
                    "Set API_BASE_URL=http://10.0.2.2:3000 in frontend/local.properties and run the tests again"
            )
        }
    }

    // has the helper run the SQL, after setting @a to User A
    fun runSql(sql: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.filesDir, SQL_FILE_NAME).writeText("SET @a = $userAId;\n$sql")
        // the saved users change, so a token made earlier may be for a user that's gone
        tokens.clear()
        val answer = askHelper("RUN SQL: files/$SQL_FILE_NAME")
        if (answer != SQL_DONE) throw AssertionError("scripts/run-e2e-user-b answered \"$answer\" to the test's SQL")
    }

    // a sign-in token for the saved test user with this Google id, which must start with "e2e-"
    fun token(googleId: String): String = tokens.getOrPut(googleId) { askHelper("TOKEN FOR: $googleId") }

    /*  sends a chat message as a saved test user, through the server's chat WebSocket as that
        user's phone would. Waits until the server has saved it and sent it to the chat
     */
    fun sendAs(googleId: String, chatId: Int, text: String) {
        val token = token(googleId)
        val host = Uri.parse(BuildConfig.API_BASE_URL).host
        val answered = CountDownLatch(1)
        var problem: String? = null
        val socket = OkHttpClient().newWebSocket(
            Request.Builder()
                .url("ws://$host:$CHAT_SOCKET_PORT/?chat_id=$chatId")
                .header("Authorization", "Bearer $token")
                .build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val request = JSONObject().put("type", "send_message").put("chat_id", chatId).put("text", text)
                    webSocket.send(request.toString())
                }

                // the server answers new_message once the message is saved and sent to the chat
                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (JSONObject(text).optString("type") != "new_message") problem = text
                    answered.countDown()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    problem = "${response?.code ?: ""} $t"
                    answered.countDown()
                }
            }
        )
        try {
            if (!answered.await(SEND_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                throw AssertionError("The server didn't answer the message sent as $googleId")
            }
            problem?.let { throw AssertionError("Sending a message as $googleId failed: $it") }
        } finally {
            socket.close(CLOSE_NORMAL, null)
        }
    }

    /*  logs the request for the helper and returns its answer. Fails if the helper reports an
        error or doesn't answer in time. Once it hasn't answered, every later request fails
        straight away, so a run without the helper ends in about a minute
     */
    private fun askHelper(request: String): String {
        if (helperMissing) throw AssertionError(HELPER_NOT_RUNNING)
        device.executeShellCommand("rm -f $RESULT_FILE")
        Log.i(E2E_LOG_TAG, request)

        val deadline = System.currentTimeMillis() + HELPER_TIMEOUT_MILLIS
        while (true) {
            val answer = device.executeShellCommand("cat $RESULT_FILE").trim()
            if (answer == SQL_FAILED) {
                throw AssertionError("scripts/run-e2e-user-b couldn't do \"$request\", its terminal says why")
            }
            // cat prints nothing, or an error, until the helper has written its answer
            if (answer.isNotEmpty() && !answer.contains("No such file")) {
                device.executeShellCommand("rm -f $RESULT_FILE")
                return answer
            }
            if (System.currentTimeMillis() > deadline) {
                helperMissing = true
                throw AssertionError(HELPER_NOT_RUNNING)
            }
            Thread.sleep(RECHECK_MILLIS)
        }
    }
}

/*  saves a test's data before the test, as a JUnit rule, after first removing whatever an
    earlier test or run left. Give it @get:Rule(order = 0) and the compose rule order = 1, so
    the data is saved before the app starts: screens such as Home load once when the app
    starts, and wouldn't show data saved later in @Before. The data isn't removed after each
    test, since the next test removes it anyway: TestDataCleanup removes it once at the end
 */
class TestDataRule(private val seedSql: String, private val cleanupSql: String) : ExternalResource() {
    override fun before() {
        E2eHelper.requireLocalBackend()
        E2eHelper.runSql(cleanupSql + seedSql)
    }
}

/*  removes a test class's data once, after its last test, as a JUnit class rule:
    @ClassRule @JvmField in the class's companion object. Nothing is removed if the app doesn't
    use the local backend, since nothing was saved
 */
class TestDataCleanup(private val cleanupSql: String) : ExternalResource() {
    override fun after() {
        if (E2eHelper.usesLocalBackend()) E2eHelper.runSql(cleanupSql)
    }
}

/*  SQL that saves a game the way the app's createGame does: the game, its organizer as its first
    player, and its chat. Afterwards @<id> holds the game's id. organizer is a SQL user id, e.g.
    "@a" for User A. The game starts daysAhead days from now (UTC, as the backend stores times),
    metresNorth north of spot, with room for 10 players. Titles and sports must not contain quotes
 */
fun gameSql(id: String, organizer: String, title: String, sport: String, spot: TestPoint, metresNorth: Int, daysAhead: Int) = """
INSERT INTO games (organizer_id, title, sport, description, starts_at, location_name, address,
                   latitude, longitude, max_players, skill_level)
VALUES ($organizer, '$title', '$sport', 'Saved by the E2E tests', UTC_TIMESTAMP() + INTERVAL $daysAhead DAY,
        '$title Court', 'E2E test address', ${spot.latitude} + $metresNorth / $METRES_PER_DEGREE_SQL,
        ${spot.longitude}, 10, 'any');
SET @$id = LAST_INSERT_ID();
INSERT INTO game_players (game_id, user_id) VALUES (@$id, $organizer);
INSERT INTO chats (game_id) VALUES (@$id);
"""

/*  SQL that saves a test user, found again by their Google id, which starts with "e2e-" so no real
    account has it. Afterwards @<id> holds their user id. Names must not contain quotes
 */
fun userSql(id: String, googleId: String, firstName: String, lastName: String) = """
INSERT INTO users (google_id, email, first_name, last_name, birth_year)
VALUES ('$googleId', '$googleId@example.com', '$firstName', '$lastName', 1995);
SET @$id = LAST_INSERT_ID();
"""

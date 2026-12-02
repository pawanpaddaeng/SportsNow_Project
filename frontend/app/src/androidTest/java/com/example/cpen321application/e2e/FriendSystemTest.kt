package com.example.cpen321application.e2e

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.example.cpen321application.BuildConfig
import com.example.cpen321application.MainActivity
import com.example.cpen321application.testutil.SignedInUser
import com.example.cpen321application.ui.screens.friends.FRIEND_REQUEST_CARD_TAG
import com.example.cpen321application.ui.screens.friends.PERSON_CARD_TAG
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// the users the tests save before each test, see SEED_SQL. Their names must match it
private const val SEARCHED_NAME = "Sasha Seeker"
private const val RECIPIENT_NAME = "Riley Recipient"
private const val DECLINED_ASKER_NAME = "Dana Asker"
private const val ACCEPTED_ASKER_NAME = "Avery Asker"
private const val FRIEND_NAME = "Charlie Chatter"

// the earlier messages in the chat with Charlie Chatter, oldest first, see SEED_SQL
private const val FRIEND_MESSAGE = "E2E hi from Charlie"
private const val OWN_MESSAGE = "E2E hi back"

// Charlie Chatter's Google id in SEED_SQL, which test9 sends a live message as
private const val FRIEND_GOOGLE_ID = "e2e-friend-charlie"

// the port of the backend's chat WebSocket when the app talks to it directly, without Caddy, as ChatConnection does
private const val CHAT_SOCKET_PORT = 8080
private const val CLOSE_NORMAL = 1000

// a name no user has
private const val UNKNOWN_NAME = "Zqxv Wjkplm"

// how long to wait for the server's answer to a search or a button
private const val SEARCH_TIMEOUT_MILLIS = 10_000L

// how long scripts/run-e2e-user-b may take to answer a request
private const val SQL_TIMEOUT_MILLIS = 60_000L

// how often the test checks again while waiting
private const val RECHECK_MILLIS = 1_000L

// how long a sent message may take to arrive
private const val MESSAGE_TIMEOUT_MILLIS = 30_000L

// how long the chat may take to reconnect once the network is back on
private const val RECONNECT_TIMEOUT_MILLIS = 60_000L

// what a message that couldn't be sent shows under it
private const val NOT_SENT_TEXT = "Not sent, check your connection. Tap to try again."

/*  how the test asks scripts/run-e2e-user-b, running in a second terminal, for help:
      - "RUN SQL: files/<name>": the test saves the SQL in the app's files first. The helper
        reads the file with run-as, runs it in the MySQL container, and writes SQL_DONE.
      - "TOKEN FOR: <Google id>": the helper makes a sign-in token for that test user in the
        backend container and writes the token.
    The helper writes its answer, or SQL_FAILED, to SQL_RESULT_FILE, which the test reads with
    a shell command
 */
private const val LOG_TAG = "FriendSystemTest"
private const val SQL_FILE_NAME = "e2e-friend-test.sql"
private const val SQL_RESULT_FILE = "/data/local/tmp/e2e-sql-result"
private const val SQL_DONE = "done"
private const val SQL_FAILED = "failed"

// what a test fails with when scripts/run-e2e-user-b doesn't answer
private const val HELPER_NOT_RUNNING = "The helper scripts/run-e2e-user-b isn't running, so the test's data " +
    "couldn't be saved. In a second terminal, run .\\scripts\\run-e2e-user-b.ps1 (Windows) or " +
    "./scripts/run-e2e-user-b.sh (macOS/Linux) from the repository folder, then run the tests again"

/*  removes everything the tests save, so each test starts from nothing an earlier test or
    run left. Deleting the saved users also deletes their requests, friendships, chats,
    messages and notifications (ON DELETE CASCADE)
 */
private const val CLEANUP_SQL = """
DELETE FROM users WHERE google_id LIKE 'e2e-friend-%';
"""

/*  the users each test starts with, found again by their Google ids, which no real account
    has: Sasha, nobody to User A, for Search Users. Riley, nobody to User A, for Send Friend
    Request. Dana and Avery, who each sent User A a friend request, for Send Friend Request 3a,
    Decline and Accept. Charlie, User A's friend, with a chat holding one message from each of
    them, for Send, View, Remove and Receive. A friend chat's pair is saved lowest user id first, as
    the app saves it
 */
private const val SEED_SQL = """
INSERT INTO users (google_id, email, first_name, last_name, birth_year) VALUES
    ('e2e-friend-sasha', 'e2e-friend-sasha@example.com', 'Sasha', 'Seeker', 1995),
    ('e2e-friend-riley', 'e2e-friend-riley@example.com', 'Riley', 'Recipient', 1995),
    ('e2e-friend-dana', 'e2e-friend-dana@example.com', 'Dana', 'Asker', 1995),
    ('e2e-friend-avery', 'e2e-friend-avery@example.com', 'Avery', 'Asker', 1995),
    ('e2e-friend-charlie', 'e2e-friend-charlie@example.com', 'Charlie', 'Chatter', 1995);
SET @dana = (SELECT user_id FROM users WHERE google_id = 'e2e-friend-dana');
SET @avery = (SELECT user_id FROM users WHERE google_id = 'e2e-friend-avery');
SET @charlie = (SELECT user_id FROM users WHERE google_id = 'e2e-friend-charlie');
INSERT INTO friend_requests (sender_id, receiver_id) VALUES (@dana, @a), (@avery, @a);
INSERT INTO friendships (user_id, friend_id) VALUES (@a, @charlie), (@charlie, @a);
INSERT INTO chats (user_low_id, user_high_id) VALUES (LEAST(@a, @charlie), GREATEST(@a, @charlie));
SET @charlie_chat = LAST_INSERT_ID();
INSERT INTO chat_messages (chat_id, sender_id, text) VALUES
    (@charlie_chat, @charlie, 'E2E hi from Charlie'),
    (@charlie_chat, @a, 'E2E hi back');
"""

/*  E2E tests for the Friend feature (Requirements and Design, use cases 4 to 12).
    User A is the account signed in on this emulator and is tested automatically.

    Before the tests:
      - User A is signed in and the app shows its main screen, using the local backend.
      - scripts/run-e2e-user-b runs in a second terminal. It runs the SQL below and makes the
        token test9 sends a live message with.

    Every test starts from the same saved users (SEED_SQL), saved straight to the database
    before it and removed after it (CLEANUP_SQL), so the tests don't depend on each other or
    on an earlier run. No manual tester is needed: the other users are the saved test users,
    and the one that has to act live, Charlie Chatter in test9, is driven by the test through
    the server's chat WebSocket, as Charlie's own phone would
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class FriendSystemTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    // runs shell commands on the emulator, outside the app
    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    // User A's user_id, the @a of the SQL
    private val userAId: Int by lazy { SignedInUser.userId() }

    companion object {
        // set once the helper didn't answer, kept for the rest of the run since JUnit makes a new instance per test
        private var helperMissing = false
    }

    @Before
    fun saveTestUsers() {
        requireLocalBackend()
        runSql(CLEANUP_SQL + SEED_SQL)
    }

    /*  the helper saves the test data in the local MySQL container, so the app must use the local
        backend too. The local backend is plain HTTP on port 3000 (no Caddy), the deployed one is
        HTTPS, so an https:// address means the app would never see the saved data
     */
    private fun usesLocalBackend(): Boolean = Uri.parse(BuildConfig.API_BASE_URL).scheme == "http"

    private fun requireLocalBackend() {
        if (!usesLocalBackend()) {
            throw AssertionError(
                "The Friend System tests need the local backend, but the app uses " +
                    "\"${BuildConfig.API_BASE_URL}\". Set API_BASE_URL=http://10.0.2.2:3000 in " +
                    "frontend/local.properties and run the tests again"
            )
        }
    }

    // a test that fails while offline must not leave the emulator without a network
    @After
    fun removeTestUsers() {
        setNetwork(on = true)
        // nothing was saved if the app doesn't use the local backend, see requireLocalBackend
        if (usesLocalBackend()) {
            runSql(CLEANUP_SQL)
        }
    }

    // Use case 4: Search Users, its main success scenario and failure scenario 3a
    @Test
    fun test1SearchUsers() {
        // 1. User selects "Friends" in the navigation bar
        openFriends()

        // 2. System displays the Friends screen with a search field and the user's friends
        composeRule.onNode(hasText("Friends") and !hasClickAction()).assertIsDisplayed()
        searchField().assert(hasText("Search by name"))
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()

        // 3. User types a name in the search field
        searchField().performTextInput(SEARCHED_NAME)

        // 4. System displays the matching users, best match first
        waitForPersonCard(SEARCHED_NAME)
        composeRule.onAllNodesWithTag(PERSON_CARD_TAG)[0].assert(hasAnyDescendant(hasText(SEARCHED_NAME)))

        // 3a. No user matches the name
        searchField().performTextClearance()
        searchField().performTextInput(UNKNOWN_NAME)

        // 3a1. System displays a message saying nobody was found
        waitForText("No one found with that name.")
        composeRule.onAllNodesWithTag(PERSON_CARD_TAG).assertCountEquals(0)

        // 5. User clears the search
        composeRule.onNodeWithContentDescription("Clear search").performClick()

        // 6. System shows the user's friends again
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()
        composeRule.onAllNodes(personCard(SEARCHED_NAME)).assertCountEquals(0)
    }

    /*  Use case 5: Send Friend Request, its main success scenario. The notification to the
        other user isn't checked here, Riley Recipient has no phone
     */
    @Test
    fun test2SendFriendRequest() {
        // 1. User selects "Friends" in the navigation bar
        openFriends()

        // 2. User searches for the person by name
        search(RECIPIENT_NAME)

        // 3. System shows the person with a button to add them
        composeRule.onNode(addButton(RECIPIENT_NAME)).assertIsDisplayed()

        // 4. User selects "Add"
        composeRule.onNode(addButton(RECIPIENT_NAME)).performClick()

        // 5. System sends the request, shows it as sent, and notifies the other user
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) { cardShows(RECIPIENT_NAME, "Request Sent") }
        composeRule.onAllNodes(addButton(RECIPIENT_NAME)).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Clear search").performClick()
        search(RECIPIENT_NAME)
        composeRule.onNode(personCard(RECIPIENT_NAME) and hasAnyDescendant(hasText("Request Sent"))).assertIsDisplayed()
    }

    // Use case 5: Send Friend Request, failure scenario 3a, with Dana Asker's saved request
    @Test
    fun test3SendFriendRequestAlreadyReceived() {
        // 1. User selects "Friends"   2. User searches for the person by name
        openFriends()
        search(DECLINED_ASKER_NAME)

        // 3a. The other person already sent the user a request
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) { cardShows(DECLINED_ASKER_NAME, "Sent you a request") }

        // 3a1. System shows that the person already sent a request instead of the "Add" button,
        //      and lets the user answer it
        composeRule.onAllNodes(addButton(DECLINED_ASKER_NAME)).assertCountEquals(0)
        composeRule.onNode(hasText("Sent you a request") and hasAnyAncestor(personCard(DECLINED_ASKER_NAME))).performClick()
        composeRule.onNodeWithText("Friend Requests").assertIsDisplayed()
        waitForRequestCard(DECLINED_ASKER_NAME)
        composeRule.onNode(requestButton(DECLINED_ASKER_NAME, "Accept")).assertIsDisplayed()
        composeRule.onNode(requestButton(DECLINED_ASKER_NAME, "Decline")).assertIsDisplayed()
    }

    // Use case 7: Decline Friend Request, with Dana Asker's saved request
    @Test
    fun test4DeclineFriendRequest() {
        // 1. User opens their friend requests
        openFriendRequests()

        // 2. System lists the requests waiting for an answer, each with Accept and Decline
        composeRule.onNodeWithText("Friend Requests").assertIsDisplayed()
        waitForRequestCard(DECLINED_ASKER_NAME)
        composeRule.onNode(requestButton(DECLINED_ASKER_NAME, "Accept")).assertIsDisplayed()
        composeRule.onNode(requestButton(DECLINED_ASKER_NAME, "Decline")).assertIsDisplayed()

        // 3. User selects "Decline"
        composeRule.onNode(requestButton(DECLINED_ASKER_NAME, "Decline")).performClick()

        // 4. System removes the request, and the two users don't become friends
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(requestCard(DECLINED_ASKER_NAME)).fetchSemanticsNodes().isEmpty()
        }
        openFriends()
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()
        composeRule.onAllNodes(personCard(DECLINED_ASKER_NAME)).assertCountEquals(0)
        search(DECLINED_ASKER_NAME)
        composeRule.onNode(addButton(DECLINED_ASKER_NAME)).assertIsDisplayed()
    }

    /*  Use case 6: Accept Friend Request, with Avery Asker's saved request. The notification to
        the other user isn't checked here, Avery Asker has no phone
     */
    @Test
    fun test5AcceptFriendRequest() {
        // 1. The other person sends the user a friend request (saved before the test)
        // 2. User opens their friend requests
        openFriendRequests()

        // 3. System lists the requests waiting for an answer, each with Accept and Decline
        composeRule.onNodeWithText("Friend Requests").assertIsDisplayed()
        waitForRequestCard(ACCEPTED_ASKER_NAME)
        composeRule.onNode(requestButton(ACCEPTED_ASKER_NAME, "Decline")).assertIsDisplayed()

        // 4. User selects "Accept"
        composeRule.onNode(requestButton(ACCEPTED_ASKER_NAME, "Accept")).performClick()

        // 5. System removes the request, makes the two users friends, and notifies the other user
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(requestCard(ACCEPTED_ASKER_NAME)).fetchSemanticsNodes().isEmpty()
        }
        openFriends()
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()
        waitForPersonCard(ACCEPTED_ASKER_NAME)
    }

    // Use case 9: Send Friend Message (formal UC1, with failure scenarios 5a and 6a), with Charlie Chatter
    @Test
    fun test6SendFriendMessage() {
        // unique per run, so the message can't be mistaken for one from an earlier run
        val runId = System.currentTimeMillis() / 1000
        val helloText = "E2E hello $runId"
        val offlineText = "E2E offline $runId"

        // 1. User selects "Friends"
        openFriends()

        // 2. System displays the list of the user's friends
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()
        waitForPersonCard(FRIEND_NAME)

        // 3. User selects a friend
        composeRule.onNode(personCard(FRIEND_NAME)).performClick()

        // 4. System opens the chat with that friend
        waitForChat(FRIEND_NAME)
        messageField().assert(hasText("Message"))
        sendButton().assertIsDisplayed()

        // 5a. User clicked "Send" without typing a message
        sendButton().assertIsNotEnabled()
        messageField().performTextInput("   ")
        sendButton().assertIsNotEnabled()

        // 5a1. System does not send anything and keeps the chat open
        composeRule.onNode(chatTitle(FRIEND_NAME)).assertIsDisplayed()

        // 5. User types a message and clicks "Send"
        messageField().performTextClearance()
        messageField().performTextInput(helloText)
        sendButton().assertIsEnabled()
        sendButton().performClick()

        // 6. System sends the message to the friend
        messageField().assert(hasText("Message"))
        waitForSentMessage(helloText)

        // 6a. The message could not be sent (e.g. no internet connection)
        setNetwork(on = false)
        composeRule.waitUntil(RECONNECT_TIMEOUT_MILLIS) { chatIsOffline() }
        messageField().performTextInput(offlineText)
        sendButton().performClick()

        // 6a1. System displays a message saying the message could not be sent and lets the user try again
        waitForText(NOT_SENT_TEXT)
        setNetwork(on = true)
        waitForNetwork()
        composeRule.waitUntil(RECONNECT_TIMEOUT_MILLIS) { !chatIsOffline() }
        composeRule.onNodeWithText(NOT_SENT_TEXT).performClick()
        waitForSentMessage(offlineText)
        composeRule.onAllNodes(hasText(NOT_SENT_TEXT)).assertCountEquals(0)
    }

    // Use case 10: View Friend Messages, with the two saved messages in the chat with Charlie Chatter
    @Test
    fun test7ViewFriendMessages() {
        // 1. User opens the chat with a friend
        openFriends()
        waitForPersonCard(FRIEND_NAME)
        composeRule.onNode(personCard(FRIEND_NAME)).performClick()

        // 2. System shows the earlier messages, oldest at the top and newest at the bottom,
        //    each with who sent it
        waitForText(FRIEND_MESSAGE, MESSAGE_TIMEOUT_MILLIS)
        waitForText(OWN_MESSAGE, MESSAGE_TIMEOUT_MILLIS)
        composeRule.onAllNodes(senderName(FRIEND_NAME)).fetchSemanticsNodes().let { senders ->
            if (senders.isEmpty()) throw AssertionError("Charlie Chatter's message doesn't show who sent it")
        }
        if (topOf(hasText(FRIEND_MESSAGE)) >= topOf(hasText(OWN_MESSAGE))) {
            throw AssertionError("\"$FRIEND_MESSAGE\" isn't above \"$OWN_MESSAGE\"")
        }
    }

    // Use case 12: Remove Friend, with Charlie Chatter
    @Test
    fun test8RemoveFriend() {
        // 1. User opens a friend's options on the Friends screen and selects "Remove friend"
        openFriends()
        waitForPersonCard(FRIEND_NAME)
        composeRule.onNodeWithContentDescription("More options for $FRIEND_NAME").performClick()
        composeRule.onNodeWithText("Remove friend").performClick()

        // 2. System asks the user to confirm   3. User confirms
        composeRule.onNodeWithText("Remove $FRIEND_NAME?").assertIsDisplayed()
        composeRule.onNode(hasText("Remove") and hasClickAction()).performClick()

        // 4. System ends the friendship and removes the friend from the list
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(personCard(FRIEND_NAME)).fetchSemanticsNodes().isEmpty()
        }
        search(FRIEND_NAME)
        composeRule.onNode(addButton(FRIEND_NAME)).assertIsDisplayed()
    }

    /*  Use case 11: Receive Friend Message, a message arriving live while the user has the
        chat open. Charlie Chatter sends it through the server's chat WebSocket, as Charlie's
        phone would, since a message saved straight to the database never reaches an open chat
     */
    @Test
    fun test9ReceiveFriendMessage() {
        // unique per run, so the message can't be mistaken for one from an earlier run
        val liveText = "E2E live from Charlie ${System.currentTimeMillis() / 1000}"
        val chatId = SignedInUser.friendChatId(FRIEND_NAME)

        // the user opens the chat with their friend and keeps it open
        openFriends()
        waitForPersonCard(FRIEND_NAME)
        composeRule.onNode(personCard(FRIEND_NAME)).performClick()
        waitForChat(FRIEND_NAME)
        waitForText(OWN_MESSAGE, MESSAGE_TIMEOUT_MILLIS)
        composeRule.waitUntil(RECONNECT_TIMEOUT_MILLIS) { !chatIsOffline() }

        // 1. The friend sends the user a message
        sendAs(FRIEND_GOOGLE_ID, chatId, liveText)

        // 2. System shows the new message right away, below the earlier ones, from that friend
        waitForText(liveText, MESSAGE_TIMEOUT_MILLIS)
        if (topOf(hasText(liveText)) <= topOf(hasText(OWN_MESSAGE))) {
            throw AssertionError("\"$liveText\" isn't below \"$OWN_MESSAGE\"")
        }
        composeRule.onAllNodes(senderName(FRIEND_NAME)).assertCountEquals(2)
        composeRule.onNode(chatTitle(FRIEND_NAME)).assertIsDisplayed()
    }

    // has scripts/run-e2e-user-b run the SQL, after setting @a to User A
    private fun runSql(sql: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.filesDir, SQL_FILE_NAME).writeText("SET @a = $userAId;\n$sql")
        val answer = askHelper("RUN SQL: files/$SQL_FILE_NAME")
        if (answer != SQL_DONE) throw AssertionError("scripts/run-e2e-user-b answered \"$answer\" to the test's SQL")
    }

    /*  sends a chat message as a saved test user, through the server's chat WebSocket as that
        user's phone would, with a token scripts/run-e2e-user-b makes. Waits until the server
        has saved it and sent it to the chat
     */
    private fun sendAs(googleId: String, chatId: Int, text: String) {
        val token = askHelper("TOKEN FOR: $googleId")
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
            if (!answered.await(MESSAGE_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                throw AssertionError("The server didn't answer the message sent as $googleId")
            }
            problem?.let { throw AssertionError("Sending a message as $googleId failed: $it") }
        } finally {
            socket.close(CLOSE_NORMAL, null)
        }
    }

    /*  logs the request for scripts/run-e2e-user-b and returns its answer. Fails if the helper
        reports an error or doesn't answer in time. Once it hasn't answered, every later request
        fails straight away, so a run without the helper ends in about a minute instead of
        waiting for each test
     */
    private fun askHelper(request: String): String {
        if (helperMissing) throw AssertionError(HELPER_NOT_RUNNING)
        device.executeShellCommand("rm -f $SQL_RESULT_FILE")
        Log.i(LOG_TAG, request)

        val deadline = System.currentTimeMillis() + SQL_TIMEOUT_MILLIS
        while (true) {
            val answer = device.executeShellCommand("cat $SQL_RESULT_FILE").trim()
            if (answer == SQL_FAILED) {
                throw AssertionError("scripts/run-e2e-user-b couldn't do \"$request\", its terminal says why")
            }
            // cat prints nothing, or an error, until the helper has written its answer
            if (answer.isNotEmpty() && !answer.contains("No such file")) {
                device.executeShellCommand("rm -f $SQL_RESULT_FILE")
                return answer
            }
            if (System.currentTimeMillis() > deadline) {
                helperMissing = true
                throw AssertionError(HELPER_NOT_RUNNING)
            }
            Thread.sleep(RECHECK_MILLIS)
        }
    }

    private fun openFriends() {
        composeRule.onNode(hasText("Friends") and hasClickAction()).performClick()
        clearSearchIfAny()
    }

    private fun openFriendRequests() {
        composeRule.onNode(hasText("Notifications") and hasClickAction()).performClick()
        composeRule.onNode(hasText("Friend requests") and hasClickAction()).performClick()
    }

    // the Friends screen's search field, the only text field on it
    private fun searchField() = composeRule.onNode(hasSetTextAction())

    // clears the search, which empties the results, then searches and waits for the person's card
    private fun search(name: String) {
        searchField().performTextClearance()
        searchField().performTextInput(name)
        waitForPersonCard(name)
    }

    // whether the person's card shows the text, e.g. "Request Sent"
    private fun cardShows(name: String, text: String): Boolean =
        composeRule.onAllNodes(personCard(name) and hasAnyDescendant(hasText(text)))
            .fetchSemanticsNodes().isNotEmpty()

    // the Add button on the person's card
    private fun addButton(name: String): SemanticsMatcher =
        hasText("Add") and hasClickAction() and hasAnyAncestor(personCard(name))

    // the person's card on the Friend Requests screen
    private fun requestCard(name: String): SemanticsMatcher =
        hasTestTag(FRIEND_REQUEST_CARD_TAG) and hasAnyDescendant(hasText(name))

    // the Accept or Decline button on the person's request
    private fun requestButton(name: String, label: String): SemanticsMatcher =
        hasText(label) and hasClickAction() and hasAnyAncestor(requestCard(name))

    private fun waitForRequestCard(name: String) {
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(requestCard(name)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    // the Friends tab keeps the last search, clearing it shows the user's friends
    private fun clearSearchIfAny() {
        val clear = composeRule.onAllNodes(hasContentDescription("Clear search"))
        if (clear.fetchSemanticsNodes().isNotEmpty()) clear[0].performClick()
    }

    // a person card showing the name. A friend's card can be tapped, which merges its texts into it
    private fun personCard(name: String): SemanticsMatcher =
        hasTestTag(PERSON_CARD_TAG) and (hasText(name) or hasAnyDescendant(hasText(name)))

    // the chat's title, the friend's name without the tap to open a profile that a message's sender name has
    private fun chatTitle(name: String): SemanticsMatcher = hasText(name) and !hasClickAction()

    // the sender name on the friend's messages, which opens their profile when tapped
    private fun senderName(name: String): SemanticsMatcher = hasText(name) and hasClickAction()

    private fun waitForChat(name: String) {
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(chatTitle(name)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    // the chat's box to write in, the only text field on the chat screen
    private fun messageField() = composeRule.onNode(hasSetTextAction())

    private fun sendButton() = composeRule.onNodeWithContentDescription("Send message")

    // waits until the message is on the screen and nothing is still being sent
    private fun waitForSentMessage(text: String) {
        composeRule.waitUntil(MESSAGE_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodes(hasText("Sending...")).fetchSemanticsNodes().isEmpty()
        }
    }

    // the chat shows it lost its connection: reconnecting, or the messages couldn't load
    private fun chatIsOffline(): Boolean =
        composeRule.onAllNodes(hasText("Connecting...")).fetchSemanticsNodes().isNotEmpty() ||
            composeRule.onAllNodes(hasText("Couldn't reach the server, try again")).fetchSemanticsNodes().isNotEmpty()

    // how far down the screen the first node matching the matcher starts
    private fun topOf(matcher: SemanticsMatcher): Float =
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().first().boundsInRoot.top

    // turns the phone's Wi-Fi and mobile data on or off, outside the app
    private fun setNetwork(on: Boolean) {
        val state = if (on) "enable" else "disable"
        device.executeShellCommand("svc wifi $state")
        device.executeShellCommand("svc data $state")
    }

    // Wi-Fi takes a few seconds to reconnect once it's turned back on
    private fun waitForNetwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        composeRule.waitUntil(RECONNECT_TIMEOUT_MILLIS) {
            val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        }
    }

    private fun waitForPersonCard(name: String) {
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(personCard(name)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String, timeoutMillis: Long = SEARCH_TIMEOUT_MILLIS) {
        composeRule.waitUntil(timeoutMillis) {
            composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
        }
    }
}

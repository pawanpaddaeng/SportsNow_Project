package com.example.cpen321application.e2e

import android.net.ConnectivityManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.example.cpen321application.MainActivity
import com.example.cpen321application.testutil.GAMES_SPOT
import com.example.cpen321application.testutil.TestDataCleanup
import com.example.cpen321application.testutil.TestDataRule
import com.example.cpen321application.testutil.TestLocation
import com.example.cpen321application.testutil.TestOrganizer
import com.example.cpen321application.testutil.gameSql
import com.example.cpen321application.testutil.openTab
import com.example.cpen321application.testutil.userSql
import com.example.cpen321application.testutil.scrollTo
import com.example.cpen321application.testutil.waitForNode
import com.example.cpen321application.testutil.waitForText
import org.junit.After
import org.junit.Before
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// the games SEED_SQL saves around GAMES_SPOT, one per test
private const val JOIN_GAME = "E2E Join"
private const val CANCELLED_GAME = "E2E Join Cancelled"
private const val STARTED_GAME = "E2E Join Started"
private const val OFFLINE_GAME = "E2E Join Offline"

// how long the phone may take to reconnect after airplane mode is turned off
private const val RECONNECT_TIMEOUT_MILLIS = 30_000L

/*  removes everything the game tests save: deleting the test users (Google ids starting
    "e2e-test-") also deletes their games, with the games' players, chats, messages and join
    requests (ON DELETE CASCADE), and User A's games whose titles start with "E2E " go too
 */
private const val CLEANUP_SQL = """
DELETE FROM users WHERE google_id LIKE 'e2e-test-%';
DELETE FROM games WHERE organizer_id = @a AND title LIKE 'E2E %';
"""

// a test organizer, "Olive Organizer", with a game around GAMES_SPOT for each test, none of which User A has asked to join
private val SEED_SQL = userSql("organizer", TestOrganizer.GOOGLE_ID, "Olive", "Organizer") +
    gameSql("join", "@organizer", JOIN_GAME, "basketball", GAMES_SPOT, metresNorth = 100, daysAhead = 1) +
    gameSql("cancelled", "@organizer", CANCELLED_GAME, "basketball", GAMES_SPOT, metresNorth = 200, daysAhead = 2) +
    gameSql("started", "@organizer", STARTED_GAME, "basketball", GAMES_SPOT, metresNorth = 300, daysAhead = 3) +
    gameSql("offline", "@organizer", OFFLINE_GAME, "basketball", GAMES_SPOT, metresNorth = 400, daysAhead = 4)

/*  E2E tests for Use Case 5: Join Game (Requirements and Design, section 3.5).

    Before the tests:
      - User A is signed in and the app shows its main screen, using the local backend.
      - scripts/run-e2e-user-b runs in a second terminal, to run the SQL above and make the test
        organizer's token, which TestOrganizer uses to cancel or start a game while User A has the
        join request form open (4a and 4b).
      - Each test removes what an earlier test left (CLEANUP_SQL) and saves its games (SEED_SQL)
        before the app starts, with TestDataRule, sets the phone's location with TestLocation
        and opens its game from Discover, so the Player is viewing the details of a game they
        have not joined (the precondition). TestDataCleanup removes the games after the last test.
 */
@RunWith(AndroidJUnit4::class)
class JoinGameTest {

    // saves the test's data before the app starts
    @get:Rule(order = 0)
    val testData = TestDataRule(SEED_SQL, CLEANUP_SQL)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    companion object {
        // removes the test data once, after the last test
        @ClassRule
        @JvmField
        val testDataCleanup = TestDataCleanup(CLEANUP_SQL)
    }

    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val location = TestLocation(device)

    @Before
    fun setUp() {
        location.start()
    }

    @After
    fun tearDown() {
        setAirplaneMode(false)
        location.stop()
    }

    // main success scenario (steps 1 to 4) and failure scenario 3a
    @Test
    fun joinGame_sendsRequestAndShowsItPending() {
        openGameDetails(JOIN_GAME)

        // 1. Player selects "Request to join"
        composeRule.onNode(requestToJoinButton).performScrollTo().performClick()

        // 2. System displays the join request form with fields for skill level, how often they
        //    play (optional), and a message (optional)
        composeRule.waitForText("Request to join")
        composeRule.onNodeWithText("What is your skill level in basketball? *").assertIsDisplayed()
        composeRule.onNodeWithText("How often do you play?").assertIsDisplayed()
        composeRule.onNodeWithText("Message to organizer (optional)").performScrollTo().assertIsDisplayed()

        // 3a. Player did not select a skill level
        // 3a1. System marks the skill level as required and keeps "Send request" disabled until
        //      the Player selects it
        composeRule.onNode(sendButton).performScrollTo().assertIsNotEnabled()

        // 3. Player fills in the form and clicks "Send request"
        composeRule.onNode(chip("Intermediate")).performScrollTo().performClick()
        composeRule.onNode(chip("Monthly")).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction()).performScrollTo().performTextInput("E2E happy to play any position")
        composeRule.onNode(sendButton).performScrollTo().assertIsEnabled().performClick()

        // 4. System sends the request to the organiser and shows the request as pending
        waitForPendingCard(JOIN_GAME)
        composeRule.onNode(gameCard(JOIN_GAME)).performClick()
        composeRule.waitForNode(hasText("Request sent") and hasClickAction())
        composeRule.onNode(hasText("Request sent") and hasClickAction()).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Waiting for the organizer to respond. You will be notified when they do.")
            .performScrollTo().assertIsDisplayed()
    }

    // failure scenario 4a: the organiser cancelled the game before the request was sent
    @Test
    fun joinGame_gameCancelled_showsErrorAndSendsNothing() {
        openRequestForm(CANCELLED_GAME)

        // 4a. The organiser cancelled the game before the request was sent
        TestOrganizer.cancelGame(CANCELLED_GAME)
        composeRule.onNode(sendButton).performScrollTo().performClick()

        // 4a1. System displays "This game was cancelled" and does not send the request
        composeRule.waitForText("This game was cancelled")
        assertFormStillOpen()
    }

    // failure scenario 4b: the game started before the request was sent
    @Test
    fun joinGame_gameStarted_showsErrorAndSendsNothing() {
        openRequestForm(STARTED_GAME)

        // 4b. The game started before the request was sent
        TestOrganizer.startGame(STARTED_GAME)
        composeRule.onNode(sendButton).performScrollTo().performClick()

        // 4b1. System displays "This game has already started" and does not send the request
        composeRule.waitForText("This game has already started")
        assertFormStillOpen()
    }

    // failure scenario 4c: the phone cannot reach the server
    @Test
    fun joinGame_noConnection_showsErrorAndTryAgain() {
        openRequestForm(OFFLINE_GAME)

        // 4c. The phone cannot reach the server (no internet connection)
        setAirplaneMode(true)
        composeRule.onNode(sendButton).performScrollTo().performClick()

        // 4c1. System displays "Couldn't reach the server, try again" and lets the Player try again
        composeRule.waitForText("Couldn't reach the server, try again")
        assertFormStillOpen()

        // the Player reconnects and sends the same answers again
        setAirplaneMode(false)
        composeRule.onNode(sendButton).performScrollTo().performClick()
        waitForPendingCard(OFFLINE_GAME)
    }

    private val requestToJoinButton = hasText("Request to Join") and hasClickAction()
    private val sendButton = hasText("Send Request") and hasClickAction()

    private fun chip(label: String) = hasText(label) and hasClickAction()

    /*  a game's card on Discover, e.g. "2. E2E Join Cancelled". Matched by the end of its title
        since its rank depends on which games the other tests have cancelled, and "E2E Join" is
        the start of the other titles
     */
    private fun gameCard(title: String) = SemanticsMatcher("Discover card for $title") { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.endsWith(". $title") }
    } and hasClickAction()

    // opens the game from Discover near GAMES_SPOT, as a Player who hasn't asked to join it
    private fun openGameDetails(title: String) {
        location.moveTo(GAMES_SPOT)
        composeRule.openTab("Discover")
        composeRule.waitForText("Sorted by distance")
        composeRule.scrollTo(gameCard(title))
        composeRule.onNode(gameCard(title)).performClick()
        composeRule.waitForNode(requestToJoinButton)
        composeRule.onNode(requestToJoinButton).performScrollTo().assertIsEnabled()
    }

    /*  after a request is sent the app goes back to Discover, which reloads and marks the game
        "Request pending". The card is there from before the reload, so scroll to it, then wait
     */
    private fun waitForPendingCard(title: String) {
        composeRule.waitForNode(gameCard(title))
        composeRule.scrollTo(gameCard(title))
        val pendingCard = gameCard(title) and hasText("Request pending")
        composeRule.waitForNode(pendingCard)
        composeRule.onNode(pendingCard).assertIsDisplayed()
    }

    // opens the game's join request form and fills in the required skill level
    private fun openRequestForm(title: String) {
        openGameDetails(title)
        composeRule.onNode(requestToJoinButton).performScrollTo().performClick()
        composeRule.waitForNode(chip("Beginner"))
        composeRule.onNode(chip("Beginner")).performScrollTo().performClick()
    }

    // the form is still open with the answers kept, so nothing was sent and the Player can try again
    private fun assertFormStillOpen() {
        composeRule.onNode(sendButton).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText("Request to join").assertIsDisplayed()
    }

    /*  airplane mode cuts the phone off from the server. The command returns before the network
        has gone down or come back, so this waits until it has, or a request made straight after
        would still get through
     */
    private fun setAirplaneMode(enabled: Boolean) {
        device.executeShellCommand("cmd connectivity airplane-mode ${if (enabled) "enable" else "disable"}")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        composeRule.waitUntil(RECONNECT_TIMEOUT_MILLIS) { (connectivity.activeNetwork == null) == enabled }
    }
}

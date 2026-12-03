package com.example.cpen321application.e2e

import android.net.ConnectivityManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.example.cpen321application.MainActivity
import com.example.cpen321application.game.SPORTS
import com.example.cpen321application.testutil.BEA_GAMES_SPOT
import com.example.cpen321application.testutil.BEA_PLACE_SEARCH
import com.example.cpen321application.testutil.GAMES_SPOT
import com.example.cpen321application.testutil.LOAD_TIMEOUT_MILLIS
import com.example.cpen321application.testutil.NO_GAMES_SPOT
import com.example.cpen321application.testutil.SignedInUser
import com.example.cpen321application.testutil.TEST_GAME_PREFIX
import com.example.cpen321application.testutil.TestLocation
import com.example.cpen321application.testutil.USER_B_NAME
import com.example.cpen321application.testutil.USER_B_TIMEOUT_MILLIS
import com.example.cpen321application.testutil.UserASetupRule
import com.example.cpen321application.testutil.UserB
import com.example.cpen321application.testutil.newRunId
import com.example.cpen321application.testutil.openTab
import com.example.cpen321application.testutil.scrollTo
import com.example.cpen321application.testutil.waitAndScrollTo
import com.example.cpen321application.testutil.waitForNode
import com.example.cpen321application.testutil.waitForText
import com.example.cpen321application.testutil.waitForUserB
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

// how long the phone may take to reconnect after airplane mode is turned off
private const val RECONNECT_TIMEOUT_MILLIS = 30_000L

private const val LOCATION_OFF_MESSAGE = "Location is turned off. Turn it on in your phone's settings, then try again."
private const val NO_FIX_MESSAGE = "Couldn't find where you are yet. Wait a moment, then try again."

/*  E2E tests for the Game Discovery feature: Discover Game (formal Use Case 4), Join Game (formal
    Use Case 5), View Upcoming Games (use case 27) and Leave Game (26), in Requirements and Design
    sections 3.4 and 3.5, with the game's chat, where Send Message (5) and Receive Message (7) are
    particular to a game. User A is the account signed in on this emulator and is tested
    automatically. The tests don't change the back end directly, so they work with any back end.

      - discoverGame_locationOff and discoverGame_noGamesNearby need only User A.
      - discoverJoinChatAndLeave_withUserB runs the rest in one test, in the order they follow on
        from each other, with games organized by User B, the manual tester's "Bea Tester" account
        on another device, who does 4 steps that scripts/run-e2e-user-b shows them.

    Before the tests:
      - User A is signed in and the app shows its main screen.
      - For the User B test: User B's account "Bea Tester" exists, and scripts/run-e2e-user-b runs
        in a second terminal.
      - Before the app starts, User A's own API call creates "E2E Mine <run>", organized by User A,
        for View Upcoming Games. After each test, User A's test games are cancelled.
      - Each test sets the phone's location with TestLocation.

    Not tested: Join Game failure scenario 4b (the game started before the request was sent).
    The app doesn't let a game be created with a start time in the past, and the tests don't
    change the back end directly, so the only way to reach it is to wait out a real game's start
    time with the request form open, which can't reasonably be done in a test.
 */
@RunWith(AndroidJUnit4::class)
class GameDiscoveryTest {

    // titles no earlier run used, so an earlier run's game can't be mistaken for these
    private val runId = newRunId()
    private val myGame = "${TEST_GAME_PREFIX}Mine $runId"
    private val beaGame = "Bea Game $runId"

    // the sport User B picks for their game, the server's value, e.g. "basketball"
    private var beaSport = ""

    // creates User A's game before the app starts, so Home shows it, and cancels the test games after
    @get:Rule(order = 0)
    val userASetup = UserASetupRule(
        setup = { SignedInUser.createGame(myGame, "tennis", GAMES_SPOT, daysAhead = 1) },
        cleanup = { SignedInUser.cancelTestGames() }
    )

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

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

    // Discover Game, failure scenario 2a: location is turned off
    @Test
    fun discoverGame_locationOff_showsErrorAndTryAgain() {
        // 2a. System cannot get the Player's location (location is turned off)
        location.setLocationEnabled(false)
        composeRule.openTab("Discover")

        // 2a1. System displays an error message and lets the Player try again or choose a
        //      place on the map
        composeRule.waitForText(LOCATION_OFF_MESSAGE)
        composeRule.onNode(hasText("Try again") and hasClickAction()).assertIsDisplayed()
        composeRule.onNodeWithText("Choose a location").assertIsDisplayed()
        composeRule.onNodeWithText("Change").assertIsDisplayed()
    }

    // Discover Game, failure scenario 3a: no games are found nearby
    @Test
    fun discoverGame_noGamesNearby_showsMessage() {
        // 3a. No games are found nearby
        location.moveTo(NO_GAMES_SPOT)
        composeRule.openTab("Discover")

        // 3a1. System displays a message saying no nearby games were found
        composeRule.waitForText("No games nearby right now. Check back later or organize your own game.")
        assertNoLocationError()
    }

    /*  User B organizes a game, User A discovers it, then: Join Game with 3a and 4c, View
        Upcoming Games once User B approves, the game's chat, Leave Game, and Join Game 4a when
        User B cancels the game. User B picks any sport, so the test reads it from the game
     */
    @Test
    fun discoverJoinChatAndLeave_withUserB() {
        val userA = SignedInUser.fullName()

        UserB.ask(
            "B4",
            "Create a game (Home > Organize a new game) named \"$beaGame\", with any sport and a start " +
                "tomorrow or later. For the location, click Choose a location, search for " +
                "\"$BEA_PLACE_SEARCH\", pick it from the suggestions and click Confirm Location. Then Create Game"
        )
        waitForUserB("create \"$beaGame\" at $BEA_PLACE_SEARCH") {
            SignedInUser.discoverGame(beaGame, BEA_GAMES_SPOT) != null
        }
        val beaGameJson = SignedInUser.discoverGame(beaGame, BEA_GAMES_SPOT)!!
        val beaGameId = beaGameJson.getInt("game_id")
        beaSport = beaGameJson.getString("sport")

        discoverGame()
        joinGame()

        UserB.ask("B5", "Open \"$beaGame\" (Home, under Organized Games), open its join requests and click Approve on $userA's request")
        waitForUserB("approve $userA's request to join \"$beaGame\"") {
            SignedInUser.joinedGames().any { it.getInt("game_id") == beaGameId }
        }
        viewUpcomingGames()
        gameChat()
        leaveGame()
        joinGameCancelled(beaGameId)
    }

    // Discover Game (formal Use Case 4): main success scenario (steps 1 to 5) and failure scenario 5a
    private fun discoverGame() {
        // 1. Player selects the compass in the navigation bar
        location.moveTo(BEA_GAMES_SPOT)
        composeRule.openTab("Discover")
        composeRule.onNode(hasText("Discover") and !hasClickAction()).assertIsDisplayed()

        // 2. System gets the Player's location from the phone
        composeRule.waitForNode(gameCard(beaGame))
        composeRule.onNodeWithText("Your location").assertIsDisplayed()
        assertNoLocationError()

        // 3. System displays the nearby games sorted by distance with their information,
        //    and a selector bar at the top with various sports
        composeRule.onNodeWithText("Sorted by distance").assertIsDisplayed()
        assertGameListed(beaGame)
        composeRule.onNode(sportChip("All")).assertIsSelected()
        SPORTS.forEach { (label, _) ->
            scrollToSportChip(label)
            composeRule.onNode(sportChip(label)).assertIsNotSelected()
        }

        // 4. Player selects a sport in the selector bar, the one of User B's game
        val beaSportLabel = sportLabel(beaSport)
        clickSportChip(beaSportLabel)

        // 5. System updates the list to show only the games of the selected sport
        composeRule.onNode(sportChip(beaSportLabel)).assertIsSelected()
        assertGameListed(beaGame)

        // 5a. No nearby games are found for the selected sport: one no game near UBC has, other
        //     users' games included
        val sportsNearby = SignedInUser.discoverGames(BEA_GAMES_SPOT).map { it.getString("sport") }.toSet()
        val emptySport = SPORTS.firstOrNull { (_, value) -> value !in sportsNearby }
            ?: throw AssertionError("Every sport has a game near $BEA_PLACE_SEARCH, so failure scenario 5a can't be shown")
        clickSportChip(emptySport.first)

        // 5a1. System displays a message saying no games were found of the selected sport, and
        //      the list no longer has User B's game, which is another sport
        composeRule.waitForText("No ${emptySport.first.lowercase(Locale.getDefault())} games nearby. Try another sport.")
        assertTrue("$beaGame should not be listed", nodeCount(gameCard(beaGame)) == 0)
        clickSportChip("All")
    }

    // Join Game (formal Use Case 5): main success scenario with failure scenarios 3a and 4c, on User B's game
    private fun joinGame() {
        openGameDetails(beaGame)

        // 1. Player selects "Request to join"
        composeRule.onNode(requestToJoinButton).performScrollTo().performClick()

        // 2. System displays the join request form with fields for skill level, how often they
        //    play (optional), and a message (optional)
        composeRule.waitForText("Request to join")
        composeRule.onNodeWithText("What is your skill level in $beaSport? *").assertIsDisplayed()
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

        // 4c. The phone cannot reach the server (no internet connection)
        setAirplaneMode(true)
        composeRule.onNode(sendButton).performScrollTo().assertIsEnabled().performClick()

        // 4c1. System displays "Couldn't reach the server, try again" and lets the Player try again
        composeRule.waitForText("Couldn't reach the server, try again")
        assertFormStillOpen()
        setAirplaneMode(false)
        composeRule.onNode(sendButton).performScrollTo().performClick()

        // 4. System sends the request to the organiser and shows the request as pending
        waitForPendingCard(beaGame)
        composeRule.onNode(gameCard(beaGame)).performClick()
        composeRule.waitForNode(hasText("Request sent") and hasClickAction())
        composeRule.onNode(hasText("Request sent") and hasClickAction()).performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Waiting for the organizer to respond. You will be notified when they do.")
            .performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
    }

    // View Upcoming Games: the user sees the games they organise and the games they joined
    private fun viewUpcomingGames() {
        // the user opens the Home screen, which loads again
        composeRule.openTab("Home")

        // the system lists the games the user joined
        composeRule.waitAndScrollTo(homeCard(beaGame))
        composeRule.onNodeWithText("Joined Games").assertIsDisplayed()
        assertHomeCard(beaGame)

        // and the games the user organises
        assertHomeCard(myGame, players = "1/10")

        // each game is in its own section: collapsing Joined Games hides only the joined games
        toggleSection("Collapse Joined Games")
        composeRule.onNode(homeCard(beaGame)).assertDoesNotExist()
        assertHomeCard(myGame, players = "1/10")
        toggleSection("Expand Joined Games")

        // and collapsing Organized Games hides only the organised games
        toggleSection("Collapse Organized Games")
        composeRule.onNode(homeCard(myGame)).assertDoesNotExist()
        assertHomeCard(beaGame)
        toggleSection("Expand Organized Games")

        // the user selects a game and the system opens its details
        composeRule.scrollTo(homeCard(myGame))
        composeRule.onNode(homeCard(myGame)).performClick()
        composeRule.waitForText("Organized by you")
        composeRule.onNodeWithText(myGame).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
    }

    /*  Send Message and Receive Message in the chat of the game User A joined: User A sends a
        message, and User B's message shows live in User A's open chat
     */
    private fun gameChat() {
        val text = "E2E hello $runId"

        // the player opens the chat of a game they joined, its card may be off the screen above
        composeRule.waitAndScrollTo(homeCard(beaGame))
        composeRule.onNode(homeCard(beaGame)).performClick()
        val openChat = hasText("Open Chat") and hasClickAction()
        composeRule.waitForNode(openChat)
        composeRule.onNode(openChat).performScrollTo().performClick()
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) { nodeCount(hasText("Connecting...")) == 0 }

        // Send Message: the player types a message and sends it, the system shows it and empties the box
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
        composeRule.onNodeWithContentDescription("Send message").assertIsEnabled().performClick()
        composeRule.waitForText(text)
        composeRule.onNodeWithContentDescription("Send message").assertIsNotEnabled()

        // Receive Message: another player of the game sends a message while the player has the chat open
        UserB.ask("B6", "Open \"$beaGame\" (Home), click Open Chat and send any message")

        // the system shows it below the player's message, from that player, without the player doing anything
        val bMessage = hasText(USER_B_NAME) and hasClickAction()
        composeRule.waitUntil(USER_B_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(bMessage).fetchSemanticsNodes().any { it.boundsInRoot.top > top(text) }
        }
        composeRule.onNodeWithContentDescription("Back").performClick()
    }

    // Leave Game: a player who joined the game withdraws from it before it starts, from its details
    private fun leaveGame() {
        // the player selects "Leave Game" and the system asks them to confirm
        clickLeaveGame()
        composeRule.onNodeWithText("Leave this game?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "You'll give up your spot in $beaGame and the organizer will be notified. " +
                "To play again you'll need to send a new join request."
        ).assertIsDisplayed()

        // choosing "Stay" keeps the player in the game
        composeRule.onNode(hasText("Stay") and hasAnyAncestor(isDialog())).performClick()
        composeRule.onNode(hasText("Leave this game?")).assertDoesNotExist()
        composeRule.onNode(leaveButton).performScrollTo().assertIsDisplayed()

        // the player confirms leaving
        clickLeaveGame()
        composeRule.onNode(leaveButton and hasAnyAncestor(isDialog())).performClick()

        // the system removes them from the game and goes back to Home, where it's no longer listed
        composeRule.waitForText("Joined Games")
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) { nodeCount(homeCard(beaGame)) == 0 }
    }

    /*  Join Game, failure scenario 4a: User B cancels their game while User A, who left it, has
        the request form open to ask to join again
     */
    private fun joinGameCancelled(gameId: Int) {
        openRequestForm(beaGame)

        // 4a. The organiser cancelled the game before the request was sent
        UserB.ask("B7", "Cancel \"$beaGame\" now: open it from Home, click Cancel Game and confirm")
        waitForUserB("cancel \"$beaGame\"") { SignedInUser.game(gameId).getString("status") == "cancelled" }
        composeRule.onNode(sendButton).performScrollTo().performClick()

        // 4a1. System displays "This game was cancelled" and does not send the request
        composeRule.waitForText("This game was cancelled")
        assertFormStillOpen()
    }

    private val requestToJoinButton = hasText("Request to Join") and hasClickAction()
    private val sendButton = hasText("Send Request") and hasClickAction()
    private val leaveButton = hasText("Leave Game") and hasClickAction()

    private fun chip(label: String) = hasText(label) and hasClickAction()

    // a sport chip in Discover's selector bar, e.g. "Basketball"
    private fun sportChip(label: String) =
        hasText(label) and hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)

    /*  the selector bar scrolls sideways and only builds the chips on the screen, so this scrolls
        it until the chip is there. The bar is the scrolling list whose children are the chips
     */
    private fun scrollToSportChip(label: String) {
        val chipItem = hasClickAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
        composeRule.onNode(hasScrollToNodeAction() and hasAnyChild(chipItem)).performScrollToNode(sportChip(label))
    }

    private fun clickSportChip(label: String) {
        scrollToSportChip(label)
        composeRule.onNode(sportChip(label)).performClick()
    }

    // the chip label of a sport the server sends, e.g. "Basketball" for "basketball"
    private fun sportLabel(sport: String): String =
        SPORTS.firstOrNull { it.second == sport }?.first ?: throw AssertionError("Unknown sport $sport")

    /*  a game's card on Discover, e.g. "2. E2E Bea Game 143052". Matched by the end of its text,
        since its rank depends on what other games are nearby
     */
    private fun gameCard(title: String) = SemanticsMatcher("Discover card for $title") { node ->
        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.endsWith(". $title") }
    } and hasClickAction()

    // a game's card on Home. It's clickable, so its texts are merged into one node
    private fun homeCard(title: String) = hasText(title) and hasClickAction()

    private fun assertGameListed(title: String) {
        composeRule.scrollTo(gameCard(title))
        composeRule.onNode(gameCard(title)).assertIsDisplayed()
    }

    // the game's card is on Home, showing how many players it has when players is given
    private fun assertHomeCard(title: String, players: String? = null) {
        val card = if (players == null) homeCard(title) else homeCard(title) and hasText(players)
        composeRule.scrollTo(card)
        composeRule.onNode(card).assertIsDisplayed()
    }

    /*  clicks a Home section's header, e.g. "Collapse Joined Games". Home's list only builds what
        is on the screen, so it scrolls to the header first
     */
    private fun toggleSection(description: String) {
        val header = hasContentDescription(description) and hasClickAction()
        composeRule.scrollTo(header)
        composeRule.onNode(header).performClick()
    }

    private fun assertNoLocationError() {
        composeRule.onNode(hasText(LOCATION_OFF_MESSAGE)).assertDoesNotExist()
        composeRule.onNode(hasText(NO_FIX_MESSAGE)).assertDoesNotExist()
    }

    // opens the game from Discover near User B's games, as a Player who hasn't asked to join it
    private fun openGameDetails(title: String) {
        location.moveTo(BEA_GAMES_SPOT)
        composeRule.openTab("Discover")
        composeRule.waitForNode(gameCard(title))
        composeRule.scrollTo(gameCard(title))
        composeRule.onNode(gameCard(title)).performClick()
        composeRule.waitForNode(requestToJoinButton)
        composeRule.onNode(requestToJoinButton).performScrollTo().assertIsEnabled()
    }

    // opens the game's join request form and fills in the required skill level
    private fun openRequestForm(title: String) {
        openGameDetails(title)
        composeRule.onNode(requestToJoinButton).performScrollTo().performClick()
        composeRule.waitForNode(chip("Beginner"))
        composeRule.onNode(chip("Beginner")).performScrollTo().performClick()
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

    // the form is still open with the answers kept, so nothing was sent and the Player can try again
    private fun assertFormStillOpen() {
        composeRule.onNode(sendButton).performScrollTo().assertIsEnabled()
        composeRule.onNodeWithText("Request to join").assertIsDisplayed()
    }

    // the "Leave Game" button at the bottom of Game Details, scrolled into view
    private fun clickLeaveGame() {
        val button = leaveButton and !hasAnyAncestor(isDialog())
        composeRule.waitForNode(button)
        composeRule.onNode(button).performScrollTo().performClick()
    }

    private fun nodeCount(matcher: SemanticsMatcher): Int = composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    // how far down the screen a text is
    private fun top(text: String): Float = composeRule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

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

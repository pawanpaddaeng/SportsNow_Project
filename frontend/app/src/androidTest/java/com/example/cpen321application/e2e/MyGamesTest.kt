package com.example.cpen321application.e2e

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cpen321application.MainActivity
import com.example.cpen321application.testutil.GAMES_SPOT
import com.example.cpen321application.testutil.LOAD_TIMEOUT_MILLIS
import com.example.cpen321application.testutil.TestDataCleanup
import com.example.cpen321application.testutil.TestDataRule
import com.example.cpen321application.testutil.gameSql
import com.example.cpen321application.testutil.openTab
import com.example.cpen321application.testutil.scrollTo
import com.example.cpen321application.testutil.userSql
import com.example.cpen321application.testutil.waitForNode
import com.example.cpen321application.testutil.waitForText
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// the games SEED_SQL saves for User A
private const val ORGANIZED_GAME = "E2E Organized"
private const val CHAT_GAME = "E2E Chat"
private const val LEAVE_GAME = "E2E Leave"

/*  removes everything the game tests save: deleting the test users (Google ids starting
    "e2e-test-") also deletes their games, with the games' players, chats, messages and join
    requests (ON DELETE CASCADE), and User A's games whose titles start with "E2E " go too
 */
private const val CLEANUP_SQL = """
DELETE FROM users WHERE google_id LIKE 'e2e-test-%';
DELETE FROM games WHERE organizer_id = @a AND title LIKE 'E2E %';
"""

/*  "E2E Organized", organized by User A, and "E2E Leave" and "E2E Chat", organized by a test
    organizer and already joined by User A. Each starts on a different day, so Home always
    lists them in the same order
 */
private val SEED_SQL = userSql("organizer", "e2e-test-organizer", "Olive", "Organizer") +
    gameSql("leave", "@organizer", LEAVE_GAME, "soccer", GAMES_SPOT, metresNorth = 500, daysAhead = 1) +
    "INSERT INTO game_players (game_id, user_id) VALUES (@leave, @a);\n" +
    gameSql("chat", "@organizer", CHAT_GAME, "volleyball", GAMES_SPOT, metresNorth = 600, daysAhead = 2) +
    "INSERT INTO game_players (game_id, user_id) VALUES (@chat, @a);\n" +
    gameSql("organized", "@a", ORGANIZED_GAME, "tennis", GAMES_SPOT, metresNorth = 700, daysAhead = 3)

/*  E2E tests for View Upcoming Games (use case 27) and Leave Game (use case 26) in
    Requirements and Design, section 3.4. Both start on the Home screen.

    Before the tests:
      - User A is signed in and the app shows its main screen, using the local backend.
      - scripts/run-e2e-user-b runs in a second terminal, to run the SQL above.
      - Each test removes what an earlier test left (CLEANUP_SQL) and saves its games (SEED_SQL)
        before the app starts, with TestDataRule, and TestDataCleanup removes them after the
        last test.
 */
@RunWith(AndroidJUnit4::class)
class MyGamesTest {

    // saves the test's data before the app starts, so Home shows it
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

    /*  View Upcoming Games: the user sees the games they organise and the games they joined.
        Then, from the same Home screen, Leave Game: a player who joined a game withdraws from
        it before it starts
     */
    @Test
    fun myGames_viewUpcomingGamesThenLeaveOne() {
        // View Upcoming Games
        // the user opens the Home screen
        composeRule.openTab("Home")

        // the system lists the games the user joined
        composeRule.waitForNode(homeCard(CHAT_GAME))
        composeRule.onNodeWithText("Joined Games").assertIsDisplayed()
        assertHomeCard(CHAT_GAME)

        // and the games the user organises
        assertHomeCard(ORGANIZED_GAME, players = "1/10")

        // each game is in its own section: collapsing Joined Games hides only the joined games
        composeRule.onNodeWithContentDescription("Collapse Joined Games").performClick()
        composeRule.onNode(homeCard(CHAT_GAME)).assertDoesNotExist()
        assertHomeCard(ORGANIZED_GAME, players = "1/10")
        composeRule.onNodeWithContentDescription("Expand Joined Games").performClick()

        // and collapsing Organized Games hides only the organised games
        composeRule.scrollTo(hasText("Organized Games"))
        composeRule.onNodeWithContentDescription("Collapse Organized Games").performClick()
        composeRule.onNode(homeCard(ORGANIZED_GAME)).assertDoesNotExist()
        assertHomeCard(CHAT_GAME)
        composeRule.onNodeWithContentDescription("Expand Organized Games").performClick()

        // the user selects a game and the system opens its details
        composeRule.scrollTo(homeCard(ORGANIZED_GAME))
        composeRule.onNode(homeCard(ORGANIZED_GAME)).performClick()
        composeRule.waitForText("Organized by you")
        composeRule.onNodeWithText(ORGANIZED_GAME).assertIsDisplayed()

        // Leave Game
        // the player goes back to Home and opens the game they joined
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForNode(homeCard(LEAVE_GAME))
        composeRule.scrollTo(homeCard(LEAVE_GAME))
        composeRule.onNode(homeCard(LEAVE_GAME)).performClick()

        // the player selects "Leave Game" and the system asks them to confirm
        clickLeaveGame()
        composeRule.onNodeWithText("Leave this game?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "You'll give up your spot in $LEAVE_GAME and the organizer will be notified. " +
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
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(homeCard(LEAVE_GAME)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForNode(homeCard(CHAT_GAME))
    }

    private val leaveButton = hasText("Leave Game") and hasClickAction()

    // a game's card on Home. It's clickable, so its texts are merged into one node
    private fun homeCard(title: String) = hasText(title) and hasClickAction()

    // the game's card is on Home, showing how many players it has when players is given
    private fun assertHomeCard(title: String, players: String? = null) {
        val card = if (players == null) homeCard(title) else homeCard(title) and hasText(players)
        composeRule.scrollTo(card)
        composeRule.onNode(card).assertIsDisplayed()
    }

    // the "Leave Game" button at the bottom of Game Details, scrolled into view
    private fun clickLeaveGame() {
        val button = leaveButton and !hasAnyAncestor(isDialog())
        composeRule.waitForNode(button)
        composeRule.onNode(button).performScrollTo().performClick()
    }
}

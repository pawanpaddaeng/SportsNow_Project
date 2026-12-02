package com.example.cpen321application.e2e

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cpen321application.MainActivity
import com.example.cpen321application.testutil.GAMES_SPOT
import com.example.cpen321application.testutil.LOAD_TIMEOUT_MILLIS
import com.example.cpen321application.testutil.TestDataCleanup
import com.example.cpen321application.testutil.TestDataRule
import com.example.cpen321application.testutil.TestOrganizer
import com.example.cpen321application.testutil.gameSql
import com.example.cpen321application.testutil.openTab
import com.example.cpen321application.testutil.scrollTo
import com.example.cpen321application.testutil.userSql
import com.example.cpen321application.testutil.waitForNode
import com.example.cpen321application.testutil.waitForText
import org.junit.Assert.assertTrue
import org.junit.ClassRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// the game SEED_SQL saves with User A as a player, and its chat
private const val CHAT_GAME = "E2E Chat"
private const val ORGANIZER_NAME = "Olive Organizer"
private const val OLDER_MESSAGE = "E2E hello from the organizer"
private const val NEWER_MESSAGE = "E2E bring a ball please"

/*  removes everything the game tests save: deleting the test users (Google ids starting
    "e2e-test-") also deletes their games, with the games' players, chats, messages and join
    requests (ON DELETE CASCADE), and User A's games whose titles start with "E2E " go too
 */
private const val CLEANUP_SQL = """
DELETE FROM users WHERE google_id LIKE 'e2e-test-%';
DELETE FROM games WHERE organizer_id = @a AND title LIKE 'E2E %';
"""

// "E2E Chat", organized by a test organizer and joined by User A, with two earlier messages from the organizer, oldest first
private val SEED_SQL = userSql("organizer", TestOrganizer.GOOGLE_ID, "Olive", "Organizer") +
    gameSql("chat", "@organizer", CHAT_GAME, "volleyball", GAMES_SPOT, metresNorth = 600, daysAhead = 1) + """
INSERT INTO game_players (game_id, user_id) VALUES (@chat, @a);
INSERT INTO chat_messages (chat_id, sender_id, text)
    SELECT chat_id, @organizer, '$OLDER_MESSAGE' FROM chats WHERE game_id = @chat;
INSERT INTO chat_messages (chat_id, sender_id, text)
    SELECT chat_id, @organizer, '$NEWER_MESSAGE' FROM chats WHERE game_id = @chat;
"""

/*  E2E tests for the game chat side of Send Message (use case 5) and Receive Message (use
    case 7) in Requirements and Design, section 3.4. FriendSystemTest covers these use cases,
    View Messages (use case 6) and formal Use Case 1's failure scenarios in a friend chat, which
    uses the same chat screen. These tests cover what is particular to a game's chat: opening it
    from the game, and messages reaching, or coming from, another player of the game. Each test
    opens the chat from Home > the game > Open Chat, which also checks its earlier messages load.

    Before the tests:
      - User A is signed in and the app shows its main screen, using the local backend.
      - scripts/run-e2e-user-b runs in a second terminal, to run the SQL above and make the test
        organizer's token, which TestOrganizer uses to read the chat and send a live message.
      - Each test removes what an earlier test left (CLEANUP_SQL) and saves the game and its chat
        (SEED_SQL) before the app starts, with TestDataRule, and TestDataCleanup removes them
        after the last test.
 */
@RunWith(AndroidJUnit4::class)
class GameChatTest {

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

    // Send Message: a player sends a message to the game's other players
    @Test
    fun sendGameChatMessage_reachesTheOtherPlayers() {
        val text = "E2E sent by the player ${System.currentTimeMillis()}"

        // the player opens the chat of a game they joined
        openGameChat()

        // the player types a message and sends it
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
        composeRule.onNodeWithContentDescription("Send message").assertIsEnabled().performClick()

        // the system shows it in the chat, empties the box, and sends it to the game's other
        // players: the organizer reads it from the chat through the server
        composeRule.waitForText(text)
        composeRule.onNodeWithText(text).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Send message").assertIsNotEnabled()
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) { text in TestOrganizer.chatMessageTexts(CHAT_GAME) }
    }

    // Receive Message: a player with the game's chat open sees another player's message as it's sent
    @Test
    fun receiveGameChatMessage_showsNewMessageLive() {
        val text = "E2E live from the organizer ${System.currentTimeMillis()}"

        // the player has the game's chat open
        openGameChat()

        // another player of the game, its organizer, sends a message through the server, as
        // their phone would
        TestOrganizer.sendChatMessage(CHAT_GAME, text)

        // the system shows it below the earlier messages, from the organizer, without the player
        // doing anything
        composeRule.waitForText(text, LOAD_TIMEOUT_MILLIS)
        assertTrue("The new message should be below the earlier ones", top(text) > top(NEWER_MESSAGE))
        assertTrue("$ORGANIZER_NAME's name should be on each of their messages", nodeCount(hasText(ORGANIZER_NAME)) >= 3)
    }

    /*  Home > "E2E Chat" > Open Chat, then waits until the earlier messages have loaded and the
        chat is connected, so new messages arrive live
     */
    private fun openGameChat() {
        val card = hasText(CHAT_GAME) and hasClickAction()
        composeRule.openTab("Home")
        composeRule.waitForNode(card)
        composeRule.scrollTo(card)
        composeRule.onNode(card).performClick()

        val openChat = hasText("Open Chat") and hasClickAction()
        composeRule.waitForNode(openChat)
        composeRule.onNode(openChat).performScrollTo().performClick()

        composeRule.waitForText(NEWER_MESSAGE)
        composeRule.onNodeWithText(OLDER_MESSAGE).assertIsDisplayed()
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) { nodeCount(hasText("Connecting...")) == 0 }
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
    }

    private fun nodeCount(matcher: SemanticsMatcher): Int =
        composeRule.onAllNodes(matcher).fetchSemanticsNodes().size

    // how far down the screen a message is
    private fun top(text: String): Float =
        composeRule.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top
}

package com.example.cpen321application.e2e

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cpen321application.MainActivity
import com.example.cpen321application.testutil.GAMES_SPOT
import com.example.cpen321application.testutil.SignedInUser
import com.example.cpen321application.testutil.TEST_GAME_PREFIX
import com.example.cpen321application.testutil.UserASetupRule
import com.example.cpen321application.testutil.newRunId
import com.example.cpen321application.testutil.openTab
import com.example.cpen321application.testutil.waitAndScrollTo
import com.example.cpen321application.testutil.waitForNode
import com.example.cpen321application.testutil.waitForText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/*  E2E tests for Edit Game (use case 18) and Cancel Game (19) in Requirements and Design,
    section 3.4, which need only User A. CreateGameTest tests Create Game (use case 17), and
    GamePlanningWithUserBTest the use cases that need another user (20 to 23). Each test opens
    its own game from Home, so neither depends on the other.

    Before the tests:
      - User A is signed in and the app shows its main screen.
      - Before the app starts, User A's own API calls create "E2E Edit <run>" and "E2E Cancel
        <run>", organized by User A, with only User A in them and room for 10 players. After each
        test, User A's test games are cancelled, so they don't pile up on a shared back end.
 */
@RunWith(AndroidJUnit4::class)
class GamePlanningTest {

    // titles no earlier run used, so an earlier run's game can't be mistaken for these
    private val runId = newRunId()
    private val editGame = "${TEST_GAME_PREFIX}Edit $runId"
    private val editedTitle = "${TEST_GAME_PREFIX}Edited $runId"
    private val cancelGame = "${TEST_GAME_PREFIX}Cancel $runId"

    // creates the games before the app starts, so Home shows them, and cancels the test games after
    @get:Rule(order = 0)
    val userASetup = UserASetupRule(
        setup = {
            SignedInUser.createGame(editGame, "basketball", GAMES_SPOT, daysAhead = 1)
            SignedInUser.createGame(cancelGame, "soccer", GAMES_SPOT, daysAhead = 2)
        },
        cleanup = { SignedInUser.cancelTestGames() }
    )

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    // Edit Game: the organiser changes the details of a game they created
    @Test
    fun editGame_savesTheChanges() {
        // the organiser opens their game and selects "Edit"
        openGame(editGame)
        composeRule.onNode(hasText("Edit") and hasClickAction()).performClick()

        // the system shows the form filled in with the game's details, with nothing to save yet
        composeRule.waitForNode(hasSetTextAction() and hasText(editGame))
        composeRule.onNodeWithText("Edit Game").assertIsDisplayed()
        composeRule.onNode(saveButton).performScrollTo().assertIsNotEnabled()

        // the organiser changes the title, the max players and the skill level, and saves
        composeRule.onNode(hasSetTextAction() and hasText(editGame)).performScrollTo().performTextReplacement(editedTitle)
        composeRule.onNode(hasContentDescription("More players")).performScrollTo().performClick()
        composeRule.onNode(hasText("Intermediate") and hasClickAction()).performScrollTo().performClick()
        composeRule.onNode(saveButton).performScrollTo().assertIsEnabled().performClick()

        // the system saves the changes and shows the game's details with them
        composeRule.waitForText("Players · 1/11")
        composeRule.onNode(hasText(editedTitle) and !hasSetTextAction()).assertIsDisplayed()
        composeRule.onNodeWithText("Intermediate").performScrollTo().assertIsDisplayed()
        composeRule.onNode(hasText(editGame)).assertDoesNotExist()
    }

    // Cancel Game: the organiser cancels a game they created
    @Test
    fun cancelGame_marksTheGameCancelled() {
        // the organiser opens their game and selects "Cancel Game"
        openGame(cancelGame)
        composeRule.onNode(cancelButton and !hasAnyAncestor(isDialog())).performScrollTo().performClick()

        // the system asks them to confirm, saying the players will be told
        composeRule.waitForText("Cancel this game?")
        composeRule.onNode(hasText("$cancelGame will be cancelled for everyone", substring = true)).assertIsDisplayed()

        // the organiser confirms
        composeRule.onNode(cancelButton and hasAnyAncestor(isDialog())).performClick()

        // the system cancels the game, which can't be changed any more
        composeRule.waitForText("This game was cancelled.")
        composeRule.onNode(hasText("Edit") and hasClickAction()).assertDoesNotExist()
        composeRule.onNode(cancelButton).assertDoesNotExist()
        composeRule.onNode(hasText("Invite Friends") and hasClickAction()).assertDoesNotExist()
    }

    private val saveButton = hasText("Save Changes") and hasClickAction()
    private val cancelButton = hasText("Cancel Game") and hasClickAction()

    // Home > the game, as its organiser. A game's card is clickable, so its texts are merged into one node
    private fun openGame(title: String) {
        val card = hasText(title) and hasClickAction()
        composeRule.openTab("Home")
        composeRule.waitAndScrollTo(card)
        composeRule.onNode(card).performClick()
        composeRule.waitForText("Organized by you")
    }
}

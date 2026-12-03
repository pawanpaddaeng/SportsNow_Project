package com.example.cpen321application.e2e

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.cpen321application.MainActivity
import com.example.cpen321application.testutil.GAMES_SPOT
import com.example.cpen321application.testutil.LOAD_TIMEOUT_MILLIS
import com.example.cpen321application.testutil.SignedInUser
import com.example.cpen321application.testutil.TEST_GAME_PREFIX
import com.example.cpen321application.testutil.USER_B_NAME
import com.example.cpen321application.testutil.UserASetupRule
import com.example.cpen321application.testutil.UserB
import com.example.cpen321application.testutil.expectToast
import com.example.cpen321application.testutil.newRunId
import com.example.cpen321application.testutil.openTab
import com.example.cpen321application.testutil.waitAndScrollTo
import com.example.cpen321application.testutil.waitForNode
import com.example.cpen321application.testutil.waitForText
import com.example.cpen321application.testutil.waitForUserB
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val NO_REQUESTS = "No join requests right now. You'll get a notification when someone asks to join."

/*  E2E test for Invite Friends (use case 20), Reject Join Request (22), Accept Join Request (21)
    and Remove Player (23) in Requirements and Design, section 3.4, in one test that runs them in
    the order they follow on from each other: User A invites User B, User B asks to join, User A
    rejects the request, User B asks again, User A accepts it, then removes User B from the game.
    User B is the manual tester's "Bea Tester" account on another device, who does 2 steps that
    scripts/run-e2e-user-b shows them. The test doesn't change the back end directly, so it works
    with any back end.

    Before the test:
      - User A is signed in and the app shows its main screen.
      - User B's account "Bea Tester" exists, and scripts/run-e2e-user-b runs in a second terminal.
      - Before the app starts, User A's own API calls make User A and Bea not friends, send Bea a
        friend request, and create "E2E Planning <run>", organized by User A, with only User A in
        it and room for 10 players. After the test, they cancel the game and end the friendship
 */
@RunWith(AndroidJUnit4::class)
class GamePlanningWithUserBTest {

    // a title no earlier run used, so an earlier run's game can't be mistaken for it
    private val planningGame = "${TEST_GAME_PREFIX}Planning ${newRunId()}"

    @get:Rule(order = 0)
    val userASetup = UserASetupRule(setup = ::setUp, cleanup = ::cleanUp)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    private var gameId = 0
    private var userBId = 0

    @Test
    fun inviteRejectAcceptAndRemove_withUserB() {
        val userA = SignedInUser.fullName()

        // User B becomes User A's friend, so they can be invited, then answers the invite
        UserB.ask(
            "B8",
            "Accept $userA's friend request (Notifications > Friend requests). Then open the " +
                "'Game invite' for \"$planningGame\" when it comes and send a join request. If the invite " +
                "doesn't show up, click the Notifications tab again to refresh"
        )
        waitForUserB("accept $userA's friend request") { SignedInUser.isFriend(userBId) }
        inviteFriends()

        waitForUserB("ask to join \"$planningGame\"") { SignedInUser.pendingJoinRequests(gameId).isNotEmpty() }
        rejectJoinRequest()

        UserB.ask("B9", "Send a join request to \"$planningGame\" again through the previous game invite from notifications tab")
        waitForUserB("ask to join \"$planningGame\" again") { SignedInUser.pendingJoinRequests(gameId).isNotEmpty() }
        acceptJoinRequest()
        removePlayer()
    }

    // Invite Friends: the organiser invites a friend to a game they created
    private fun inviteFriends() {
        // the organiser opens their game and selects "Invite Friends"
        openGame()
        composeRule.onNode(hasText("Invite Friends") and hasClickAction()).performScrollTo().performClick()

        // the system lists the organiser's friends who aren't in the game
        composeRule.waitForNode(friendRow(USER_B_NAME))
        composeRule.onNode(inviteButton("Invite")).assertIsNotEnabled()

        // the organiser ticks a friend
        composeRule.onNode(friendRow(USER_B_NAME)).performScrollTo().performClick()
        composeRule.onNode(friendRow(USER_B_NAME)).assertIsOn()

        // the organiser selects "Invite" and the system sends the invite, which User B opens
        expectToast("Invite sent") {
            composeRule.onNode(inviteButton("Invite (1)")).performClick()
        }
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(friendRow(USER_B_NAME)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithContentDescription("Back").performClick()
    }

    // Reject Join Request: the organiser rejects User B's first request to join their game
    private fun rejectJoinRequest() {
        // the organiser opens the join request from their game
        openGame()
        openJoinRequests()

        // the system shows User B's request
        composeRule.waitForText(USER_B_NAME)

        // the organiser declines it
        composeRule.onNode(hasText("Decline") and hasClickAction()).performClick()

        // the system rejects the request, and the player isn't added to the game
        waitUntilGone(hasText(USER_B_NAME))
        composeRule.onNodeWithText(NO_REQUESTS).assertIsDisplayed()
        composeRule.onNode(hasText("1/10 players", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForText("Players · 1/10")
        composeRule.onNodeWithContentDescription("Back").performClick()
    }

    // Accept Join Request: the organiser accepts User B's second request to join their game
    private fun acceptJoinRequest() {
        // the organiser opens the join request from their game
        openGame()
        openJoinRequests()

        // the system shows User B's new request
        composeRule.waitForText(USER_B_NAME)

        // the organiser approves it
        composeRule.onNode(hasText("Approve") and hasClickAction()).performClick()

        // the system adds the player to the game
        waitUntilGone(hasText(USER_B_NAME))
        composeRule.onNodeWithText(NO_REQUESTS).assertIsDisplayed()
        composeRule.onNode(hasText("2/10 players", substring = true)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForText("Players · 2/10")
    }

    // Remove Player: the organiser removes User B, now a player, from the game's details
    private fun removePlayer() {
        // the organiser opens their game's list of players
        openPlayers()
        composeRule.onNode(hasText(USER_B_NAME) and hasAnyAncestor(isDialog())).assertIsDisplayed()

        // the organiser selects "Remove" next to the player, and the system asks them to confirm
        composeRule.onNode(hasText("Remove") and hasClickAction()).performClick()
        composeRule.waitForText("Remove $USER_B_NAME?")

        // the organiser confirms
        composeRule.onNode(hasText("Remove") and hasClickAction() and inDialogWith("Remove $USER_B_NAME?")).performClick()

        // the system removes the player from the game
        composeRule.waitForText("Players · 1/10")
        waitUntilGone(hasText(USER_B_NAME))
        composeRule.onNode(hasText("Close") and hasClickAction()).performClick()
        composeRule.onNodeWithText("Players · 1/10").performScrollTo().assertIsDisplayed()
    }

    /*  before the app starts: makes User A and User B not friends, sends User B a friend request,
        and creates User A's game. Only User B can answer a request User A sent earlier, so if one
        is left from an earlier run, it's simply kept: User B accepts it the same way
     */
    private fun setUp() {
        userBId = SignedInUser.findUser(USER_B_NAME)?.getInt("user_id")
            ?: throw AssertionError("No user is named $USER_B_NAME, User B must sign up in the app first")
        if (SignedInUser.resetFriendshipWith(USER_B_NAME)) SignedInUser.sendFriendRequest(userBId)
        gameId = SignedInUser.createGame(planningGame, "basketball", GAMES_SPOT, daysAhead = 1)
    }

    private fun cleanUp() {
        SignedInUser.cancelTestGames()
        SignedInUser.resetFriendshipWith(USER_B_NAME)
    }

    // Home > the game, as its organiser, which loads its details again
    private fun openGame() {
        val card = hasText(planningGame) and hasClickAction()
        composeRule.openTab("Home")
        composeRule.waitAndScrollTo(card)
        composeRule.onNode(card).performClick()
        composeRule.waitForText("Organized by you")
    }

    // from the game's details, opens its join requests
    private fun openJoinRequests() {
        composeRule.waitForNode(hasText("1 pending join request") and hasClickAction())
        composeRule.onNode(hasText("1 pending join request") and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForText("Join Requests")
    }

    // from the game's details, opens the list of everyone in the game
    private fun openPlayers() {
        composeRule.onNode(hasText("See all") and hasClickAction()).performScrollTo().performClick()
        composeRule.waitForNode(hasText("Close") and hasClickAction())
    }

    // a friend's row in the invite list, clicking it ticks them
    private fun friendRow(name: String) = hasText(name) and isToggleable()

    private fun inviteButton(label: String) = hasText(label) and hasClickAction() and hasAnyAncestor(isDialog())

    // inside the dialog with this title
    private fun inDialogWith(title: String): SemanticsMatcher = hasAnyAncestor(isDialog() and hasAnyDescendant(hasText(title)))

    private fun waitUntilGone(matcher: SemanticsMatcher) {
        composeRule.waitUntil(LOAD_TIMEOUT_MILLIS) { composeRule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
    }
}

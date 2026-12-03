package com.example.cpen321application.e2e

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import com.example.cpen321application.MainActivity
import com.example.cpen321application.testutil.SignedInUser
import com.example.cpen321application.testutil.USER_B_NAME
import com.example.cpen321application.testutil.USER_B_TIMEOUT_MILLIS
import com.example.cpen321application.testutil.UserASetupRule
import com.example.cpen321application.testutil.UserB
import com.example.cpen321application.testutil.newRunId
import com.example.cpen321application.testutil.waitForUserB
import com.example.cpen321application.ui.screens.friends.FRIEND_REQUEST_CARD_TAG
import com.example.cpen321application.ui.screens.friends.PERSON_CARD_TAG
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// a name no user has
private const val UNKNOWN_NAME = "Zqxv Wjkplm"

// how long to wait for the server's answer to a search or a button
private const val SEARCH_TIMEOUT_MILLIS = 10_000L

// how long a sent message may take to arrive
private const val MESSAGE_TIMEOUT_MILLIS = 30_000L

// how long the chat may take to reconnect once the network is back on
private const val RECONNECT_TIMEOUT_MILLIS = 60_000L

// how long one "Tap to try again" may take before the message is tapped again
private const val RETRY_WAIT_MILLIS = 5_000L

// how often the search is repeated while waiting for User B's change to show
private const val RECHECK_MILLIS = 1_000L

// what a message that couldn't be sent shows under it
private const val NOT_SENT_TEXT = "Not sent, check your connection. Tap to try again."

/*  E2E test for the Friend feature (Requirements and Design, use cases 4 to 12), in one test
    that runs the use cases in the order they follow on from each other in the app. User A is
    the account signed in on this emulator and is tested automatically. User B is the manual
    tester's "Bea Tester" account on another device, who does 3 steps that scripts/run-e2e-user-b
    shows them. The test doesn't change the back end directly, so it works with any back end.

    Before the test:
      - User A is signed in and the app shows its main screen.
      - User B's account "Bea Tester" exists, made with the app's sign up on another device that
        uses the same back end, and scripts/run-e2e-user-b runs in a second terminal.
      - Before the app starts, User A's own API calls make User A and Bea not friends and decline
        any request from Bea, so the test starts the same way every run. It ends by removing
        Bea as a friend, so a finished run leaves them that way too
 */
@RunWith(AndroidJUnit4::class)
class FriendSystemTest {

    @get:Rule(order = 0)
    val userASetup = UserASetupRule(setup = ::startWithNoFriendship, cleanup = { SignedInUser.resetFriendshipWith(USER_B_NAME) })

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    // runs shell commands on the emulator, outside the app
    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    // a test that fails while offline must not leave the emulator without a network
    @After
    fun turnNetworkBackOn() {
        setNetwork(on = true)
    }

    @Test
    fun friendSystem_searchRequestAnswerAndChat() {
        val userA = SignedInUser.fullName()
        val runId = newRunId()
        val helloText = "E2E hello $runId"
        val offlineText = "E2E offline $runId"

        searchUsers()
        sendFriendRequest()

        UserB.ask(
            "B1",
            "Open Notifications > Friend requests and click Decline on $userA's request. Then click the " +
                "Friends tab, search for \"$userA\" and click Add"
        )
        requestAlreadyReceived()
        declineFriendRequest()

        UserB.ask("B2", "Search for \"$userA\" again until the card shows Add ($userA declined your request), then click Add")
        acceptFriendRequest()
        sendFriendMessage(helloText, offlineText)

        UserB.ask(
            "B3",
            "Open the chat with $userA (Friends tab) and send any message. If $userA isn't in your friends " +
                "yet, tap the Friends tab at the bottom to refresh the list"
        )
        receiveFriendMessage()
        viewFriendMessages(helloText, offlineText)
        removeFriend()
    }

    // Use case 4: Search Users, its main success scenario and failure scenario 3a
    private fun searchUsers() {
        // 1. User selects "Friends" in the navigation bar
        openFriends()

        // 2. System displays the Friends screen with a search field and the user's friends
        composeRule.onNode(hasText("Friends") and !hasClickAction()).assertIsDisplayed()
        searchField().assert(hasText("Search by name"))
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()

        // 3. User types a name in the search field
        searchField().performTextInput(USER_B_NAME)

        // 4. System displays the matching users, best match first
        waitForPersonCard(USER_B_NAME)
        composeRule.onAllNodesWithTag(PERSON_CARD_TAG)[0].assert(hasAnyDescendant(hasText(USER_B_NAME)))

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
        composeRule.onAllNodes(personCard(USER_B_NAME)).assertCountEquals(0)
    }

    // Use case 5: Send Friend Request, its main success scenario, from the Friends screen Search Users left open
    private fun sendFriendRequest() {
        // 1. User selects "Friends" (open)   2. User searches for the person by name
        search(USER_B_NAME)

        // 3. System shows the person with a button to add them
        composeRule.onNode(addButton(USER_B_NAME)).assertIsDisplayed()

        // 4. User selects "Add"
        composeRule.onNode(addButton(USER_B_NAME)).performClick()

        // 5. System sends the request, shows it as sent, and notifies the other user
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) { cardShows(USER_B_NAME, "Request Sent") }
        composeRule.onAllNodes(addButton(USER_B_NAME)).assertCountEquals(0)
        composeRule.onNodeWithContentDescription("Clear search").performClick()
        search(USER_B_NAME)
        composeRule.onNode(personCard(USER_B_NAME) and hasAnyDescendant(hasText("Request Sent"))).assertIsDisplayed()
    }

    // Use case 5: Send Friend Request, failure scenario 3a, once User B declined User A's request and sent one back
    private fun requestAlreadyReceived() {
        // 3a. The other person already sent the user a request
        searchUntilCardShows(USER_B_NAME, "Sent you a request")

        // 3a1. System shows that the person already sent a request instead of the "Add" button,
        //      and lets the user answer it
        composeRule.onAllNodes(addButton(USER_B_NAME)).assertCountEquals(0)
        composeRule.onNode(hasText("Sent you a request") and hasAnyAncestor(personCard(USER_B_NAME))).performClick()
        composeRule.onNodeWithText("Friend Requests").assertIsDisplayed()
        waitForRequestCard(USER_B_NAME)
        composeRule.onNodeWithContentDescription("Back").performClick()
    }

    // Use case 7: Decline Friend Request, with the request User B sent in 3a
    private fun declineFriendRequest() {
        // 1. User opens their friend requests
        openFriendRequests()

        // 2. System lists the requests waiting for an answer, each with Accept and Decline
        composeRule.onNodeWithText("Friend Requests").assertIsDisplayed()
        waitForRequestCard(USER_B_NAME)
        composeRule.onNode(requestButton(USER_B_NAME, "Accept")).assertIsDisplayed()
        composeRule.onNode(requestButton(USER_B_NAME, "Decline")).assertIsDisplayed()

        // 3. User selects "Decline"
        composeRule.onNode(requestButton(USER_B_NAME, "Decline")).performClick()

        // 4. System removes the request, and the two users don't become friends
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(requestCard(USER_B_NAME)).fetchSemanticsNodes().isEmpty()
        }
        openFriends()
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()
        composeRule.onAllNodes(personCard(USER_B_NAME)).assertCountEquals(0)
        search(USER_B_NAME)
        composeRule.onNode(addButton(USER_B_NAME)).assertIsDisplayed()
    }

    // Use case 6: Accept Friend Request, ends on the Friends screen with User B as a friend
    private fun acceptFriendRequest() {
        // 1. The other person sends the user a friend request
        searchUntilCardShows(USER_B_NAME, "Sent you a request")

        // 2. User opens their friend requests
        openFriendRequests()

        // 3. System lists the requests waiting for an answer, each with Accept and Decline
        composeRule.onNodeWithText("Friend Requests").assertIsDisplayed()
        waitForRequestCard(USER_B_NAME)
        composeRule.onNode(requestButton(USER_B_NAME, "Decline")).assertIsDisplayed()

        // 4. User selects "Accept"
        composeRule.onNode(requestButton(USER_B_NAME, "Accept")).performClick()

        // 5. System removes the request, makes the two users friends, and notifies the other user
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(requestCard(USER_B_NAME)).fetchSemanticsNodes().isEmpty()
        }
        openFriends()
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()
        waitForPersonCard(USER_B_NAME)
    }

    // Use case 9: Send Friend Message (formal UC1, with failure scenarios 5a and 6a), ends in the chat with User B
    private fun sendFriendMessage(helloText: String, offlineText: String) {
        // 1. User selects "Friends"   2. System displays the list of the user's friends
        composeRule.onNodeWithText("Your Friends").assertIsDisplayed()
        composeRule.onNode(personCard(USER_B_NAME)).assertIsDisplayed()

        // 3. User selects a friend
        composeRule.onNode(personCard(USER_B_NAME)).performClick()

        // 4. System opens the chat with that friend
        waitForChat()
        messageField().assert(hasText("Message"))
        sendButton().assertIsDisplayed()

        // 5a. User clicked "Send" without typing a message
        sendButton().assertIsNotEnabled()
        messageField().performTextInput("   ")
        sendButton().assertIsNotEnabled()

        // 5a1. System does not send anything and keeps the chat open
        composeRule.onNode(chatTitle()).assertIsDisplayed()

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
        tryAgainUntilSent(offlineText)
        composeRule.onAllNodes(hasText(NOT_SENT_TEXT)).assertCountEquals(0)
    }

    // Use case 11: Receive Friend Message, live in the chat the user has open
    private fun receiveFriendMessage() {
        // 1. The friend sends the user a message while the user has the chat open (User B's step)
        // 2. System shows the new message right away, from that friend
        composeRule.waitUntil(USER_B_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(senderName()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(chatTitle()).assertIsDisplayed()
    }

    // Use case 10: View Friend Messages, reopening the chat
    private fun viewFriendMessages(helloText: String, offlineText: String) {
        // 1. User opens the chat with a friend
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForPersonCard(USER_B_NAME)
        composeRule.onNode(personCard(USER_B_NAME)).performClick()

        // 2. System shows the earlier messages, oldest at the top and newest at the bottom, each
        //    with who sent it: User A's two, then User B's from Receive Friend Message
        waitForText(offlineText, MESSAGE_TIMEOUT_MILLIS)
        if (topOf(hasText(helloText)) >= topOf(hasText(offlineText))) {
            throw AssertionError("\"$helloText\" isn't above \"$offlineText\"")
        }
        composeRule.waitUntil(MESSAGE_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(senderName()).fetchSemanticsNodes().any { it.boundsInRoot.top > topOf(hasText(offlineText)) }
        }
    }

    // Use case 12: Remove Friend, starting in the chat with User B
    private fun removeFriend() {
        // 1. User opens a friend's options on the Friends screen and selects "Remove friend"
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForPersonCard(USER_B_NAME)
        composeRule.onNodeWithContentDescription("More options for $USER_B_NAME").performClick()
        composeRule.onNodeWithText("Remove friend").performClick()

        // 2. System asks the user to confirm   3. User confirms
        composeRule.onNodeWithText("Remove $USER_B_NAME?").assertIsDisplayed()
        composeRule.onNode(hasText("Remove") and hasClickAction()).performClick()

        // 4. System ends the friendship and removes the friend from the list
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(personCard(USER_B_NAME)).fetchSemanticsNodes().isEmpty()
        }
        search(USER_B_NAME)
        composeRule.onNode(addButton(USER_B_NAME)).assertIsDisplayed()
    }

    /*  before the app starts: makes User A and User B not friends, with no request from User B.
        Only User B can answer a request User A sent, so if one is left from an earlier run that
        stopped part way, User B is asked to decline it. A run that finishes never leaves one
     */
    private fun startWithNoFriendship() {
        if (SignedInUser.resetFriendshipWith(USER_B_NAME)) return
        val step = "Open Notifications > Friend requests and click Decline on ${SignedInUser.fullName()}'s request, " +
            "it's left from an earlier run"
        UserB.ask("B0", step)
        waitForUserB(step) { SignedInUser.resetFriendshipWith(USER_B_NAME) }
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
        composeRule.onAllNodes(personCard(name) and hasAnyDescendant(hasText(text))).fetchSemanticsNodes().isNotEmpty()

    // searches again until the person's card shows the text, since it changes when User B does their step
    private fun searchUntilCardShows(name: String, text: String) {
        val deadline = System.currentTimeMillis() + USER_B_TIMEOUT_MILLIS
        search(name)
        while (!cardShows(name, text)) {
            if (System.currentTimeMillis() > deadline) {
                throw AssertionError("User B's step wasn't done in time, the $name card never showed \"$text\"")
            }
            Thread.sleep(RECHECK_MILLIS)
            search(name)
        }
    }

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

    // the chat's title, User B's name without the tap to open a profile that a message's sender name has
    private fun chatTitle(): SemanticsMatcher = hasText(USER_B_NAME) and !hasClickAction()

    // the sender name on User B's messages, which opens their profile when tapped
    private fun senderName(): SemanticsMatcher = hasText(USER_B_NAME) and hasClickAction()

    private fun waitForChat() {
        composeRule.waitUntil(SEARCH_TIMEOUT_MILLIS) {
            composeRule.onAllNodes(chatTitle()).fetchSemanticsNodes().isNotEmpty()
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

    /*  taps "Tap to try again" until the message is sent. The phone can be online before the
        chat has really reconnected, more so through the deployed server's wss:// address, and
        a try made too soon fails again, so it tries again every few seconds, as the user would
     */
    private fun tryAgainUntilSent(text: String) {
        val deadline = System.currentTimeMillis() + RECONNECT_TIMEOUT_MILLIS
        while (true) {
            val notSent = composeRule.onAllNodes(hasText(NOT_SENT_TEXT))
            if (notSent.fetchSemanticsNodes().isEmpty()) break
            if (System.currentTimeMillis() > deadline) throw AssertionError("\"$text\" still wasn't sent after trying again")
            notSent[0].performClick()
            runCatching {
                composeRule.waitUntil(RETRY_WAIT_MILLIS) {
                    composeRule.onAllNodes(hasText(NOT_SENT_TEXT)).fetchSemanticsNodes().isEmpty() &&
                        composeRule.onAllNodes(hasText("Sending...")).fetchSemanticsNodes().isEmpty()
                }
            }
        }
        waitForSentMessage(text)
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

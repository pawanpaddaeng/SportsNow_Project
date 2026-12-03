package com.example.cpen321application.testutil

import android.util.Log
import org.junit.rules.ExternalResource
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/*  the tag the "USER B:" steps are logged with. scripts/run-e2e-user-b, running in a second
    terminal, shows each one to the manual tester. Must match LogTag in the helper
 */
const val E2E_LOG_TAG = "E2ETest"

// the manual tester's account (Testing.md, "Setting Up User B's Emulator"), no other user may have this name
const val USER_B_NAME = "Bea Tester"
const val USER_B_FIRST_NAME = "Bea"

// how long a test waits for the manual tester to do a step
const val USER_B_TIMEOUT_MILLIS = 900_000L

// how often a test checks again whether User B's step has happened
private const val RECHECK_MILLIS = 2_000L

/*  User B, the manual tester on another device. ask shows them a step in the helper's terminal,
    labelled with its tag, e.g. "B1", which Testing.md uses for the same step. The test doesn't
    wait for them to press Enter: it waits, with waitForUserB, until the step shows on User A's side
 */
object UserB {
    fun ask(tag: String, step: String) {
        Log.i(E2E_LOG_TAG, "USER B: [$tag] $step")
    }
}

/*  waits until done() is true, checking every 2 seconds, for up to USER_B_TIMEOUT_MILLIS.
    Fails saying which User B step didn't happen
 */
fun waitForUserB(step: String, timeoutMillis: Long = USER_B_TIMEOUT_MILLIS, done: () -> Boolean) {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (!done()) {
        if (System.currentTimeMillis() > deadline) throw AssertionError("User B's step wasn't done in time: $step")
        Thread.sleep(RECHECK_MILLIS)
    }
}

// a short id unique to this run, e.g. "143052", put in the titles and messages a test makes
fun newRunId(): String = LocalTime.now().format(DateTimeFormatter.ofPattern("HHmmss"))

/*  does a test's setup as User A before the app starts, and its cleanup after the test, as a
    JUnit rule. Give it @get:Rule(order = 0) and the compose rule order = 1: screens such as
    Home load once when the app starts, and wouldn't show what setup made later in @Before
 */
class UserASetupRule(private val setup: () -> Unit, private val cleanup: () -> Unit) : ExternalResource() {
    override fun before() = setup()
    override fun after() = cleanup()
}

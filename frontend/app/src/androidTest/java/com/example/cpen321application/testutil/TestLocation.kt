package com.example.cpen321application.testutil

import android.Manifest
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.location.provider.ProviderProperties
import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

// Google Play services, which shows a warning over the app when location is turned off
private const val PLAY_SERVICES_PACKAGE = "com.google.android.gms"

// how long the warning may take to show, or to close after Back
private const val LOCATION_WARNING_TIMEOUT_MILLIS = 3_000L

// how long location may take to come back on, and how often that's checked
private const val LOCATION_SWITCH_TIMEOUT_MILLIS = 5_000L
private const val RECHECK_MILLIS = 100L

// latitude and longitude of a fake phone location, in degrees
data class TestPoint(val latitude: Double, val longitude: Double)

/*  where User B creates their games for the game discovery tests: they pick it on the map by
    searching for BEA_PLACE_SEARCH, and User A's phone is set there, at UBC's Vancouver campus.
    Other games may be near it on a shared back end, so the tests don't assume there are none
 */
const val BEA_PLACE_SEARCH = "UBC"
val BEA_GAMES_SPOT = TestPoint(latitude = 49.2606, longitude = -123.2460)

// where User A's own test games are made, in open ocean so no real game is within Discover's 50 km
val GAMES_SPOT = TestPoint(latitude = 46.0, longitude = -135.0)

// in open ocean, about 390 km from GAMES_SPOT and far from Tofino, so no game is near it
val NO_GAMES_SPOT = TestPoint(latitude = 45.0, longitude = -130.0)

/*  sets the phone's location in the E2E tests. The app reads the location from Android's
    LocationManager, so each of its providers is replaced by a test provider that reports
    the location set here. start() before the test, stop() after it.
    Also gives the app location permission, so Android's permission popup never shows.
 */
class TestLocation(private val device: UiDevice) {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = context.getSystemService(LocationManager::class.java)
    private val packageName = context.packageName

    // the providers the app reads, in the order DeviceLocation.kt tries them
    private val providers = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        add(LocationManager.NETWORK_PROVIDER)
        add(LocationManager.GPS_PROVIDER)
    }

    // whether start() has replaced the providers with test providers, and stop() hasn't put them back
    private var providersAdded = false

    fun start() {
        instrumentation.uiAutomation.grantRuntimePermission(packageName, Manifest.permission.ACCESS_FINE_LOCATION)
        instrumentation.uiAutomation.grantRuntimePermission(packageName, Manifest.permission.ACCESS_COARSE_LOCATION)
        // only the app chosen as the mock location app may add test providers
        device.executeShellCommand("appops set $packageName android:mock_location allow")
        setLocationEnabled(true)
        providers.forEach { provider ->
            addTestProvider(provider)
            manager.setTestProviderEnabled(provider, true)
        }
        providersAdded = true
    }

    // the phone is now at point. The fix is new, so the app uses it right away
    fun moveTo(point: TestPoint) {
        providers.forEach { provider ->
            val location = Location(provider).apply {
                latitude = point.latitude
                longitude = point.longitude
                accuracy = 1f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            }
            manager.setTestProviderLocation(provider, location)
        }
    }

    /*  turns location on or off in the phone's settings, like the quick settings toggle.
        Turning it off can make Google Play services show a "location is off" warning over the
        app, which hides the app from the test, so it's closed with Back like a user would.
        Turning it back on waits until location is really on and switches the test providers
        back on, so the next moveTo reaches the app
     */
    fun setLocationEnabled(enabled: Boolean) {
        device.executeShellCommand("cmd location set-location-enabled $enabled")
        if (enabled) {
            val deadline = System.currentTimeMillis() + LOCATION_SWITCH_TIMEOUT_MILLIS
            while (!manager.isLocationEnabled && System.currentTimeMillis() < deadline) Thread.sleep(RECHECK_MILLIS)
            if (providersAdded) providers.forEach { provider -> manager.setTestProviderEnabled(provider, true) }
        } else if (device.wait(Until.hasObject(By.pkg(PLAY_SERVICES_PACKAGE)), LOCATION_WARNING_TIMEOUT_MILLIS)) {
            device.pressBack()
            device.wait(Until.gone(By.pkg(PLAY_SERVICES_PACKAGE)), LOCATION_WARNING_TIMEOUT_MILLIS)
        }
    }

    // puts the real providers back and turns location back on
    fun stop() {
        providers.forEach { provider -> manager.removeTestProvider(provider) }
        providersAdded = false
        setLocationEnabled(true)
    }

    // a provider that needs no network or satellites and reports precise locations
    private fun addTestProvider(provider: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val properties = ProviderProperties.Builder()
                .setPowerUsage(ProviderProperties.POWER_USAGE_LOW)
                .setAccuracy(ProviderProperties.ACCURACY_FINE)
                .build()
            manager.addTestProvider(provider, properties)
        } else {
            manager.addTestProvider(
                provider, false, false, false, false, true, true, true,
                Criteria.POWER_LOW, Criteria.ACCURACY_FINE
            )
        }
    }
}

package dev.pam.health

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import androidx.health.connect.client.HealthConnectClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.pam.nativeapp.modules.ModuleCompletion
import dev.pam.nativeapp.modules.ModuleResultStatus
import dev.pam.nativeapp.protocol.WireMap
import dev.pam.nativeapp.protocol.WireValue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * authorize() answers when the Health Connect screen closes, with what the user granted, and
 * refuses types the app does not declare before the screen opens (push-in/pam-team#399).
 * 0.2.1 answered SUCCESS as soon as it started the screen.
 */
@RunWith(AndroidJUnit4::class)
class HealthModuleInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private var activity: Activity? = null

    @Before
    fun setUp() {
        activity = instrumentation.startActivitySync(
            Intent(context, HealthTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    @After
    fun tearDown() {
        shell("input keyevent KEYCODE_BACK")
        activity?.let { launched -> instrumentation.runOnMainSync { launched.finish() } }
    }

    @Test
    fun aTypeTheAppDoesNotDeclareFailsBeforeTheScreenOpens() {
        // The test APK declares READ_STEPS only.
        val answer = authorize(HealthModule(activity!!), read = "[1,2]", write = "[1]")

        assertTrue("the configuration error comes without a screen", answer.await(5, TimeUnit.SECONDS))
        assertEquals(ModuleResultStatus.FAILURE, answer.status)
        assertEquals(
            "configuration: the app does not declare android.permission.health.READ_HEART_RATE, " +
                "android.permission.health.WRITE_STEPS: add them to \"android.permissions\" in pam-native.json",
            answer.body.decodeToString(),
        )
    }

    @Test
    fun anUnknownTypeFailsTheCallInsteadOfThrowing() {
        val answer = authorize(HealthModule(activity!!), read = "[99]", write = "[]")

        assertTrue(answer.await(5, TimeUnit.SECONDS))
        assertEquals(ModuleResultStatus.FAILURE, answer.status)
        assertEquals("Unsupported health type", answer.body.decodeToString())
    }

    @Test
    fun aDismissedScreenAnswersOnlyWhenItClosesWithNothingGranted() {
        assumeHealthConnect()
        shell("pm revoke ${context.packageName} android.permission.health.READ_STEPS")

        val answer = authorize(HealthModule(activity!!), read = "[1]", write = "[]")

        assertFalse("authorize must wait for the user's decision", answer.await(3, TimeUnit.SECONDS))
        shell("input keyevent KEYCODE_BACK")
        assertTrue("authorize must answer when the screen closes", answer.await(15, TimeUnit.SECONDS))
        assertEquals(ModuleResultStatus.SUCCESS, answer.status)
        val values = WireMap.decode(answer.body)
        assertEquals("[]", (values["read"] as WireValue.Text).value)
        assertEquals("[]", (values["write"] as WireValue.Text).value)
    }

    @Test
    fun aGrantedTypeIsReportedWhenTheScreenCloses() {
        assumeHealthConnect()
        shell("pm grant ${context.packageName} android.permission.health.READ_STEPS")
        try {
            val answer = authorize(HealthModule(activity!!), read = "[1]", write = "[]")
            // With every type already granted Health Connect may close at once; otherwise dismiss it.
            if (!answer.await(3, TimeUnit.SECONDS)) shell("input keyevent KEYCODE_BACK")
            assertTrue(answer.await(15, TimeUnit.SECONDS))
            assertEquals(ModuleResultStatus.SUCCESS, answer.status)
            assertEquals("[1]", (WireMap.decode(answer.body)["read"] as WireValue.Text).value)
        } finally {
            shell("pm revoke ${context.packageName} android.permission.health.READ_STEPS")
        }
    }

    private fun assumeHealthConnect() {
        assumeTrue(
            "Health Connect is not available on this device",
            HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE,
        )
    }

    private class Answer {
        private val done = CountDownLatch(1)
        private val result = AtomicReference<Pair<ModuleResultStatus, ByteArray>>()
        val completion = ModuleCompletion { status, body ->
            result.set(status to body)
            done.countDown()
        }
        val status: ModuleResultStatus get() = result.get().first
        val body: ByteArray get() = result.get().second
        fun await(time: Long, unit: TimeUnit): Boolean = done.await(time, unit)
    }

    private fun authorize(module: HealthModule, read: String, write: String): Answer {
        val answer = Answer()
        module.invoke(
            "authorize",
            WireMap.encode(mapOf("read" to WireValue.Text(read), "write" to WireValue.Text(write))),
            answer.completion,
        )
        return answer
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).close()
        SystemClock.sleep(500)
    }
}

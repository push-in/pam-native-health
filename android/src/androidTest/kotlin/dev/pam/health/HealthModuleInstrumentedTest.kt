package dev.pam.health

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.ParcelFileDescriptor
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
        clearPrivacyPolicy()
        HealthPrivacyPolicy.store(context, POLICY)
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
    fun withoutAPrivacyPolicyTheCallFailsBeforeTheScreenOpens() {
        clearPrivacyPolicy()
        val missing = authorize(HealthModule(activity!!), read = "[1]", write = "[]")
        assertTrue(missing.await(5, TimeUnit.SECONDS))
        assertEquals(ModuleResultStatus.FAILURE, missing.status)
        assertEquals(HealthPrivacyPolicy.MISSING, missing.body.decodeToString())

        val plainHttp = call(HealthModule(activity!!), "privacyPolicy", mapOf("url" to WireValue.Text("http://example.com/")))
        assertEquals(ModuleResultStatus.FAILURE, plainHttp.status)
        assertEquals(HealthPrivacyPolicy.INVALID, plainHttp.body.decodeToString())

        val saved = call(HealthModule(activity!!), "privacyPolicy", mapOf("url" to WireValue.Text(POLICY)))
        assertEquals(ModuleResultStatus.SUCCESS, saved.status)
        assertEquals(POLICY, HealthPrivacyPolicy.load(context))
    }

    @Test
    fun healthConnectsLinkOpensTheRegisteredPrivacyPolicy() {
        assertEquals(POLICY, openPrivacyPolicyScreen())
    }

    @Test
    fun withoutARegisteredPolicyTheScreenClosesWithoutOpeningAnything() {
        clearPrivacyPolicy()
        assertEquals(null, openPrivacyPolicyScreen())
    }

    @Test
    fun healthConnectFindsThePrivacyPolicyScreenOfTheApp() {
        val packages = context.packageManager
        val rationale = Intent("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE").setPackage(context.packageName)
        assertEquals(
            HealthPrivacyPolicyActivity::class.java.name,
            packages.queryIntentActivities(rationale, 0).single().activityInfo.name,
        )
        val usage = Intent(Intent.ACTION_VIEW_PERMISSION_USAGE)
            .addCategory("android.intent.category.HEALTH_PERMISSIONS")
            .setPackage(context.packageName)
        assertEquals(
            "dev.pam.health.HealthPermissionUsageActivity",
            packages.queryIntentActivities(usage, 0).single().activityInfo.name,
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
        // Weight is declared by the test APK and granted by no test. Revoking a grant instead is
        // not possible here: the platform kills the app's process after a revoke, and the app is
        // this instrumentation.
        assertEquals(
            "READ_WEIGHT is already granted: install the test APK without -g " +
                "(.github/scripts/run-instrumented-tests.sh does)",
            PackageManager.PERMISSION_DENIED,
            context.checkSelfPermission(READ_WEIGHT),
        )

        val answer = authorize(HealthModule(activity!!), read = "[3]", write = "[]")

        val answeredEarly = answer.await(3, TimeUnit.SECONDS)
        assertFalse("authorize must wait for the user's decision, got ${answer.describe()}", answeredEarly)
        shell("input keyevent KEYCODE_BACK")
        assertTrue("authorize must answer when the screen closes", answer.await(15, TimeUnit.SECONDS))
        assertEquals(answer.describe(), ModuleResultStatus.SUCCESS, answer.status)
        val values = WireMap.decode(answer.body)
        assertEquals("[]", (values["read"] as WireValue.Text).value)
        assertEquals("[]", (values["write"] as WireValue.Text).value)
    }

    @Test
    fun aGrantedTypeIsReportedWhenTheScreenCloses() {
        assumeHealthConnect()
        // Never revoked afterwards: a revoke kills this process (see the test above).
        shell("pm grant ${context.packageName} $READ_STEPS")
        assertEquals(PackageManager.PERMISSION_GRANTED, context.checkSelfPermission(READ_STEPS))

        val answer = authorize(HealthModule(activity!!), read = "[1]", write = "[]")
        // With every type already granted Health Connect closes at once; otherwise dismiss it.
        if (!answer.await(3, TimeUnit.SECONDS)) shell("input keyevent KEYCODE_BACK")
        assertTrue(answer.await(15, TimeUnit.SECONDS))
        assertEquals(answer.describe(), ModuleResultStatus.SUCCESS, answer.status)
        assertEquals("[1]", (WireMap.decode(answer.body)["read"] as WireValue.Text).value)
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
        fun describe(): String = result.get()?.let { (status, body) -> "$status ${body.decodeToString()}" } ?: "no answer"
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

    private fun call(module: HealthModule, method: String, values: Map<String, WireValue>): Answer {
        val answer = Answer()
        module.invoke(method, WireMap.encode(values), answer.completion)
        assertTrue("$method answers", answer.await(5, TimeUnit.SECONDS))
        return answer
    }

    private fun clearPrivacyPolicy() {
        context.getSharedPreferences("dev.pam.health", Context.MODE_PRIVATE).edit().clear().commit()
    }

    /**
     * Starts the screen the way Health Connect does and returns the URL it hands to the browser, or
     * null when it opens nothing. The browser is intercepted. Health Connect resolves the intent in
     * the app's package and starts the activity it found by class name
     * (HealthPermissionReader.getApplicationRationaleIntent, AOSP android14-release): the filter has
     * no DEFAULT category, so an implicit start would find no activity. The test resolves the
     * rationale action; the Android 14 alias requires START_VIEW_PERMISSION_USAGE, which only the
     * system holds.
     */
    private fun openPrivacyPolicyScreen(): String? {
        val opened = AtomicReference<String?>()
        val browser = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_VIEW) return null
                opened.set(intent.dataString)
                return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
            }
        }
        instrumentation.addMonitor(browser)
        try {
            val rationale = Intent("androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE").setPackage(context.packageName)
            val screen = context.packageManager.queryIntentActivities(rationale, 0).single().activityInfo
            context.startActivity(rationale.setClassName(screen.packageName, screen.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val deadline = SystemClock.uptimeMillis() + 5_000
            while (opened.get() == null && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(100)
            return opened.get()
        } finally {
            instrumentation.removeMonitor(browser)
        }
    }

    private companion object {
        const val POLICY = "https://example.com/privacy"
        const val READ_STEPS = "android.permission.health.READ_STEPS"
        const val READ_WEIGHT = "android.permission.health.READ_WEIGHT"
    }

    /** Runs [command] to completion (the output is read to its end) and lets the UI settle. */
    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes() }
        SystemClock.sleep(500)
    }
}

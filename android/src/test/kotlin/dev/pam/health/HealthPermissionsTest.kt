package dev.pam.health

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class HealthPermissionsTest {
    @Test
    fun eachTypeMapsToTheHealthConnectPermissionsOfItsRecord() {
        val records = listOf(
            1 to StepsRecord::class,
            2 to HeartRateRecord::class,
            3 to WeightRecord::class,
            4 to ActiveCaloriesBurnedRecord::class,
            5 to SleepSessionRecord::class,
        )
        for ((type, record) in records) {
            assertEquals(HealthPermission.getReadPermission(record), HealthPermissions.read(type))
            assertEquals(HealthPermission.getWritePermission(record), HealthPermissions.write(type))
        }
        assertThrows(IllegalArgumentException::class.java) { HealthPermissions.read(6) }
    }

    @Test
    fun undeclaredTypesAreAConfigurationErrorNamingTheLinesToAdd() {
        val requested = HealthPermissions.requested(read = listOf(1, 2), write = listOf(1))
        val declared = setOf("android.permission.health.READ_STEPS")

        val undeclared = HealthPermissions.undeclared(requested, declared)

        assertEquals(
            listOf("android.permission.health.READ_HEART_RATE", "android.permission.health.WRITE_STEPS"),
            undeclared,
        )
        assertEquals(
            "configuration: the app does not declare android.permission.health.READ_HEART_RATE, " +
                "android.permission.health.WRITE_STEPS: add them to \"android.permissions\" in pam-native.json",
            HealthPermissions.configurationError(undeclared),
        )
        assertEquals(
            "configuration: the app does not declare android.permission.health.READ_STEPS: " +
                "add it to \"android.permissions\" in pam-native.json",
            HealthPermissions.configurationError(listOf("android.permission.health.READ_STEPS")),
        )
        assertEquals(emptyList<String>(), HealthPermissions.undeclared(requested, requested))
    }

    @Test
    fun theAnswerListsOnlyTheRequestedTypesTheUserGranted() {
        val granted = setOf(
            "android.permission.health.READ_STEPS",
            "android.permission.health.WRITE_WEIGHT",
            // Granted earlier but not requested now: not part of this answer.
            "android.permission.health.READ_SLEEP",
        )

        assertEquals(
            listOf(1) to listOf(3),
            HealthPermissions.grantedTypes(granted, read = listOf(1, 2), write = listOf(3, 1)),
        )
        assertEquals(
            emptyList<Int>() to emptyList<Int>(),
            HealthPermissions.grantedTypes(emptySet(), read = listOf(1), write = listOf(1)),
        )
    }

    @Test
    fun androidFourteenRequestsAreRuntimePermissionRequests() {
        // The action of the intent connect-client 1.1.0 builds on Android 14+ (RequestMultiplePermissions).
        val permissions = arrayOf(HealthPermissions.read(1), HealthPermissions.read(3))
        assertArrayEquals(
            permissions,
            HealthPermissions.runtimeRequest("androidx.activity.result.contract.action.REQUEST_PERMISSIONS", permissions),
        )
        // Android 13 and lower: the Health Connect app's own screen, started as is.
        assertNull(HealthPermissions.runtimeRequest("androidx.health.ACTION_REQUEST_PERMISSIONS", permissions))
        assertNull(HealthPermissions.runtimeRequest(null, permissions))
        assertNull(HealthPermissions.runtimeRequest("androidx.activity.result.contract.action.REQUEST_PERMISSIONS", emptyArray()))
        assertNull(HealthPermissions.runtimeRequest("androidx.activity.result.contract.action.REQUEST_PERMISSIONS", null))
    }
}

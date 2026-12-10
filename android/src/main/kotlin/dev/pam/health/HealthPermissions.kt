package dev.pam.health

import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions

/**
 * Health Connect permissions of each HealthDataType wire value, and the checks the authorization
 * makes before the system screen opens. The plugin declares none of them: Google Play expects an
 * app to request only the data types it uses, so the app lists them in "android.permissions".
 */
internal object HealthPermissions {
    private const val PREFIX = "android.permission.health."
    private val records = mapOf(
        1 to "STEPS",
        2 to "HEART_RATE",
        3 to "WEIGHT",
        4 to "ACTIVE_CALORIES_BURNED",
        5 to "SLEEP",
    )

    fun read(type: Int): String = PREFIX + "READ_" + record(type)

    fun write(type: Int): String = PREFIX + "WRITE_" + record(type)

    fun requested(read: List<Int>, write: List<Int>): Set<String> =
        (read.map(::read) + write.map(::write)).toSortedSet()

    /** Requested permissions the app's manifest does not declare, in a stable order. */
    fun undeclared(requested: Set<String>, declared: Set<String>): List<String> =
        requested.filterNot(declared::contains).sorted()

    fun configurationError(undeclared: List<String>): String =
        "configuration: the app does not declare " + undeclared.joinToString(", ") +
            ": add " + (if (undeclared.size == 1) "it" else "them") +
            " to \"android.permissions\" in pam-native.json"

    /** The requested read and write types that [granted] covers, in request order. */
    fun grantedTypes(granted: Set<String>, read: List<Int>, write: List<Int>): Pair<List<Int>, List<Int>> =
        read.filter { read(it) in granted } to write.filter { write(it) in granted }

    /**
     * The permissions to request as runtime permissions, when the Health Connect contract's intent
     * is androidx's RequestMultiplePermissions (Android 14+, where health permissions are runtime
     * permissions): only an ActivityResultRegistry can start that intent, so the activity calls
     * requestPermissions() instead. Null for an intent the activity starts as is (Android 13 and
     * lower, the Health Connect app's screen).
     */
    fun runtimeRequest(action: String?, permissions: Array<String>?): Array<String>? =
        if (action == RequestMultiplePermissions.ACTION_REQUEST_PERMISSIONS && !permissions.isNullOrEmpty()) permissions else null

    private fun record(type: Int): String = records[type] ?: throw IllegalArgumentException("Unsupported health type")
}

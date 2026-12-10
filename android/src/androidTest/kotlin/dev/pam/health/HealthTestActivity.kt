package dev.pam.health

import android.app.Activity
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import dev.pam.nativeapp.ActivityResultHost
import dev.pam.nativeapp.PermissionHost

/**
 * A foreground Activity for the instrumented tests, standing in for the PAM
 * Native activity: the Health Connect permission screen goes through
 * [ActivityResultHost] up to Android 13 and through [PermissionHost]'s
 * requestPermissions() from Android 14, as in PamActivity.
 */
class HealthTestActivity : Activity(), ActivityResultHost, PermissionHost {
    private val pending = mutableMapOf<Int, (Int, Intent?) -> Unit>()
    private val permissionCallbacks = mutableMapOf<Int, (Boolean) -> Unit>()
    private var nextRequest = 1

    override val isActivityResultHostActive: Boolean
        get() = !isFinishing && !isDestroyed

    override fun launchForResult(intent: Intent, callback: (Int, Intent?) -> Unit) {
        val request = nextRequest++
        pending[request] = callback
        @Suppress("DEPRECATION")
        startActivityForResult(intent, request)
    }

    override fun launchIntentSenderForResult(sender: IntentSender, callback: (Int, Intent?) -> Unit) {
        val request = nextRequest++
        pending[request] = callback
        @Suppress("DEPRECATION")
        startIntentSenderForResult(sender, request, null, 0, 0, 0)
    }

    @Deprecated("Activity result APIs of the platform Activity, as the PAM Native activity uses")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val callback = pending.remove(requestCode)
        if (callback != null) {
            callback(resultCode, data)
        } else {
            @Suppress("DEPRECATION")
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun requestPamPermission(permission: String, callback: (Boolean) -> Unit) =
        requestPamPermissionsAgain(arrayOf(permission), callback)

    override fun requestPamPermissions(permissions: Array<String>, callback: (Boolean) -> Unit) =
        requestPamPermissionsAgain(permissions, callback)

    override fun requestPamPermissionsAgain(permissions: Array<String>, callback: (Boolean) -> Unit) {
        val request = nextRequest++
        permissionCallbacks[request] = callback
        requestPermissions(permissions, request)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        val callback = permissionCallbacks.remove(requestCode)
        if (callback != null) {
            callback(grantResults.any { it == PackageManager.PERMISSION_GRANTED })
        } else {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        }
    }
}

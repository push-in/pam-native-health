package dev.pam.health

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/**
 * Health Connect's link to the app's privacy policy: ACTION_SHOW_PERMISSIONS_RATIONALE up to
 * Android 13, and VIEW_PERMISSION_USAGE with the HEALTH_PERMISSIONS category (the alias in the
 * manifest) from Android 14. It opens the URL the app registered with Health::privacyPolicy() in
 * the browser and closes; without one it just closes. It shows nothing itself.
 */
class HealthPrivacyPolicyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HealthPrivacyPolicy.load(this)?.let { url ->
            val browser = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
            try {
                startActivity(browser)
            } catch (_: ActivityNotFoundException) {
                // No browser: nothing to show, as without a URL.
            }
        }
        finish()
    }
}

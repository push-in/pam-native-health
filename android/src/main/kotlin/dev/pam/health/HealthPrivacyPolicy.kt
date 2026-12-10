package dev.pam.health

import android.content.Context
import java.net.URI

/**
 * The app's privacy policy, which Health Connect opens from its permission screen through
 * [HealthPrivacyPolicyActivity]. Health Connect shows its permission screen only to an app that
 * declares that activity, so authorize() refuses to open it until the app has registered the URL
 * with Health::privacyPolicy(); it is kept for later visits from the Health Connect settings.
 */
internal object HealthPrivacyPolicy {
    private const val PREFERENCES = "dev.pam.health"
    private const val KEY = "privacyPolicyUrl"
    const val MISSING = "configuration: call Health::privacyPolicy('https://…') before requestAuthorization(): " +
        "Health Connect opens the app's privacy policy from its permission screen"
    const val INVALID = "configuration: privacyPolicy() needs an https URL"

    /** An absolute https URL with a host, at most 2048 characters. */
    fun valid(url: String): Boolean {
        if (url.isEmpty() || url.length > 2048) return false
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrEmpty()
    }

    fun store(context: Context, url: String) {
        require(valid(url)) { INVALID }
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putString(KEY, url).apply()
    }

    fun load(context: Context): String? =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getString(KEY, null)?.takeIf(::valid)
}

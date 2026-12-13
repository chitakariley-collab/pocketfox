package com.pocketfox.browser

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import org.mozilla.geckoview.GeckoRuntimeSettings

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("pocketfox", Context.MODE_PRIVATE)

    fun onboarded(c: Context) = sp(c).getBoolean("onboarded", false)
    fun setOnboarded(c: Context, v: Boolean) = sp(c).edit().putBoolean("onboarded", v).apply()

    fun versionName(c: Context): String = try {
        c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: ""
    } catch (e: Exception) {
        ""
    }

    /** The app version whose "What's new" page the user has already been shown. */
    fun lastSeenVersion(c: Context): String = sp(c).getString("whats_new_seen", "") ?: ""
    fun setLastSeenVersion(c: Context, v: String) = sp(c).edit().putString("whats_new_seen", v).apply()

    /** "system", "light" or "dark" */
    fun theme(c: Context): String = sp(c).getString("theme", "system") ?: "system"
    fun setTheme(c: Context, t: String) = sp(c).edit().putString("theme", t).apply()

    fun applyTheme(c: Context) {
        AppCompatDelegate.setDefaultNightMode(
            when (theme(c)) {
                "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                "light" -> AppCompatDelegate.MODE_NIGHT_NO
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }

    fun geckoScheme(c: Context): Int = when (theme(c)) {
        "dark" -> GeckoRuntimeSettings.COLOR_SCHEME_DARK
        "light" -> GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        else -> GeckoRuntimeSettings.COLOR_SCHEME_SYSTEM
    }

    fun themeLabel(c: Context): String = when (theme(c)) {
        "dark" -> "Dark"
        "light" -> "Light"
        else -> "System default"
    }
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

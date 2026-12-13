package com.pocketfox.browser

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class SettingsActivity : AppCompatActivity() {

    private var taps = 0
    private var lastTap = 0L
    private var tapToast: android.widget.Toast? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        findViewById<TextView>(R.id.headerTitle).text = "Settings"
        findViewById<android.view.View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.themeSummary).text = Prefs.themeLabel(this)

        findViewById<android.view.View>(R.id.rowTheme).setOnClickListener {
            val options = arrayOf("System default", "Light", "Dark")
            val current = when (Prefs.theme(this)) { "light" -> 1; "dark" -> 2; else -> 0 }
            MaterialAlertDialogBuilder(this)
                .setTitle("Theme")
                .setSingleChoiceItems(options, current) { d, which ->
                    Prefs.setTheme(this, listOf("system", "light", "dark")[which])
                    Prefs.applyTheme(this)
                    d.dismiss()
                }
                .show()
        }
        findViewById<android.view.View>(R.id.rowSync).setOnClickListener {
            startActivity(Intent(this, AccountActivity::class.java))
        }
        findViewById<android.view.View>(R.id.rowPasswords).setOnClickListener {
            startActivity(Intent(this, PasswordsActivity::class.java))
        }
        findViewById<android.view.View>(R.id.rowWhatsNew).setOnClickListener {
            startActivity(Intent(this, WhatsNewActivity::class.java))
        }
        findViewById<android.view.View>(R.id.rowAbout).setOnClickListener {
            startActivity(Intent(this, AboutActivity::class.java))
        }
        findViewById<android.view.View>(R.id.rowReport).setOnClickListener { Links.email(this) }

        val info = packageManager.getPackageInfo(packageName, 0)
        @Suppress("DEPRECATION")
        findViewById<TextView>(R.id.versionSummary).text = "${info.versionName} (build ${info.versionCode})"
        findViewById<android.view.View>(R.id.rowVersion).setOnClickListener { versionTapped() }
    }

    override fun onResume() {
        super.onResume()
        findViewById<TextView>(R.id.syncSummary).text =
            if (SyncManager.isSignedIn(this)) SyncManager.email(this) else "Not signed in"
    }

    private fun versionTapped() {
        val now = System.currentTimeMillis()
        if (now - lastTap > 2000) taps = 0
        lastTap = now
        taps++
        tapToast?.cancel()
        if (taps >= 5) {
            taps = 0
            startActivity(Intent(this, EggActivity::class.java))
        } else if (taps >= 2) {
            tapToast = android.widget.Toast.makeText(this, "${5 - taps} more taps...", android.widget.Toast.LENGTH_SHORT)
            tapToast?.show()
        }
    }
}

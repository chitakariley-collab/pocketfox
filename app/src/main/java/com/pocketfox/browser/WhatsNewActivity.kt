package com.pocketfox.browser

import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Release notes, shown once after an update and available from Settings. */
class WhatsNewActivity : AppCompatActivity() {

    // Update this list whenever a release adds something users should know about.
    private val notes = listOf(
        "Incognito mode" to
            "Browse without saving history. Open the menu (the three dots) and choose New incognito session. Exiting clears its cookies and data.",
        "Browsing history" to
            "Find and reopen pages from the menu. Search it, delete single pages, or clear everything.",
        "Sign in with Google" to
            "Sync your saved passwords between your devices. They're encrypted on your phone before they're uploaded, using a passphrase only you know.",
        "Import your passwords" to
            "Bring in logins from Chrome or Firefox using a CSV export. Open Settings > Password manager > Import.",
        "Easier updates" to
            "New versions now install straight over the old one, so you keep your settings and no longer need to uninstall first."
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_whatsnew)

        val version = Prefs.versionName(this)
        Prefs.setLastSeenVersion(this, version) // counts as seen as soon as it opens

        findViewById<TextView>(R.id.headerTitle).text = "What's new"
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<TextView>(R.id.whatsNewVersion).text = "Pocketfox $version"
        findViewById<View>(R.id.btnDone).setOnClickListener { finish() }

        val container = findViewById<LinearLayout>(R.id.notes)
        notes.forEach { (title, body) ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_row)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }
            card.addView(TextView(this).apply {
                text = title
                textSize = 17f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(attrColor(com.google.android.material.R.attr.colorOnSurface))
            })
            card.addView(TextView(this).apply {
                text = body
                textSize = 15f
                setLineSpacing(0f, 1.1f)
                setPadding(0, dp(4), 0, 0)
                setTextColor(attrColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            })
            container.addView(card)
        }
    }

    private fun attrColor(attr: Int): Int {
        val tv = android.util.TypedValue()
        theme.resolveAttribute(attr, tv, true)
        return tv.data
    }
}

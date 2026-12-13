package com.pocketfox.browser

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.RadioGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class OnboardingActivity : AppCompatActivity() {

    private var step = 0
    private val account = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { show(2) }
    private lateinit var steps: List<View>
    private lateinit var prev: View
    private lateinit var next: TextView
    private lateinit var label: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)
        step = savedInstanceState?.getInt("step") ?: 0

        steps = listOf(R.id.step0, R.id.step1, R.id.step2).map { findViewById<View>(it) }
        prev = findViewById(R.id.btnPrev)
        next = findViewById(R.id.btnNext)
        label = findViewById(R.id.stepLabel)

        findViewById<TextView>(R.id.aboutHeading).text = "Welcome to Pocketfox"
        Links.bindAbout(this, steps[0])

        prev.setOnClickListener { if (step > 0) show(step - 1) }
        next.setOnClickListener { if (step < steps.size - 1) show(step + 1) else finishOnboarding() }

        findViewById<View>(R.id.btnSync).setOnClickListener { comingSoon() }
        findViewById<View>(R.id.btnEmail).setOnClickListener {
            account.launch(Intent(this, AccountActivity::class.java))
        }
        findViewById<View>(R.id.btnFresh).setOnClickListener { show(2) }

        val group = findViewById<RadioGroup>(R.id.themeGroup)
        group.check(
            when (Prefs.theme(this)) {
                "light" -> R.id.themeLight
                "dark" -> R.id.themeDark
                else -> R.id.themeSystem
            }
        )
        group.setOnCheckedChangeListener { _, id ->
            val t = when (id) {
                R.id.themeLight -> "light"
                R.id.themeDark -> "dark"
                else -> "system"
            }
            if (t != Prefs.theme(this)) {
                Prefs.setTheme(this, t)
                Prefs.applyTheme(this) // recreates this screen; the step is restored
            }
        }
        show(step)
    }

    private fun comingSoon() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Import from your old browser")
            .setMessage(
                "1. In Chrome or Firefox, export your passwords to a CSV file. In Chrome: Settings > Password Manager > gear icon > Export passwords.\n\n" +
                    "2. Open Pocketfox's Password manager and tap \"Import from Chrome or Firefox (CSV)\".\n\n" +
                    "You can also do this later from Settings."
            )
            .setPositiveButton("Open password manager") { _, _ ->
                startActivity(Intent(this, PasswordsActivity::class.java))
            }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun show(i: Int) {
        step = i
        steps.forEachIndexed { idx, v -> v.visibility = if (idx == i) View.VISIBLE else View.GONE }
        prev.visibility = if (i == 0) View.INVISIBLE else View.VISIBLE
        next.text = if (i == steps.size - 1) "Get started" else "Next"
        label.text = "${i + 1} / ${steps.size}"
    }

    private fun finishOnboarding() {
        Prefs.setOnboarded(this, true)
        Prefs.setLastSeenVersion(this, Prefs.versionName(this))
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("step", step)
    }
}

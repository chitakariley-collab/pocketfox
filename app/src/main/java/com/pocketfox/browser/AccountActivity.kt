package com.pocketfox.browser

import android.os.Bundle
import android.text.format.DateUtils
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class AccountActivity : AppCompatActivity() {

    private lateinit var groupOut: View
    private lateinit var groupIn: View
    private lateinit var email: EditText
    private lateinit var password: EditText
    private lateinit var status: TextView
    private lateinit var busy: View
    private lateinit var buttons: List<View>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_account)
        findViewById<TextView>(R.id.headerTitle).text = "Sync & account"
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        groupOut = findViewById(R.id.groupOut)
        groupIn = findViewById(R.id.groupIn)
        email = findViewById(R.id.inputEmail)
        password = findViewById(R.id.inputPassword)
        status = findViewById(R.id.status)
        busy = findViewById(R.id.busy)
        buttons = listOf(
            R.id.btnSignIn, R.id.btnCreate, R.id.btnForgot, R.id.btnSyncNow, R.id.btnSignOut
        ).map { findViewById<View>(it) }

        findViewById<View>(R.id.btnSignIn).setOnClickListener { submit(false) }
        findViewById<View>(R.id.btnCreate).setOnClickListener { submit(true) }
        findViewById<View>(R.id.btnForgot).setOnClickListener {
            val e = email.text.toString().trim()
            if (e.isEmpty()) {
                status.text = "Enter your email first."
            } else {
                setBusy(true)
                SyncManager.forgotPassword(e) { r -> setBusy(false); status.text = r.message }
            }
        }
        findViewById<View>(R.id.btnSyncNow).setOnClickListener {
            setBusy(true)
            SyncManager.syncNow(this) { r -> setBusy(false); status.text = r.message; render() }
        }
        findViewById<View>(R.id.btnSignOut).setOnClickListener {
            SyncManager.signOut(this)
            status.text = "Signed out."
            render()
        }

        if (!SyncManager.configured()) {
            status.text = "Sync isn't set up in this build."
            buttons.forEach { it.isEnabled = false }
        }
        render()
    }

    private fun render() {
        val signedIn = SyncManager.isSignedIn(this)
        groupOut.visibility = if (signedIn) View.GONE else View.VISIBLE
        groupIn.visibility = if (signedIn) View.VISIBLE else View.GONE
        if (signedIn) {
            findViewById<TextView>(R.id.accountEmail).text = SyncManager.email(this)
            val t = SyncManager.lastSync(this)
            findViewById<TextView>(R.id.lastSync).text =
                if (t == 0L) "Not synced yet"
                else "Last synced " + DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
            setResult(RESULT_OK)
        }
    }

    private fun setBusy(b: Boolean) {
        busy.visibility = if (b) View.VISIBLE else View.GONE
        buttons.forEach { it.isEnabled = !b && SyncManager.configured() }
        if (b) status.text = ""
    }

    private fun submit(create: Boolean) {
        val e = email.text.toString().trim()
        val p = password.text.toString()
        if (e.isEmpty() || p.isEmpty()) {
            status.text = "Enter your email and password."
            return
        }
        setBusy(true)
        SyncManager.signIn(this, e, p, create) { r ->
            setBusy(false)
            if (r.needsReset) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Different password")
                    .setMessage(
                        r.message + "\n\nThis can happen if you reset your password. You can replace the cloud copy with the passwords saved on this phone."
                    )
                    .setPositiveButton("Replace cloud copy") { _, _ ->
                        setBusy(true)
                        SyncManager.resetCloud(this) { r2 ->
                            setBusy(false)
                            status.text = r2.message
                            password.setText("")
                            render()
                        }
                    }
                    .setNegativeButton("Cancel", null)
                    .show()
            } else {
                status.text = r.message
                if (r.ok) {
                    password.setText("")
                    render()
                }
            }
        }
    }
}

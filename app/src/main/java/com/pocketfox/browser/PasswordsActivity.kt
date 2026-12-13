package com.pocketfox.browser

import android.app.KeyguardManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.button.MaterialButton
import android.os.Bundle
import android.os.PersistableBundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class PasswordsActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private lateinit var empty: TextView
    private lateinit var content: View
    private var all = mutableListOf<Login>()
    private var authenticating = false
    private var unlocked = false
    private var picking = false

    /** File picker that also asks for write access, so the CSV can be deleted after importing. */
    private val picker = registerForActivityResult(object : ActivityResultContracts.OpenDocument() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            super.createIntent(context, input).addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
    }) { uri ->
        picking = false
        if (uri != null) importCsv(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_passwords)
        findViewById<TextView>(R.id.headerTitle).text = "Password manager"
        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        list = findViewById(R.id.list)
        empty = findViewById(R.id.emptyText)
        content = findViewById(R.id.content)
        findViewById<View>(R.id.fabAdd).setOnClickListener { showAdd() }

        unlocked = savedInstanceState?.getBoolean("unlocked") == true
        if (unlocked) unlock() else authenticate()
    }

    private fun authenticate() {
        val km = getSystemService(KeyguardManager::class.java)
        val intent = if (km.isDeviceSecure) {
            km.createConfirmDeviceCredentialIntent("Password manager", "Confirm it's you to view saved logins")
        } else null
        if (intent == null) {
            unlock()
            return
        }
        authenticating = true
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 42)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42) {
            authenticating = false
            if (resultCode == RESULT_OK) unlock() else finish()
        }
    }

    private fun unlock() {
        unlocked = true
        content.visibility = View.VISIBLE
        refresh()
        autoSync(true)
    }

    private fun refresh() {
        all = PasswordStore.loadAll(this)
        val visible = all.filter { !it.deleted }
        list.removeAllViews()
        list.addView(
            MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = "Import from Chrome or Firefox (CSV)"
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(52)
                ).apply { bottomMargin = dp(12) }
                setOnClickListener {
                    picking = true
                    picker.launch(arrayOf("*/*"))
                }
            }
        )
        empty.visibility = if (visible.isEmpty()) View.VISIBLE else View.GONE
        visible.sortedBy { it.site.lowercase() }.forEach { login -> list.addView(row(login)) }
    }

    /** Pushes/pulls changes when signed in to a sync account. */
    private fun autoSync(showSuccess: Boolean) {
        if (!SyncManager.isSignedIn(this)) return
        SyncManager.syncNow(this) { r ->
            if (isFinishing || isDestroyed) return@syncNow
            if (r.ok) {
                refresh()
                if (showSuccess) Toast.makeText(this, "Synced", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, r.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun row(login: Login): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_row)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            isClickable = true
            isFocusable = true
            setOnClickListener { showActions(login) }
        }
        box.addView(TextView(this).apply {
            text = login.site
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(attrColor(com.google.android.material.R.attr.colorOnSurface))
        })
        box.addView(TextView(this).apply {
            text = login.user
            textSize = 14f
            setTextColor(attrColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
        })
        return box
    }

    private fun attrColor(attr: Int): Int {
        val tv = android.util.TypedValue()
        theme.resolveAttribute(attr, tv, true)
        return tv.data
    }

    private fun showActions(login: Login) {
        MaterialAlertDialogBuilder(this)
            .setTitle(login.site)
            .setItems(arrayOf("Copy username", "Copy password", "Show password", "Delete")) { _, which ->
                when (which) {
                    0 -> copy("Username", login.user, false)
                    1 -> copy("Password", login.password, true)
                    2 -> MaterialAlertDialogBuilder(this)
                        .setTitle(login.site)
                        .setMessage("${login.user}\n\n${login.password}")
                        .setPositiveButton("Close", null)
                        .show()
                    3 -> MaterialAlertDialogBuilder(this)
                        .setTitle("Delete login?")
                        .setMessage("This removes the saved login for ${login.site}.")
                        .setPositiveButton("Delete") { _, _ ->
                            all = all.map { if (it.id == login.id) it.tombstone() else it }.toMutableList()
                            PasswordStore.save(this, all)
                            refresh()
                            autoSync(false)
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            .show()
    }

    private fun importCsv(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        } catch (e: Exception) {
            null
        }
        if (text == null) {
            Toast.makeText(this, "Couldn't read that file", Toast.LENGTH_LONG).show()
            return
        }
        val rows = CsvImport.parse(text)
        if (rows.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setTitle("No logins found")
                .setMessage("That file doesn't look like a password export. It needs a password column and a url or name column.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        fun key(site: String, user: String) = site.lowercase() + "|" + user.lowercase()
        val existing = all.filter { !it.deleted }.map { key(it.site, it.user) }.toHashSet()
        var added = 0
        var skipped = 0
        for (r in rows) {
            val k = key(r.site, r.user)
            if (k in existing) {
                skipped++
            } else {
                all.add(Login.create(r.site, r.user, r.password))
                existing.add(k)
                added++
            }
        }
        PasswordStore.save(this, all)
        refresh()
        autoSync(false)
        MaterialAlertDialogBuilder(this)
            .setTitle("Imported $added logins")
            .setMessage(
                (if (skipped > 0) "$skipped duplicates were skipped.\n\n" else "") +
                    "The CSV file holds your passwords in plain text. Delete it now?"
            )
            .setPositiveButton("Delete file") { _, _ ->
                val ok = try {
                    DocumentsContract.deleteDocument(contentResolver, uri)
                } catch (e: Exception) {
                    false
                }
                Toast.makeText(
                    this,
                    if (ok) "File deleted" else "Couldn't delete it. Remove it from your Downloads folder.",
                    Toast.LENGTH_LONG
                ).show()
            }
            .setNegativeButton("Keep", null)
            .show()
    }

    private fun copy(label: String, value: String, sensitive: Boolean) {
        val cm = getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(label, value)
        if (sensitive) {
            clip.description.extras = PersistableBundle().apply {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
        cm.setPrimaryClip(clip)
        Toast.makeText(this, "$label copied", Toast.LENGTH_SHORT).show()
    }

    private fun showAdd() {
        fun field(hint: String, type: Int) = EditText(this).apply {
            this.hint = hint
            inputType = type
            setSingleLine()
        }
        val site = field("Website", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val user = field("Username or email", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val pass = field("Password", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(site)
            addView(user)
            addView(pass)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Add login")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                val s = site.text.toString().trim()
                val p = pass.text.toString()
                if (s.isEmpty() || p.isEmpty()) {
                    Toast.makeText(this, "Website and password are required", Toast.LENGTH_SHORT).show()
                } else {
                    all.add(Login.create(s, user.text.toString().trim(), p))
                    PasswordStore.save(this, all)
                    refresh()
                    autoSync(false)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("unlocked", unlocked)
    }

    override fun onStop() {
        super.onStop()
        // Lock again whenever the user leaves the screen
        if (!isChangingConfigurations && !authenticating && !picking) finish()
    }
}

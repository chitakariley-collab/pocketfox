package com.pocketfox.browser

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

class MainActivity : AppCompatActivity() {

    companion object {
        // Kept across activity recreation (e.g. theme change) so the page isn't reloaded
        private var runtime: GeckoRuntime? = null
        private var session: GeckoSession? = null
        private var currentUrl = ""
        private var canGoBack = false
        private var canGoForward = false
        private const val HOME = "https://duckduckgo.com"
    }

    private lateinit var geckoView: GeckoView
    private lateinit var urlBar: EditText
    private lateinit var siteIcon: ImageView
    private lateinit var btnClear: View
    private lateinit var btnBack: View
    private lateinit var btnForward: View
    private lateinit var loadingBar: LinearProgressIndicator

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Prefs.onboarded(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        setContentView(R.layout.activity_main)

        geckoView = findViewById(R.id.geckoview)
        urlBar = findViewById(R.id.urlBar)
        siteIcon = findViewById(R.id.siteIcon)
        btnClear = findViewById(R.id.btnClear)
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        loadingBar = findViewById(R.id.loadingBar)

        val rt = runtime ?: GeckoRuntime.create(applicationContext).also { runtime = it }
        rt.settings.setPreferredColorScheme(Prefs.geckoScheme(this))

        val s = session ?: GeckoSession().also {
            it.open(rt)
            session = it
            it.loadUri(HOME)
        }

        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                loadingBar.visibility = View.VISIBLE
                loadingBar.setProgressCompat(0, false)
                showUrl(url)
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                loadingBar.setProgressCompat(progress, true)
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                loadingBar.visibility = View.INVISIBLE
            }
        }
        s.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                MainActivity.canGoBack = canGoBack
                updateNavButtons()
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                MainActivity.canGoForward = canGoForward
                updateNavButtons()
            }
        }
        geckoView.setSession(s)

        // Address bar
        urlBar.setOnFocusChangeListener { _, focused ->
            btnClear.visibility = if (focused) View.VISIBLE else View.GONE
            urlBar.setText(if (focused) currentUrl else pretty(currentUrl))
            if (focused) urlBar.post { urlBar.selectAll() }
        }
        urlBar.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                go(urlBar.text.toString())
                true
            } else false
        }
        btnClear.setOnClickListener { urlBar.setText("") }

        // Bottom bar
        btnBack.setOnClickListener { session?.goBack() }
        btnForward.setOnClickListener { session?.goForward() }
        findViewById<View>(R.id.btnHome).setOnClickListener { session?.loadUri(HOME) }
        findViewById<View>(R.id.btnRefresh).setOnClickListener { session?.reload() }
        findViewById<View>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (urlBar.hasFocus()) {
                    urlBar.clearFocus()
                } else if (canGoBack) {
                    session?.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        if (currentUrl.isNotEmpty()) showUrl(currentUrl)
        updateNavButtons()
    }

    private fun go(input: String) {
        session?.loadUri(toUrl(input))
        urlBar.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(urlBar.windowToken, 0)
        geckoView.requestFocus()
    }

    private fun showUrl(url: String) {
        currentUrl = url
        siteIcon.setImageResource(if (url.startsWith("https://")) R.drawable.ic_lock else R.drawable.ic_search)
        if (!urlBar.hasFocus()) urlBar.setText(pretty(url))
    }

    private fun pretty(url: String): String {
        if (url.isEmpty()) return ""
        return Uri.parse(url).host?.removePrefix("www.") ?: url
    }

    private fun updateNavButtons() {
        btnBack.isEnabled = canGoBack
        btnBack.alpha = if (canGoBack) 1f else 0.35f
        btnForward.isEnabled = canGoForward
        btnForward.alpha = if (canGoForward) 1f else 0.35f
    }

    private fun toUrl(input: String): String {
        val text = input.trim()
        return when {
            text.startsWith("http://") || text.startsWith("https://") -> text
            text.contains(".") && !text.contains(" ") -> "https://$text"
            else -> "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(text, "UTF-8")
        }
    }

    override fun onDestroy() {
        if (::geckoView.isInitialized) geckoView.releaseSession()
        super.onDestroy()
    }
}

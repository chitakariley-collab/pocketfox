package com.pocketfox.browser

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView

class MainActivity : AppCompatActivity() {

    private class PageState {
        var url = ""
        var back = false
        var forward = false
    }

    companion object {
        // Kept across activity recreation (e.g. theme change) so pages aren't reloaded
        private var runtime: GeckoRuntime? = null
        private var normalSession: GeckoSession? = null
        private var privateSession: GeckoSession? = null
        private val normalState = PageState()
        private var privateState = PageState()
        private var incognito = false
        private const val HOME = "https://duckduckgo.com"
    }

    private lateinit var geckoView: GeckoView
    private lateinit var urlBar: EditText
    private lateinit var siteIcon: ImageView
    private lateinit var btnClear: View
    private lateinit var btnBack: View
    private lateinit var btnForward: View
    private lateinit var loadingBar: LinearProgressIndicator

    private val history = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringExtra("url")?.let { current()?.loadUri(it) }
    }

    private fun current(): GeckoSession? = if (incognito) privateSession else normalSession
    private fun state(): PageState = if (incognito) privateState else normalState

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Prefs.onboarded(this)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        setContentView(R.layout.activity_main)
        if (savedInstanceState == null && Prefs.lastSeenVersion(this) != Prefs.versionName(this)) {
            startActivity(Intent(this, WhatsNewActivity::class.java))
        }

        geckoView = findViewById(R.id.geckoview)
        urlBar = findViewById(R.id.urlBar)
        siteIcon = findViewById(R.id.siteIcon)
        btnClear = findViewById(R.id.btnClear)
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        loadingBar = findViewById(R.id.loadingBar)

        val rt = runtime ?: GeckoRuntime.create(applicationContext).also { runtime = it }
        rt.settings.setPreferredColorScheme(Prefs.geckoScheme(this))

        if (normalSession == null) {
            normalSession = GeckoSession().also {
                it.open(rt)
                it.loadUri(HOME)
            }
        }
        if (incognito && privateSession == null) privateSession = newPrivateSession(rt)
        bindSession()

        // Address bar
        urlBar.setOnFocusChangeListener { _, focused ->
            btnClear.visibility = if (focused) View.VISIBLE else View.GONE
            urlBar.setText(if (focused) state().url else pretty(state().url))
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
        btnBack.setOnClickListener { current()?.goBack() }
        btnForward.setOnClickListener { current()?.goForward() }
        findViewById<View>(R.id.btnHome).setOnClickListener { current()?.loadUri(HOME) }
        findViewById<View>(R.id.btnRefresh).setOnClickListener { current()?.reload() }
        findViewById<View>(R.id.btnMenu).setOnClickListener { anchor -> showMenu(anchor) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (urlBar.hasFocus()) {
                    urlBar.clearFocus()
                } else if (state().back) {
                    current()?.goBack()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        applyIncognitoUi()
        if (state().url.isNotEmpty()) showUrl(state().url)
        updateNavButtons()
    }

    // ---------------------------------------------------------------- sessions

    private fun newPrivateSession(rt: GeckoRuntime): GeckoSession =
        GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(true).build()).also {
            it.open(rt)
            it.loadUri(HOME)
        }

    private fun bindSession() {
        val priv = incognito && privateSession != null
        attach(if (priv) privateSession!! else normalSession!!, if (priv) privateState else normalState, priv)
    }

    private fun attach(s: GeckoSession, st: PageState, isPrivate: Boolean) {
        val app = applicationContext
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                loadingBar.visibility = View.VISIBLE
                loadingBar.setProgressCompat(0, false)
                st.url = url
                if (!isPrivate && (url.startsWith("http://") || url.startsWith("https://"))) {
                    HistoryStore.visit(app, url)
                }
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
                st.back = canGoBack
                updateNavButtons()
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                st.forward = canGoForward
                updateNavButtons()
            }
        }
        s.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onTitleChange(session: GeckoSession, title: String?) {
                if (!isPrivate && !title.isNullOrBlank()) HistoryStore.setTitle(app, st.url, title)
            }
        }
        geckoView.releaseSession()
        geckoView.setSession(s)
    }

    private fun setIncognito(on: Boolean) {
        if (on == incognito) return
        val rt = runtime ?: return
        if (on) {
            if (privateSession == null) privateSession = newPrivateSession(rt)
            incognito = true
        } else {
            privateSession?.close() // closing the private session wipes its cookies and data
            privateSession = null
            privateState = PageState()
            incognito = false
        }
        bindSession()
        applyIncognitoUi()
        urlBar.setText(pretty(state().url))
        updateNavButtons()
        Toast.makeText(
            this,
            if (on) "Incognito on. Your history isn't saved." else "Incognito closed. Private data cleared.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun showMenu(anchor: View) {
        val m = PopupMenu(this, anchor)
        m.menu.add(0, 1, 0, "History")
        m.menu.add(0, 2, 1, if (incognito) "Exit incognito" else "New incognito session")
        m.menu.add(0, 3, 2, "Settings")
        m.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> history.launch(Intent(this, HistoryActivity::class.java))
                2 -> setIncognito(!incognito)
                3 -> startActivity(Intent(this, SettingsActivity::class.java))
            }
            true
        }
        m.show()
    }

    // ---------------------------------------------------------------- UI helpers

    private fun attrColor(attr: Int): Int {
        val tv = TypedValue()
        theme.resolveAttribute(attr, tv, true)
        return tv.data
    }

    private fun applyIncognitoUi() {
        val bg = findViewById<View>(R.id.addressPill).background.mutate() as GradientDrawable
        if (incognito) {
            bg.setColor(0xFF3A2468.toInt())
            urlBar.setTextColor(Color.WHITE)
            urlBar.setHintTextColor(0xFFC9B8F0.toInt())
            urlBar.hint = "Search privately"
            siteIcon.imageTintList = ColorStateList.valueOf(0xFFC9B8F0.toInt())
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            bg.setColor(ContextCompat.getColor(this, R.color.pf_field))
            urlBar.setTextColor(attrColor(com.google.android.material.R.attr.colorOnSurface))
            urlBar.setHintTextColor(attrColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            urlBar.hint = "Search or enter address"
            siteIcon.imageTintList =
                ColorStateList.valueOf(attrColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun go(input: String) {
        current()?.loadUri(toUrl(input))
        urlBar.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(urlBar.windowToken, 0)
        geckoView.requestFocus()
    }

    private fun showUrl(url: String) {
        siteIcon.setImageResource(if (url.startsWith("https://")) R.drawable.ic_lock else R.drawable.ic_search)
        if (!urlBar.hasFocus()) urlBar.setText(pretty(url))
    }

    private fun pretty(url: String): String {
        if (url.isEmpty()) return ""
        return Uri.parse(url).host?.removePrefix("www.") ?: url
    }

    private fun updateNavButtons() {
        val st = state()
        btnBack.isEnabled = st.back
        btnBack.alpha = if (st.back) 1f else 0.35f
        btnForward.isEnabled = st.forward
        btnForward.alpha = if (st.forward) 1f else 0.35f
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

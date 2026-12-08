package com.pocketfox.browser

import android.app.Activity
import android.os.Bundle
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

class MainActivity : Activity() {

    private lateinit var geckoView: GeckoView
    private lateinit var session: GeckoSession
    private lateinit var urlBar: EditText
    private var canGoBack = false

    companion object {
        // One runtime per process
        private var runtime: GeckoRuntime? = null
        private const val HOME = "https://duckduckgo.com"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        geckoView = findViewById(R.id.geckoview)
        urlBar = findViewById(R.id.urlBar)

        if (runtime == null) runtime = GeckoRuntime.create(this)

        // TODO: extensions. Use runtime.webExtensionController to install
        // add-ons (e.g. from addons.mozilla.org) and show a prompt delegate.

        session = GeckoSession()
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                this@MainActivity.canGoBack = canGoBack
            }
        }
        session.open(runtime!!)
        geckoView.setSession(session)
        session.loadUri(HOME)

        findViewById<Button>(R.id.btnBack).setOnClickListener { session.goBack() }
        findViewById<Button>(R.id.btnForward).setOnClickListener { session.goForward() }

        urlBar.setOnEditorActionListener { _, actionId, event ->
            val isEnter = event?.keyCode == KeyEvent.KEYCODE_ENTER
            if (actionId == EditorInfo.IME_ACTION_GO || isEnter) {
                session.loadUri(toUrl(urlBar.text.toString()))
                true
            } else false
        }
    }

    private fun toUrl(input: String): String {
        val text = input.trim()
        return when {
            text.startsWith("http://") || text.startsWith("https://") -> text
            text.contains(".") && !text.contains(" ") -> "https://$text"
            else -> "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(text, "UTF-8")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (canGoBack) session.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        session.close()
        super.onDestroy()
    }
}

package com.pocketfox.browser

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class AboutActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)
        findViewById<TextView>(R.id.headerTitle).text = "About"
        findViewById<android.view.View>(R.id.btnBack).setOnClickListener { finish() }
        Links.bindAbout(this, findViewById(android.R.id.content))
        val v = try {
            packageManager.getPackageInfo(packageName, 0).versionName
        } catch (e: Exception) {
            ""
        }
        findViewById<TextView>(R.id.versionText).text = "Pocketfox $v"
    }
}

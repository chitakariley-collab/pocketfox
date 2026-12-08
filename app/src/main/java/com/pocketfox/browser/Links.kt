package com.pocketfox.browser

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.Toast

object Links {
    const val SUPPORT_EMAIL = "supportpocketfox@gmail.com"

    // TODO: replace with the real Buy Me a Coffee page
    const val COFFEE_URL = "https://www.buymeacoffee.com/"

    fun email(a: Activity) {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL"))
            .putExtra(Intent.EXTRA_SUBJECT, "Pocketfox bug report")
        try {
            a.startActivity(i)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(a, "No email app found. Write to $SUPPORT_EMAIL", Toast.LENGTH_LONG).show()
        }
    }

    fun coffee(a: Activity) {
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(COFFEE_URL)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(a, "Couldn't open the link", Toast.LENGTH_SHORT).show()
        }
    }

    /** Wires up the shared "about" block (view_about_content). */
    fun bindAbout(a: Activity, root: View) {
        root.findViewById<View>(R.id.btnCoffee).setOnClickListener { coffee(a) }
        root.findViewById<View>(R.id.btnReport).setOnClickListener { email(a) }
    }
}

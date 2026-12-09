package com.pocketfox.browser

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Easter egg: a black screen, then a sudden cat. */
class EggActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        val cat = ImageView(this).apply {
            setImageResource(R.drawable.cat)
            scaleType = ImageView.ScaleType.CENTER_CROP
            visibility = View.INVISIBLE
        }
        val caption = TextView(this).apply {
            text = "This is a picture of my cat."
            setTextColor(Color.WHITE)
            textSize = 20f
            gravity = Gravity.CENTER
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
            setPadding(dp(24), dp(48), dp(24), dp(56))
            setBackgroundColor(0x99000000.toInt())
            visibility = View.INVISIBLE
        }
        root.addView(cat, FrameLayout.LayoutParams(-1, -1))
        root.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        setContentView(root)

        root.setOnClickListener { if (cat.visibility == View.VISIBLE) finish() }

        // Quiet black screen first, then the scare
        handler.postDelayed({
            cat.visibility = View.VISIBLE
            caption.visibility = View.VISIBLE
            cat.scaleX = 1.4f
            cat.scaleY = 1.4f
            cat.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            try {
                getSystemService(Vibrator::class.java)
                    ?.vibrate(VibrationEffect.createOneShot(350, VibrationEffect.DEFAULT_AMPLITUDE))
            } catch (e: Exception) {
            }
        }, 1100)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}

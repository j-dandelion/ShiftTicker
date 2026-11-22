package com.shiftticker.app

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.shiftticker.app.databinding.ActivityLockPeekBinding
import java.util.Locale
import kotlin.random.Random

class LockPeekActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_PREVIEW = "com.shiftticker.app.PREVIEW_PEEK"
    }

    private lateinit var binding: ActivityLockPeekBinding
    private lateinit var prefs: ShiftPrefs
    private val handler = Handler(Looper.getMainLooper())

    private val tickRunnable = object : Runnable {
        override fun run() {
            if (updateTicker()) handler.postDelayed(this, 250L)
        }
    }

    private val autoCloseRunnable = Runnable {
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = ShiftPrefs(this)
        if (!mayShowPeek()) {
            finish()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        window.attributes = window.attributes.apply {
            screenBrightness = 0.08f
        }

        binding = ActivityLockPeekBinding.inflate(layoutInflater)
        setContentView(binding.root)

        hideSystemBars()

        val shiftX = Random.nextInt(-18, 19).toFloat()
        val shiftY = Random.nextInt(-28, 29).toFloat()
        binding.tickerContainer.translationX = shiftX
        binding.tickerContainer.translationY = shiftY
        binding.tickerContainer.alpha = prefs.textOpacity

        binding.root.setOnClickListener { finish() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!isFinishing) restartPeekTimer()
    }

    override fun onStart() {
        super.onStart()
        if (!isFinishing) restartPeekTimer()
    }

    override fun onStop() {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(autoCloseRunnable)
        if (!isChangingConfigurations) finish()
        super.onStop()
    }

    private fun restartPeekTimer() {
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(autoCloseRunnable)
        if (updateTicker()) {
            handler.postDelayed(tickRunnable, 250L)
            handler.postDelayed(autoCloseRunnable, prefs.peekDurationSeconds * 1000L)
        }
    }

    private fun isPreview() = intent.getBooleanExtra(EXTRA_PREVIEW, false)

    private fun mayShowPeek() = isPreview() || (prefs.isClockedIn && !prefs.isOnBreak)

    private fun updateTicker(): Boolean {
        if (!mayShowPeek()) {
            finish()
            return false
        }
        val snapshot = prefs.snapshot(preview = isPreview())

        binding.tvPeekAmount.text = snapshot.formattedAmount
        binding.tvPeekAmount.setTextColor(
            Color.parseColor(if (snapshot.isOvertime) "#F59E0B" else "#D1FAE5")
        )
        binding.tvPeekMeta.text = if (isPreview() && !prefs.isClockedIn) {
            "PREVIEW  �  ${snapshot.paidElapsedFormatted}"
        } else if (snapshot.isOnBreak) {
            "ON BREAK  •  ${snapshot.paidElapsedFormatted} paid"
        } else {
            String.format(
                Locale.US,
                "%s  •  $%.2f/hr%s",
                snapshot.paidElapsedFormatted,
                snapshot.currentHourlyRate,
                if (snapshot.isOvertime) " OT" else ""
            )
        }
        return true
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, binding.root)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
}

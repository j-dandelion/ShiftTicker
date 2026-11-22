package com.shiftticker.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.shiftticker.app.databinding.ActivityMainBinding
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: ShiftPrefs
    private val handler = Handler(Looper.getMainLooper())

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* handled gracefully */ }

    private val uiTicker = object : Runnable {
        override fun run() {
            renderShiftState()
            handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (Build.VERSION.SDK_INT >= 35) {
            ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
                val safeArea = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                )
                view.setPadding(safeArea.left, safeArea.top, safeArea.right, safeArea.bottom)
                insets
            }
        }

        prefs = ShiftPrefs(this)
        loadInputs()
        setupListeners()
        requestNeededPermissions()
    }

    override fun onResume() {
        super.onResume()
        if (prefs.isClockedIn) startService(Intent(this, ShiftService::class.java))
        renderShiftState()
        handler.post(uiTicker)
    }

    override fun onPause() {
        handler.removeCallbacks(uiTicker)
        super.onPause()
    }

    private fun loadInputs() {
        binding.etBaseRate.setText(String.format(Locale.US, "%.2f", prefs.baseRate))
        binding.etOtHours.setText(String.format(Locale.US, "%.1f", prefs.otThresholdHours))
        binding.etIntervalMin.setText(prefs.peekIntervalMinutes.toString())
        binding.etDurationSec.setText(prefs.peekDurationSeconds.toString())
        binding.etAutoMealMin.setText(prefs.autoDeductMealMinutes.toString())
        binding.switchForceOt.isChecked = prefs.forceOvertime
        binding.sliderOpacity.value = prefs.textOpacity
    }

    private fun saveInputs(): Boolean {
        val base = binding.etBaseRate.text.toString().toDoubleOrNull()
        val otHrs = binding.etOtHours.text.toString().toDoubleOrNull()
        val interval = binding.etIntervalMin.text.toString().toIntOrNull()
        val duration = binding.etDurationSec.text.toString().toIntOrNull()
        val autoMeal = binding.etAutoMealMin.text.toString().toIntOrNull()

        if (base == null || !base.isFinite() || base <= 0 || base > 1_000_000 ||
            otHrs == null || !otHrs.isFinite() || otHrs !in 0.0..168.0 ||
            interval == null || interval !in 1..60 || duration == null || duration !in 5..60 ||
            autoMeal == null || autoMeal !in 0..180
        ) {
            Toast.makeText(this, R.string.invalid_settings, Toast.LENGTH_LONG).show()
            return false
        }

        prefs.baseRate = base
        prefs.otThresholdHours = otHrs
        prefs.peekIntervalMinutes = interval
        prefs.peekDurationSeconds = duration
        prefs.autoDeductMealMinutes = autoMeal
        prefs.forceOvertime = binding.switchForceOt.isChecked
        prefs.textOpacity = binding.sliderOpacity.value
        return true
    }

    private fun setupListeners() {
        binding.btnClockToggle.setOnClickListener {
            val intent = Intent(this, ShiftService::class.java)
            if (prefs.isClockedIn) {
                startService(intent.setAction(ShiftService.ACTION_STOP_SHIFT))
            } else if (saveInputs()) {
                ContextCompat.startForegroundService(this, intent.setAction(ShiftService.ACTION_START_SHIFT))
            }
            renderShiftState()
        }

        binding.btnBreakToggle.setOnClickListener {
            if (!prefs.isClockedIn) return@setOnClickListener
            val action = if (prefs.isOnBreak) {
                ShiftService.ACTION_END_BREAK
            } else {
                ShiftService.ACTION_START_BREAK
            }
            startService(Intent(this, ShiftService::class.java).apply { this.action = action })
            renderShiftState()
        }

        binding.btnTestPeek.setOnClickListener {
            if (!prefs.isClockedIn && !saveInputs()) return@setOnClickListener
            startActivity(Intent(this, LockPeekActivity::class.java).apply {
                putExtra(LockPeekActivity.EXTRA_PREVIEW, true)
            })
        }

        binding.btnPermissions.setOnClickListener {
            openLockScreenPermissions()
        }
    }

    private fun renderShiftState() {
        val snapshot = prefs.snapshot()

        binding.tvLiveAmount.text = snapshot.formattedAmount
        binding.tvLiveAmount.setTextColor(
            Color.parseColor(if (snapshot.isOvertime) "#FBBF24" else "#F1F5F9")
        )

        binding.tvStatusPill.text = when {
            !prefs.isClockedIn -> "Off shift"
            prefs.isOnBreak -> "On break"
            snapshot.isOvertime -> "Overtime"
            else -> "On shift"
        }

        binding.tvElapsed.text = when {
            !prefs.isClockedIn -> "Ready  •  00:00:00"
            prefs.isOnBreak -> "On break  •  ${snapshot.breakFormatted}"
            snapshot.breakFormatted != "00:00:00" -> "${snapshot.paidElapsedFormatted} paid  •  -${snapshot.breakFormatted} unpaid"
            else -> "${snapshot.paidElapsedFormatted} elapsed"
        }

        val otRate = prefs.baseRate * prefs.otMultiplier
        binding.tvRateStatus.text = if (snapshot.isOvertime) {
            String.format(Locale.US, "OVERTIME (+50%%): $%.2f/hr", otRate)
        } else {
            String.format(Locale.US, "Base: $%.2f/hr  |  OT: $%.2f/hr", prefs.baseRate, otRate)
        }
        binding.tvRateStatus.setTextColor(
            Color.parseColor(if (snapshot.isOvertime) "#FBBF24" else "#6EE7B7")
        )

        if (prefs.isClockedIn) {
            binding.btnClockToggle.text = "Clock Out"
            binding.btnClockToggle.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#EF4444"))
            binding.btnClockToggle.setTextColor(Color.WHITE)
        } else {
            binding.btnClockToggle.text = "Clock In"
            binding.btnClockToggle.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#34D399"))
            binding.btnClockToggle.setTextColor(Color.parseColor("#062E22"))
        }

        val settingsEnabled = !prefs.isClockedIn
        with(binding) {
            etBaseRate.isEnabled = settingsEnabled
            etOtHours.isEnabled = settingsEnabled
            etIntervalMin.isEnabled = settingsEnabled
            etDurationSec.isEnabled = settingsEnabled
            etAutoMealMin.isEnabled = settingsEnabled
            switchForceOt.isEnabled = settingsEnabled
            sliderOpacity.isEnabled = settingsEnabled
        }
        binding.btnBreakToggle.visibility = if (prefs.isClockedIn) View.VISIBLE else View.GONE
        binding.btnBreakToggle.text = if (prefs.isOnBreak) "End Break" else "Start Break"
    }

    private fun requestNeededPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun openLockScreenPermissions() {
        val notificationManager = getSystemService(NotificationManager::class.java) ?: return
        if (!notificationManager.areNotificationsEnabled()) {
            openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS, appNotificationSettings = true)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (!nm.canUseFullScreenIntent()) {
                openSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                return
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            if (!am.canScheduleExactAlarms()) {
                openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                return
            }
        }
        Toast.makeText(this, R.string.permissions_ready, Toast.LENGTH_SHORT).show()
    }

    private fun openSettings(action: String, appNotificationSettings: Boolean = false) {
        val intent = if (appNotificationSettings) {
            Intent(action).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        } else {
            Intent(action, Uri.fromParts("package", packageName, null))
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.settings_unavailable, Toast.LENGTH_LONG).show()
        }
    }
}

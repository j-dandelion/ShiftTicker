package com.shiftticker.app

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import java.util.Locale

class ShiftService : Service() {

    companion object {
        const val ACTION_START_SHIFT = "com.shiftticker.app.START_SHIFT"
        const val ACTION_STOP_SHIFT = "com.shiftticker.app.STOP_SHIFT"
        const val ACTION_START_BREAK = "com.shiftticker.app.START_BREAK"
        const val ACTION_END_BREAK = "com.shiftticker.app.END_BREAK"
        const val ACTION_PEEK = "com.shiftticker.app.ACTION_PEEK"

        private const val CHANNEL_ONGOING = "shift_ongoing"
        private const val CHANNEL_PEEK = "shift_peek"
        private const val NOTIF_ONGOING_ID = 1001
        private const val NOTIF_PEEK_ID = 1002
        private const val PEEK_REQ_CODE = 2001
    }

    private lateinit var prefs: ShiftPrefs
    private val handler = Handler(Looper.getMainLooper())
    private var notificationUpdateRunnable: Runnable? = null
    private var isForeground = false

    override fun onCreate() {
        super.onCreate()
        prefs = ShiftPrefs(this)
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_START_SHIFT -> prefs.startShift()
            ACTION_STOP_SHIFT -> prefs.resetShiftSession()
            ACTION_START_BREAK -> prefs.startBreak()
            ACTION_END_BREAK -> prefs.endBreak()
        }

        if (!prefs.isClockedIn) {
            cancelScheduledPeek()
            stopNotificationTicker()
            cancelPeekNotification()
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForeground = false
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val starting = !isForeground
        if (starting) {
            startForegroundCompat()
            isForeground = true
            startNotificationTicker()
        } else if (action == ACTION_START_BREAK || action == ACTION_END_BREAK) {
            refreshOngoingNotification()
        }

        if (prefs.isOnBreak) {
            cancelScheduledPeek()
            cancelPeekNotification()
        } else {
            if (action == ACTION_PEEK) triggerLockPeek()
            if (starting || action == ACTION_END_BREAK || action == ACTION_PEEK) scheduleNextPeek()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopNotificationTicker()
        super.onDestroy()
    }

    private fun startForegroundCompat() {
        val notification = buildOngoingNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ONGOING_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ONGOING_ID, notification)
        }
    }

    private fun startNotificationTicker() {
        stopNotificationTicker()
        val runnable = object : Runnable {
            override fun run() {
                if (prefs.isClockedIn) {
                    refreshOngoingNotification()
                    handler.postDelayed(this, 15_000L)
                }
            }
        }
        notificationUpdateRunnable = runnable
        handler.post(runnable)
    }

    private fun stopNotificationTicker() {
        notificationUpdateRunnable?.let { handler.removeCallbacks(it) }
        notificationUpdateRunnable = null
    }

    private fun refreshOngoingNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ONGOING_ID, buildOngoingNotification())
    }

    private fun buildOngoingNotification(): Notification {
        val snapshot = prefs.snapshot()
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val breakActionIntent = PendingIntent.getService(
            this,
            if (prefs.isOnBreak) 3002 else 3001,
            Intent(this, ShiftService::class.java).apply {
                action = if (prefs.isOnBreak) ACTION_END_BREAK else ACTION_START_BREAK
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val breakActionLabel = if (prefs.isOnBreak) "End Break" else "Start Break"

        val statusText = if (prefs.isOnBreak) {
            "On break  •  ${snapshot.breakFormatted}"
        } else {
            String.format(
                Locale.US,
                "On shift at $%.2f/hr%s",
                snapshot.currentHourlyRate,
                if (snapshot.isOvertime) " (OT)" else ""
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_ONGOING)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle("${snapshot.formattedAmount}  •  ${snapshot.paidElapsedFormatted}")
            .setContentText(statusText)
            .setOngoing(true)
            .setSilent(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setContentIntent(openAppIntent)
            .addAction(0, breakActionLabel, breakActionIntent)
            .build()
    }

    private fun triggerLockPeek() {
        if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (!nm.areNotificationsEnabled()) return

        val peekIntent = PendingIntent.getActivity(
            this,
            PEEK_REQ_CODE + 1,
            Intent(this, LockPeekActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val snapshot = prefs.snapshot()
        val notification = NotificationCompat.Builder(this, CHANNEL_PEEK)
            .setSmallIcon(android.R.drawable.ic_lock_idle_charging)
            .setContentTitle(snapshot.formattedAmount)
            .setContentText(snapshot.paidElapsedFormatted)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setTimeoutAfter(prefs.peekDurationSeconds * 1000L)
            .setContentIntent(peekIntent)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE || nm.canUseFullScreenIntent()) {
            notification.setFullScreenIntent(peekIntent, true)
        }
        nm.notify(NOTIF_PEEK_ID, notification.build())
    }

    private fun cancelPeekNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_PEEK_ID)
    }

    private fun scheduleNextPeek() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAtMs = SystemClock.elapsedRealtime() + prefs.peekIntervalMinutes * 60_000L
        val pendingIntent = peekAlarmPendingIntent()
        val type = AlarmManager.ELAPSED_REALTIME_WAKEUP
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(type, triggerAtMs, pendingIntent)
                return
            }
        } catch (_: SecurityException) {
            // Exact-alarm access may change between the permission check and scheduling.
        }
        alarmManager.setAndAllowWhileIdle(type, triggerAtMs, pendingIntent)
    }

    private fun cancelScheduledPeek() {
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarmManager.cancel(peekAlarmPendingIntent())
    }

    private fun peekAlarmPendingIntent(): PendingIntent {
        val intent = Intent(this, ShiftService::class.java).apply {
            action = ACTION_PEEK
        }
        return PendingIntent.getService(
            this,
            PEEK_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val ongoing = NotificationChannel(
            CHANNEL_ONGOING,
            "Active Shift Ticker",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Shows your live shift earnings on the lock screen."
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        val peek = NotificationChannel(
            CHANNEL_PEEK,
            "Lock Screen Peek",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Silently displays your subtle earnings ticker for 20 seconds."
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        nm.createNotificationChannel(ongoing)
        nm.createNotificationChannel(peek)
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

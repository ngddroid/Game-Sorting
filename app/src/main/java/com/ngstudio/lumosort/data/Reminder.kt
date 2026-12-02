package com.ngstudio.lumosort.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.ngstudio.lumosort.MainActivity
import com.ngstudio.lumosort.R
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Opt-in daily reminder (Settings → Daily reminder). Fires once a day around [HOUR]:00 local time,
 * fully on-device (AlarmManager, no network), and stays quiet if a daily challenge is already done today.
 */
object Reminder {
    const val HOUR = 19
    private const val CHANNEL = "daily"
    private const val NOTIFICATION_ID = 7001
    private const val ACTION_FIRE = "com.ngstudio.lumosort.REMINDER"

    fun needsPermission(ctx: Context) = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    /** Schedules (or cancels) the alarm to match the current setting. Safe to call any time. */
    fun sync(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        am.cancel(pi)
        if (!Store.settings.reminder) return
        val zone = ZoneId.systemDefault()
        var at = LocalDate.now().atTime(LocalTime.of(HOUR, 0)).atZone(zone)
        if (!at.toInstant().isAfter(java.time.Instant.now())) at = at.plusDays(1)
        // inexact on purpose: no exact-alarm permission needed and it is kinder to the battery
        am.setInexactRepeating(AlarmManager.RTC, at.toInstant().toEpochMilli(), AlarmManager.INTERVAL_DAY, pi)
    }

    private fun pending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(ctx, 0, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    internal fun fire(ctx: Context) {
        if (!Store.settings.reminder || needsPermission(ctx)) return
        if (Store.daily.anyDone(LocalDate.now())) return   // already played today: no nudge
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val streak = Store.daily.streak()
        val body = if (streak > 0) ctx.getString(R.string.reminder_body_streak, streak) else ctx.getString(R.string.reminder_body)
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_star)
            .setColor(0xFFFFC93C.toInt())
            .setContentTitle(ctx.getString(R.string.reminder_title))
            .setContentText(body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(NOTIFICATION_ID, n) }
    }
}

/** Alarm target; also re-arms the alarm after a reboot or app update (alarms do not survive those). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Reminder.sync(ctx)
            else -> Reminder.fire(ctx)
        }
    }
}

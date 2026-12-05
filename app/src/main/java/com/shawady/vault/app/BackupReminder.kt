package com.shawady.vault.app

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

/**
 * Weekly local reminder for the encrypted backup. No network: the alarm only shows a notification
 * on this device, and tapping it opens the app on the backup row.
 */
object BackupReminder {
    const val CHANNEL = "backup_reminder"
    private const val WEEK_MS = 7L * 24 * 3600 * 1000

    fun ensureChannel(ctx: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "تذكير النسخة الاحتياطية", NotificationManager.IMPORTANCE_DEFAULT)
            ch.description = "إشعار أسبوعي لو النسخة المشفرة بقالها فترة ما اتعملتش"
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    fun canNotify(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun schedule(ctx: Context, enabled: Boolean) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx)
        if (!enabled) {
            am.cancel(pi)
            return
        }
        ensureChannel(ctx)
        // Inexact weekly alarm: Android may shift it a little, which is fine for a reminder.
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + WEEK_MS, WEEK_MS, pi)
    }

    /** Shows the reminder if the last backup is old enough; called by the alarm. */
    fun fire(ctx: Context) {
        val prefs = AppPrefs(ctx)
        if (!prefs.driveReminder) return
        val last = maxOf(prefs.lastDriveMs, prefs.lastExportMs)
        val ageDays = if (last == 0L) 99L else (System.currentTimeMillis() - last) / (24 * 3600 * 1000)
        if (ageDays < 7) return
        if (!canNotify(ctx)) return
        ensureChannel(ctx)
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("وقت النسخة الاحتياطية")
            .setContentText(if (last == 0L) "ما اتعملتش نسخة مشفرة قبل كده" else "بقالك $ageDays يوم من غير نسخة جديدة")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(4101, n)
        } catch (e: SecurityException) {
        }
    }

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, BackupReminderReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

class BackupReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        BackupReminder.fire(ctx)
        // Keep the weekly cadence even after a reboot.
        if (AppPrefs(ctx).driveReminder) BackupReminder.schedule(ctx, true)
    }
}

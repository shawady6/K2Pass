package com.shawady.vault.app

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat

/**
 * Process-wide auto-lock.
 *
 * [Session] lives as long as the process, but the auto-lock timer used to live in [MainActivity] only.
 * If the activity was destroyed while the process stayed alive (Back button, memory pressure), the next
 * [MainActivity] instance started with a fresh timer and showed the still-unlocked vault without asking
 * for anything, however long the app had been away. This class tracks, for the whole process, when the
 * last activity went out of sight and locks [Session] before a new [MainActivity] instance is created
 * if the user's auto-lock delay has passed. It also locks on screen-off even when no activity exists.
 *
 * A live (stopped, not destroyed) [MainActivity] keeps handling its own expiry in onStart: it has to
 * reset its screen state as well, so this class deliberately does not touch that case.
 */
class K2PassApp : Application() {

    private var started = 0
    /** elapsedRealtime when the last activity stopped (not for rotation); 0 = the app is visible / never hidden. */
    private var hiddenAt = 0L

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Session.lock() }
    }

    override fun onCreate() {
        super.onCreate()
        // Drive backup is inert until a client id is compiled in (K2_DRIVE_CLIENT_ID).
        com.shawady.vault.drive.DriveConfig.clientId = BuildConfig.K2_DRIVE_CLIENT_ID
        BackupReminder.ensureChannel(this)
        BackupReminder.schedule(this, AppPrefs(this).driveReminder)
        // LAN sync keeps serving after a restart if the user had it on.
        if (AppPrefs(this).lanSyncOn) runCatching { SyncService.start(this) }
        ContextCompat.registerReceiver(
            this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
                // Runs before MainActivity.onCreate, whose computeScreen() decides between Vault and Unlock.
                if (activity is MainActivity) lockIfExpired()
            }

            override fun onActivityStarted(activity: Activity) {
                if (started++ == 0) hiddenAt = 0L
            }

            override fun onActivityStopped(activity: Activity) {
                started = (started - 1).coerceAtLeast(0)
                if (started == 0 && !activity.isChangingConfigurations) hiddenAt = SystemClock.elapsedRealtime()
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun lockIfExpired() {
        val t = hiddenAt
        if (t == 0L || !Session.unlocked) return
        if (SystemClock.elapsedRealtime() - t > AppPrefs(this).autoLockMs) Session.lock()
    }
}

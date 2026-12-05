package com.shawady.vault.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.shawady.vault.core.LanSyncServer

/**
 * Keeps the local-network sync endpoint alive while the user has sync enabled, instead of only while
 * the settings screen is open (which is why auto-sync used to stop silently).
 *
 * The service serves the vault file exactly as stored (encrypted) and advertises it over mDNS.
 */
class SyncService : Service() {
    private var server: LanSyncServer? = null
    private var discovery: LanDiscovery? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        start()
        return START_STICKY
    }

    private fun start() {
        ensureChannel()
        startForeground(NOTIF_ID, notification())
        if (server != null) return
        val store = VaultStore(this)
        val s = LanSyncServer(
            { LanSecrets.list(this).map { Base64.decode(it, Base64.URL_SAFE) } },
            { runCatching { store.rawJson() }.getOrNull() },
            { ev ->
            lastEvent = ev
                lastEventAt = System.currentTimeMillis()
            },
            // A peer pushed its vault: merge it (needs the vault open; otherwise we refuse).
            { json -> LanSyncOps.mergeIncoming(store, json) },
        )
        port = s.start(8765)
        server = s
        discovery = LanDiscovery(this).also { d -> d.start(port) { } }
        running = true
    }

    override fun onDestroy() {
        runCatching { discovery?.stop() }
        runCatching { server?.stop() }
        discovery = null; server = null; running = false
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "المزامنة المحلية", NotificationManager.IMPORTANCE_LOW)
            ch.description = "بتخلي الجهاز التاني يلاقي الخزنة على نفس الشبكة"
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("المزامنة المحلية شغالة")
            .setContentText("شغالة على المنفذ $port — الخزنة بتتبعت مشفرة بس")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val CHANNEL = "lan_sync"
        const val NOTIF_ID = 4200
        const val ACTION_STOP = "k2.sync.stop"

        @Volatile var running = false
        @Volatile var port = 0
        @Volatile var lastEvent = ""
        @Volatile var lastEventAt = 0L

        fun start(ctx: Context) {
            AppPrefs(ctx).lanSyncOn = true
            ContextCompat.startForegroundService(ctx, Intent(ctx, SyncService::class.java))
        }

        fun stop(ctx: Context) {
            AppPrefs(ctx).lanSyncOn = false
            runCatching { ctx.startService(Intent(ctx, SyncService::class.java).setAction(ACTION_STOP)) }
        }
    }
}

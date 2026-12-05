package com.shawady.vault.app

import android.content.Context

/** User-configurable settings (not secret). */
class AppPrefs(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("k2_settings", Context.MODE_PRIVATE)

    /** Pairing secrets (base64url, 32 bytes each) of computers whose browser extension may pull the encrypted vault. */
    val lanSecrets: List<String>
        get() = (p.getString("lan_secrets", "") ?: "").split(',').filter { it.length == 43 }

    fun addLanSecret(s: String) {
        val l = (lanSecrets + s).distinct().takeLast(5)
        p.edit().putString("lan_secrets", l.joinToString(",")).apply()
    }

    /** Windows app to push the vault to: "<secret>@<ip>:<port>" (from its pairing QR). */
    var pcTarget: String
        get() = p.getString("pc_target", "") ?: ""
        set(v) { p.edit().putString("pc_target", v).apply() }

    /** Last automatic PC sync: epoch ms (0 = never) and a short result text. */
    var pcSyncMs: Long
        get() = p.getLong("pc_sync_ms", 0L)
        set(v) { p.edit().putLong("pc_sync_ms", v).apply() }
    var pcSyncNote: String
        get() = p.getString("pc_sync_note", "") ?: ""
        set(v) { p.edit().putString("pc_sync_note", v).apply() }

    fun clearLanSecrets() { p.edit().remove("lan_secrets").apply() }

    var autoLockMs: Long
        get() = p.getLong("auto_lock_ms", 60_000L)
        set(v) { p.edit().putLong("auto_lock_ms", v).apply() }

    /** 0 = never clear. */
    var clipClearSec: Int
        get() = p.getInt("clip_clear_sec", 20)
        set(v) { p.edit().putInt("clip_clear_sec", v).apply() }

    var blockScreens: Boolean
        get() = p.getBoolean("block_screens", true)
        set(v) { p.edit().putBoolean("block_screens", v).apply() }

    /** Epoch ms of the last encrypted export (0 = never). Drives the backup reminder. */
    var lastExportMs: Long
        get() = p.getLong("last_export", 0L)
        set(v) { p.edit().putLong("last_export", v).apply() }

    var backupSnoozeUntilMs: Long
        get() = p.getLong("backup_snooze", 0L)
        set(v) { p.edit().putLong("backup_snooze", v).apply() }

    /** LAN sync keeps running in a foreground service once the user turns it on. */
    var lanSyncOn: Boolean
        get() = p.getBoolean("lan_sync_on", false)
        set(v) { p.edit().putBoolean("lan_sync_on", v).apply() }

    /** Drive backup is opt-in and off until the user connects an account. */
    var driveEnabled: Boolean
        get() = p.getBoolean("drive_enabled", false)
        set(v) { p.edit().putBoolean("drive_enabled", v).apply() }

    /** Weekly local notification. Off until the user turns it on (and grants notifications). */
    var driveReminder: Boolean
        get() = p.getBoolean("drive_reminder", false)
        set(v) { p.edit().putBoolean("drive_reminder", v).apply() }

    /** Epoch ms of the last successful Drive upload (0 = never). */
    var lastDriveMs: Long
        get() = p.getLong("drive_last", 0L)
        set(v) { p.edit().putLong("drive_last", v).apply() }

    /** Short result text of the last Drive attempt, shown in settings. */
    var driveNote: String
        get() = p.getString("drive_note", "") ?: ""
        set(v) { p.edit().putString("drive_note", v).apply() }

    var copyTotp: Boolean
        get() = p.getBoolean("copy_totp", true)
        set(v) { p.edit().putBoolean("copy_totp", v).apply() }

    /** One domain (or androidapp://package) per line: autofill and save prompts are disabled there. */
    var blockedDomains: String
        get() = p.getString("blocked", "") ?: ""
        set(v) { p.edit().putString("blocked", v).apply() }

    fun isBlocked(domain: String?, pkg: String?): Boolean {
        val list = blockedDomains.lines().map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (list.isEmpty()) return false
        val base = domain?.takeIf { it.isNotBlank() }?.let { baseDomain(it) }
        return list.any { b ->
            val isApp = b.startsWith("androidapp://")
            if (isApp) pkg != null && pkg.lowercase() == b.removePrefix("androidapp://")
            else base != null && base == baseDomain(b.removePrefix("https://").removePrefix("http://").substringBefore('/'))
        }
    }
}

package com.shawady.vault.app

import android.app.Activity
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.shawady.vault.core.LanPushClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Private IPv4 addresses of this phone (Wi-Fi first). Empty when not on a local network. */
private fun localIps(): List<String> =
    try {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress }.map { it.hostAddress!! }
    } catch (_: Exception) {
        emptyList()
    }

/** A new 32-byte pairing secret, base64url without padding (the format the QR and the PC app use). */
private fun newSecret(): String {
    val b = ByteArray(32)
    SecureRandom().nextBytes(b)
    return Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}

/**
 * Local-network sync screen.
 *
 * Sync runs in [SyncService] so it survives leaving this screen (it used to stop here, which silently
 * broke auto-sync). This card is the control panel: start/stop, show this device's pairing code, scan
 * another device's code, see devices found over mDNS, and sync now.
 */
@Composable
fun LanSyncSection(rawVault: () -> String?, prefs: AppPrefs) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    var running by remember { mutableStateOf(SyncService.running) }
    var port by remember { mutableStateOf(SyncService.port) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf<List<LanDiscovery.Device>>(emptyList()) }
    var codeDialog by remember { mutableStateOf<String?>(null) }
    var pcTarget by remember { mutableStateOf(prefs.pcTarget) }
    val discovery = remember { LanDiscovery(ctx) }

    fun keepOn(on: Boolean) {
        val w = (ctx as? Activity)?.window ?: return
        if (on) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    LaunchedEffect(running) {
        discovery.start(if (running) port else 0) { devices = it }
    }
    DisposableEffect(Unit) { onDispose { discovery.stop() } }

    /** Sync with one peer: pull, three-way merge, push back. */
    fun syncWith(host: String, p: Int, secretB64: String, label: String, legacy: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            val out = withContext(Dispatchers.IO) {
                LanSyncOps.syncNow(ctx, VaultStore(ctx), host, p, LanSyncOps.secretBytes(secretB64), legacy)
            }
            busy = false
            status = "$label: ${out.message}"
        }
    }

    fun syncBest(): Boolean {
        val secs = LanSecrets.list(ctx)
        if (secs.isEmpty()) {
            status = "مفيش جهاز مربوط. امسح كود الربط من الجهاز التاني الأول."
            return false
        }
        // 1) the Windows app we already push to, 2) any discovered device, 3) anything we know
        val target = PcAutoSync.parse(pcTarget)
        val dev = devices.firstOrNull { it.port > 0 }
        when {
            target != null -> syncWith(
                target.second.first().first,
                target.second.first().second,
                pcTarget.substringBefore('@'),
                "الكمبيوتر",
                // The Windows app still answers without a signature; it is the peer the user paired
                // by hand, so it is the one legacy exception.
                legacy = true,
            )
            dev != null -> syncWith(dev.host, dev.port, secs.last(), dev.name)
            else -> {
                status = "مفيش جهاز ظاهر على الشبكة. اتأكد إن التطبيق شغال على الجهاز التاني ونفس الواي فاي."
                return false
            }
        }
        return true
    }

    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        val c = r.contents ?: return@rememberLauncherForActivityResult
        val m = Regex("^k2pair://([A-Za-z0-9_-]{43})(?:@(.+))?$").find(c.trim())
        if (m == null) {
            status = "الكود ده مش كود ربط من K2Pass."
            return@rememberLauncherForActivityResult
        }
        val hosts = m.groupValues[2]
        if (hosts.isNotEmpty()) {
            val ok = hosts.split(',').all { a ->
                val mm = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3}):(\\d{2,5})$").find(a) ?: return@all false
                val o = mm.groupValues.drop(1).take(4).map { it.toInt() }
                o.all { it <= 255 } && (o[0] == 10 || (o[0] == 192 && o[1] == 168) || (o[0] == 172 && o[1] in 16..31))
            }
            if (!ok) {
                status = "عنوان الجهاز مش على شبكة محلية."
                return@rememberLauncherForActivityResult
            }
            pcTarget = "${m.groupValues[1]}@$hosts"
            prefs.pcTarget = pcTarget
            LanSecrets.add(ctx, m.groupValues[1])
            status = "اتربط بالكمبيوتر ✔"
        } else {
            LanSecrets.add(ctx, m.groupValues[1])
            status = "اتربط ✔ — دوس «زامن دلوقتي»."
        }
    }

    K2GroupHeader("المزامنة المحلية")
    K2Group {
        K2Row(
            title = if (running) "شغالة" else "متوقفة",
            subtitle = if (running) "منفذ $port — أي جهاز مربوط على نفس الواي فاي يقدر يزامن" else "شغّلها عشان الأجهزة تلاقي بعضها",
            leading = { IconTile(K2Icons.Sync, if (running) K2.Success else K2.Dim) },
            trailing = { K2Chevron() },
            onClick = {
                if (running) {
                    SyncService.stop(ctx)
                    running = false
                    keepOn(false)
                } else {
                    if (localIps().isEmpty()) {
                        status = "مفيش شبكة محلية. وصّل الموبايل بنفس الواي فاي."
                    } else {
                        SyncService.start(ctx)
                        running = true
                        port = SyncService.port
                        keepOn(true)
                        status = "المزامنة شغالة. سيبها مفتوحة في الخلفية."
                    }
                }
            },
        )
        K2Divider()
        K2Row(
            title = "زامن دلوقتي",
            subtitle = if (busy) "جاري التزامن…" else "سحب + دمج + رفع",
            leading = { IconTile(K2Icons.Sync, K2.Cyan) },
            trailing = { K2Chevron() },
            onClick = { if (!syncBest()) Unit },
        )
        K2Divider()
        K2Row(
            title = "اعرض كود الربط",
            subtitle = "امسحه من الجهاز التاني عشان يتوثق",
            leading = { IconTile(K2Icons.Key, K2.Primary) },
            trailing = { K2Chevron() },
            onClick = {
                val ips = localIps()
                if (ips.isEmpty()) {
                    status = "مفيش شبكة محلية."
                } else {
                    val secret = newSecret()
                    LanSecrets.add(ctx, secret)
                    if (!running) {
                        SyncService.start(ctx)
                        running = true
                        port = SyncService.port
                    }
                    val p = if (port > 0) port else 8765
                    codeDialog = "k2pair://$secret@" + ips.joinToString(",") { "$it:$p" }
                }
            },
        )
        K2Divider()
        K2Row(
            title = "امسح كود جهاز",
            subtitle = "موبايل تاني أو تطبيق الكمبيوتر",
            leading = { IconTile(K2Icons.Scan, K2.Cyan) },
            trailing = { K2Chevron() },
            onClick = {
                scan.launch(
                    ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        .setPrompt("وجّه الكاميرا على كود الربط").setBeepEnabled(false).setOrientationLocked(false),
                )
            },
        )
    }

    if (devices.isNotEmpty()) {
        K2GroupHeader("أجهزة قريبة (${devices.size})")
        K2Group {
            devices.forEachIndexed { i, d ->
                if (i > 0) K2Divider()
                K2Row(
                    title = d.name,
                    subtitle = "${d.host}:${d.port}",
                    leading = { IconTile(K2Icons.Laptop, K2.Primary) },
                    trailing = { K2Chevron() },
                    onClick = {
                        val secs = LanSecrets.list(ctx)
                        if (secs.isEmpty()) status = "امسح كود الربط بتاع الجهاز ده الأول."
                        else syncWith(d.host, d.port, secs.last(), d.name)
                    },
                )
            }
        }
    }

    if (pcTarget.isNotEmpty() && prefs.pcSyncNote.isNotEmpty()) {
        val when_ = if (prefs.pcSyncMs > 0) " (" + SimpleDateFormat("d/M HH:mm", Locale.getDefault()).format(Date(prefs.pcSyncMs)) + ")" else ""
        Text(
            "المزامنة التلقائية: ${prefs.pcSyncNote}$when_",
            style = K2Type.Caption, color = K2.Dim,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
    if (status.isNotEmpty()) {
        Text(status, style = K2Type.Caption, color = if (status.contains("✔")) K2.Success else K2.Dim, modifier = Modifier.padding(horizontal = 4.dp))
    }
    if (LanSecrets.list(ctx).isNotEmpty() || pcTarget.isNotEmpty()) {
        Box(Modifier.padding(horizontal = 4.dp)) {
            K2TextAction("إلغاء ربط كل الأجهزة", danger = true, onClick = {
                SyncService.stop(ctx)
                running = false
                LanSecrets.clear(ctx)
                prefs.clearLanSecrets()
                prefs.pcTarget = ""
                pcTarget = ""
                status = "اتلغى الربط مع كل الأجهزة."
            })
        }
    }

    codeDialog?.let { payload ->
        val bmp: Bitmap? = remember(payload) {
            runCatching { BarcodeEncoder().encodeBitmap(payload, BarcodeFormat.QR_CODE, 640, 640) }.getOrNull()
        }
        AlertDialog(
            onDismissRequest = { codeDialog = null },
            containerColor = K2.Card,
            titleContentColor = K2.Text,
            textContentColor = K2.Dim,
            title = { Text("كود الربط", style = K2Type.RowTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(K2.M), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "كود الربط",
                            modifier = Modifier.size(220.dp).padding(4.dp),
                        )
                    } else {
                        Text("تعذّر توليد الكود", color = K2.Danger)
                    }
                    Text(
                        "امسح الكود من الجهاز التاني. الكود بيحتوي مفتاح الربط مرة واحدة — متصورهوش ولا تبعته لحد.",
                        style = K2Type.Caption, textAlign = TextAlign.Center,
                    )
                    Text(payload.substringBefore('@'), style = K2Type.Mono.copy(fontSize = 10.sp), color = K2.Dim)
                }
            },
            confirmButton = { TextButton(onClick = { codeDialog = null }) { Text("تم", color = K2.Primary) } },
        )
    }
}

/**
 * Keeps the paired Windows app in step: a few seconds after every save the vault is pushed to the PC
 * and the PC's merged vault is pulled back and merged in. Silent when the PC is off or unreachable;
 * the last result is kept in prefs.
 */
object PcAutoSync {
    private val ui = Handler(Looper.getMainLooper())
    private var job: Runnable? = null

    /** Parses "<secret>@ip:port,ip:port" into (secret bytes, addresses). */
    fun parse(target: String): Pair<ByteArray, List<Pair<String, Int>>>? {
        val m = Regex("^([A-Za-z0-9_-]{43})@(.+)$").find(target) ?: return null
        val secret = Base64.decode(m.groupValues[1], Base64.URL_SAFE)
        val addrs = m.groupValues[2].split(',').mapNotNull { a ->
            a.substringBefore(':').takeIf { it.isNotEmpty() }?.let { it to (a.substringAfter(':').toIntOrNull() ?: 8766) }
        }
        return secret to addrs
    }

    /** Call from the UI thread after a save. [onMerged] runs on the UI thread when the PC contributed something new. */
    fun schedule(prefs: AppPrefs, store: VaultStore, onMerged: () -> Unit) {
        if (prefs.pcTarget.isEmpty()) return
        job?.let { ui.removeCallbacks(it) }
        val r = Runnable { Thread { run(prefs, store, onMerged) }.start() }
        job = r
        ui.postDelayed(r, 4000)
    }

    fun run(prefs: AppPrefs, store: VaultStore, onMerged: () -> Unit): String {
        val ctx = store.appContext()
        val (secret, addrs) = parse(prefs.pcTarget) ?: return "no target"
        var note = "الكمبيوتر مش متاح (مقفول أو الجدار الناري)"
        for (a in addrs) {
            // The PC speaks the older protocol: it does not sign responses, so it is a legacy peer.
            val out = LanSyncOps.syncNow(ctx, store, a.first, a.second, secret, allowLegacy = true)
            if (out.ok) {
                note = if (out.changed) "تمت المزامنة مع الكمبيوتر (فيه تحديثات)" else "تمت المزامنة مع الكمبيوتر"
                if (out.changed) ui.post(onMerged)
                break
            }
            note = out.message
        }
        prefs.pcSyncNote = note
        if (note.startsWith("تمت")) prefs.pcSyncMs = System.currentTimeMillis()
        return note
    }
}

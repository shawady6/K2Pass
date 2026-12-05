package com.shawady.vault.app

import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.RowScope
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.os.Build
import com.shawady.vault.drive.DriveBackup
import com.shawady.vault.drive.DriveConnect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.shawady.vault.core.BiometricUnlock
import com.shawady.vault.core.Entry
import com.shawady.vault.core.Totp
import com.shawady.vault.core.VaultCrypto
import com.shawady.vault.core.VaultData
import com.shawady.vault.core.VaultMerge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Tab { Vault, Generator, Tools, Settings }

sealed interface Screen {
    data object Setup : Screen
    data object Unlock : Screen
    data object Vault : Screen
    data class Edit(val entry: Entry?, val newType: String = "login", val prefill: Entry? = null) : Screen
    data class View(val entry: Entry) : Screen
    data object Health : Screen
    data object Fix : Screen
}

class MainActivity : FragmentActivity() {

    private val store by lazy { VaultStore(applicationContext) }
    private val prefs by lazy { AppPrefs(applicationContext) }
    private val pinStore by lazy { PinStore(applicationContext) }

    private var screen by mutableStateOf<Screen>(Screen.Unlock)
    private var tab by mutableStateOf(Tab.Vault)
    private var addDialog by mutableStateOf(false)
    private var entries by mutableStateOf<List<Entry>>(emptyList())
    private var folders by mutableStateOf<List<Entry>>(emptyList())
    /** Vault section/folder currently open ("" = root). Lives here so View/Edit → back returns to the same folder. */
    private var vaultFilter by mutableStateOf("")
    /** 0 = name, 1 = last modified (newest first), 2 = last used (newest first). */
    private var vaultSort by mutableStateOf(0)
    private var message by mutableStateOf<String?>(null)
    private var pendingRemote by mutableStateOf<VaultCrypto.VaultFile?>(null)
    private var resumeTick by mutableStateOf(0)
    private var backgroundedAt = 0L
    private var needMasterForExport by mutableStateOf(false)
    private var trashTarget by mutableStateOf<Entry?>(null)
    private var pinDialog by mutableStateOf(false)

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { lockNow() }
    }

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri != null) {
                try {
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(store.rawJson().toByteArray(Charsets.UTF_8)) }
                    prefs.lastExportMs = System.currentTimeMillis()
                    message = "اتصدّر الملف المشفر. انقله للجهاز التاني وامسح النسخة بعد الاستيراد."
                } catch (e: Exception) {
                    message = "فشل التصدير"
                }
            }
        }

    private val importFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    store.importRaw(readText(uri))
                    screen = Screen.Unlock
                } catch (e: Exception) {
                    message = "الملف غير صالح"
                }
            }
        }

    private val mergeLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    handleMerge(readText(uri))
                } catch (e: Exception) {
                    message = "فشل قراءة الملف"
                }
            }
        }

    private val importEntriesLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    doImport(readText(uri))
                } catch (e: Exception) {
                    message = "فشل قراءة الملف"
                }
            }
        }

    private val exportCsvLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) {
                try {
                    val list = Session.data?.entries?.filter { !it.deleted && it.trashedAt == 0L && it.type != Folders.TYPE } ?: emptyList()
                    contentResolver.openOutputStream(uri, "wt")?.use { it.write(Importer.toCsv(list).toByteArray(Charsets.UTF_8)) }
                    message = "اتصدّر ${list.size} عنصر كنص عادي غير مشفر. امسح الملف أول ما تخلص!"
                } catch (e: Exception) {
                    message = "فشل التصدير"
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Status bar (clock, battery, camera cut-out) and nav bar take the app's own colour: draw edge-to-edge with light icons.
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        applyScreenFlag()
        ContextCompat.registerReceiver(
            this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        screen = computeScreen()
        refreshEntries()
        Session.onSaved = { PcAutoSync.schedule(prefs, store) { refreshEntries() } }
        setContent { AppTheme { Root() } }
    }

    override fun onDestroy() {
        Session.onSaved = null
        unregisterReceiver(screenOff)
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        if (Session.unlocked && backgroundedAt != 0L &&
            SystemClock.elapsedRealtime() - backgroundedAt > prefs.autoLockMs
        ) {
            lockNow()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleDriveRedirect(intent)
    }

    /** The browser returns through the OAuth redirect scheme; nothing else in the app handles that URI. */
    private fun handleDriveRedirect(intent: Intent?): Boolean {
        val data = intent?.data ?: return false
        return try {
            if (DriveConnect.complete(this, data)) {
                prefs.driveEnabled = true
                prefs.driveNote = "متوصل بدرايف"
                message = "اتوصل درايف. اضغط «نسخ الآن» عشان ترفع أول نسخة."
                resumeTick++
                true
            } else {
                false
            }
        } catch (e: Exception) {
            message = "فشل توثيق درايف: " + (e.message ?: "خطأ غير معروف")
            false
        }
    }

    override fun onResume() {
        super.onResume()
        handleDriveRedirect(intent)
        resumeTick++
        applyScreenFlag()
        // The autofill "add account" page may have saved a new entry while the app was open.
        if (Session.unlocked) refreshEntries()
    }

    // ---------- state helpers ----------

    private fun computeScreen(): Screen = when {
        !store.exists() -> Screen.Setup
        Session.unlocked -> Screen.Vault
        else -> Screen.Unlock
    }

    /**
     * The fix-now wizard only replaces the stored password after the user confirms the site took
     * the new one. The old value is kept in history, so this is always reversible from the editor.
     */
    private fun applyFixedPassword(e: Entry, newPass: String) {
        val d = Session.data ?: return
        val now = System.currentTimeMillis()
        val cur = d.entries.firstOrNull { it.id == e.id } ?: return
        if (newPass.isBlank() || cur.password == newPass) return
        val hist = (listOf(cur.copy(history = emptyList())) + cur.history).take(20)
        val ne = cur.copy(password = newPass, updatedAt = now, lastUsedAt = now, history = hist)
        Session.persist(store, VaultData(d.entries.filter { it.id != ne.id } + ne))
        message = "اتحفظ الباسورد الجديد لـ ${cur.title}"
    }

    /** Records "last used" for sorting. Throttled to once a minute per item so opening items stays cheap. */
    private fun touchEntry(e: Entry) {
        val d = Session.data ?: return
        val now = System.currentTimeMillis()
        val cur = d.entries.firstOrNull { it.id == e.id } ?: return
        if (cur.lastUsedAt > 0L && now - cur.lastUsedAt < 60_000L) return
        Session.persist(store, VaultData(d.entries.map { if (it.id == e.id) it.copy(lastUsedAt = now) else it }))
    }

    private fun refreshEntries() {
        folders = Folders.list(Session.data?.entries)
        entries = Session.data?.entries
            ?.filter { !it.deleted && it.type != Folders.TYPE }
            ?.sortedBy { it.title.lowercase() }
            ?: emptyList()
    }

    @Suppress("DEPRECATION")
    private fun applyScreenFlag() {
        if (prefs.blockScreens) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun tombstone(e: Entry, now: Long) = e.copy(
        username = "", password = "", notes = "", totpSecret = null, deleted = true, updatedAt = now,
        history = emptyList(), extra = emptyMap(), trashedAt = 0L, favorite = false,
    )

    /** Items that stayed in the trash for more than 30 days become tombstones. */
    private fun purgeTrash() {
        val d = Session.data ?: return
        val now = System.currentTimeMillis()
        val limit = 30L * 24 * 3600 * 1000
        var changed = false
        val list = d.entries.map { e ->
            if (!e.deleted && e.trashedAt > 0L && now - e.trashedAt > limit) {
                changed = true
                tombstone(e, now)
            } else {
                e
            }
        }
        if (changed) Session.persist(store, VaultData(list))
    }

    private fun lockNow() {
        Session.lock()
        vaultFilter = ""
        entries = emptyList()
        pendingRemote = null
        if (store.exists()) screen = Screen.Unlock
    }

    private fun readText(uri: Uri): String =
        contentResolver.openInputStream(uri)!!.use { String(it.readBytes(), Charsets.UTF_8) }

    /** Folders created from the folder picker inside the editor; stored only if the saved entry uses one. */
    private val editFolders = mutableListOf<Entry>()

    private fun saveEntry(e: Entry) {
        val d = Session.data ?: return
        val add = editFolders.filter { Folders.catOf(it) == e.category }
        editFolders.clear()
        Session.persist(store, VaultData(d.entries.filter { it.id != e.id } + add + e))
        refreshEntries()
        screen = Screen.Vault
    }

    private fun exportName() = "k2pass-" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".vault"

    private fun moveToCategory(ids: List<String>, cat: String) {
        val d = Session.data ?: return
        val now = System.currentTimeMillis()
        val set = ids.toHashSet()
        Session.persist(store, VaultData(d.entries.map { if (it.id in set && it.category != cat) it.copy(category = cat, updatedAt = now) else it }))
        refreshEntries()
        message = "اتنقل ${ids.size} عنصر"
    }

    private fun createFolder(name: String) {
        val d = Session.data ?: return
        val f = Entry(id = java.util.UUID.randomUUID().toString(), title = name, username = "", password = "",
            updatedAt = System.currentTimeMillis(), type = Folders.TYPE)
        Session.persist(store, VaultData(d.entries + f)); refreshEntries()
    }

    private fun renameFolder(f: Entry, name: String) {
        val d = Session.data ?: return
        Session.persist(store, VaultData(d.entries.filter { it.id != f.id } + f.copy(title = name, updatedAt = System.currentTimeMillis())))
        refreshEntries()
    }

    private fun deleteFolder(f: Entry) {
        val d = Session.data ?: return
        val now = System.currentTimeMillis()
        val key = Folders.catOf(f)
        val moved = d.entries.map { if (!it.deleted && it.category == key) it.copy(category = "other", updatedAt = now) else it }
        Session.persist(store, VaultData(moved.filter { it.id != f.id } + tombstone(f, now)))
        refreshEntries()
    }

    /** Edit-screen delete = move to trash (restorable for 30 days). */
    private fun trashEntry(e: Entry) {
        val now = System.currentTimeMillis()
        saveEntry(e.copy(trashedAt = now, updatedAt = now, favorite = false))
        message = "اتنقل لسلة المهملات (30 يوم)"
    }

    private fun restoreEntry(e: Entry) {
        val d = Session.data ?: return
        Session.persist(store, VaultData(d.entries.filter { it.id != e.id } + e.copy(trashedAt = 0L, updatedAt = System.currentTimeMillis())))
        refreshEntries()
    }

    private fun eraseEntry(e: Entry) {
        val d = Session.data ?: return
        Session.persist(store, VaultData(d.entries.filter { it.id != e.id } + tombstone(e, System.currentTimeMillis())))
        refreshEntries()
    }

    private fun toggleFavorite(e: Entry) {
        val d = Session.data ?: return
        Session.persist(store, VaultData(d.entries.filter { it.id != e.id } + e.copy(favorite = !e.favorite, updatedAt = System.currentTimeMillis())))
        refreshEntries()
    }

    private fun doImport(text: String) {
        val d = Session.data ?: return
        val res = try {
            Importer.parse(text, System.currentTimeMillis())
        } catch (e: Exception) {
            message = e.message ?: "تعذر قراءة الملف"
            return
        }
        fun key(e: Entry) = Triple(e.url.lowercase().trimEnd('/'), e.username, e.password)
        val seen = d.entries.filter { !it.deleted && it.type == "login" }.map { key(it) }.toHashSet()
        val fresh = res.entries.filter { it.type != "login" || seen.add(key(it)) }
        if (fresh.isNotEmpty()) {
            Session.persist(store, VaultData(d.entries + fresh))
            refreshEntries()
        }
        message = "اتضاف ${fresh.size} عنصر، اتخطى ${res.entries.size - fresh.size} مكرر. امسح ملف الاستيراد (غير مشفر)!"
    }

    // ---------- manual sync ----------

    private fun handleMerge(text: String) {
        val local = Session.data
        val k = Session.keyCopy()
        if (local == null || k == null) {
            message = "الخزنة اتقفلت. افتحها وجرب تاني."
            return
        }
        val remote = try {
            VaultCrypto.VaultFile.fromJson(text)
        } catch (e: Exception) {
            k.fill(0)
            message = "الملف غير صالح"
            return
        }
        val remoteData = try {
            VaultData.fromBytes(VaultCrypto.readPayload(remote, k))
        } catch (e: Exception) {
            null
        } finally {
            k.fill(0)
        }
        if (remoteData != null) applyMerge(local, remoteData) else pendingRemote = remote
    }

    private fun applyMerge(local: VaultData, remote: VaultData) {
        val merged = VaultMerge.merge(local, remote)
        Session.persist(store, merged)
        refreshEntries()
        message = "تم الدمج (${entries.size} حساب). صدّر الملف وانقله للجهاز التاني عشان يتطابقوا."
    }

    // ---------- UI ----------

    @Composable
    private fun Root() {
        BackHandler(enabled = screen is Screen.Edit || screen is Screen.Health || screen is Screen.View) {
            val cur = screen
            screen = if (cur is Screen.Edit && cur.entry != null) Screen.View(cur.entry) else Screen.Vault
        }
        Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Column(Modifier.fillMaxSize()) {
                message?.let { m ->
                    Card(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(m, Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer)
                            TextButton(onClick = { message = null }) { Text("حسنًا") }
                        }
                    }
                }
                when (val s = screen) {
                    Screen.Setup -> SetupScreen()
                    Screen.Unlock -> UnlockScreen(
                        activity = this@MainActivity,
                        store = store,
                        onUnlocked = { f, k ->
                            try {
                                Session.open(f, k)
                                purgeTrash()
                                refreshEntries()
                                tab = Tab.Vault
                                screen = Screen.Vault
                            } catch (e: Exception) {
                                k.fill(0)
                                message = "الملف تالف أو غير متوافق"
                            }
                        },
                    )
                    Screen.Vault -> Shell()
                    is Screen.Edit -> EntryEditor(
                        heading = if (s.entry == null) "عنصر جديد" else "تعديل",
                        orig = s.entry,
                        prefill = s.prefill,
                        initialType = s.newType,
                        onSave = { saveEntry(it) },
                        onCancel = { editFolders.clear(); screen = if (s.entry != null) Screen.View(s.entry) else Screen.Vault },
                        onDelete = s.entry?.let { e -> { trashEntry(e) } },
                        newFolders = editFolders,
                    )
                    is Screen.View -> EntryView(
                        e = s.entry,
                        folderName = Folders.nameOf(s.entry.category, folders),
                        onEdit = { screen = Screen.Edit(s.entry) },
                        onClone = {
                            val c = s.entry.copy(
                                id = "", title = s.entry.title + " (نسخة)", history = emptyList(), updatedAt = 0L,
                                trashedAt = 0L, favorite = false, totpSecret = null, extra = s.entry.extra - VOICE_KEY,
                            )
                            screen = Screen.Edit(null, s.entry.type, c)
                        },
                        onBack = { screen = Screen.Vault },
                    )
                    Screen.Health -> HealthScreen(
                        entries = entries,
                        onOpen = { e -> screen = Screen.View(e) },
                        onFix = { screen = Screen.Fix },
                        onBack = { tab = Tab.Tools; screen = Screen.Vault },
                    )
                    Screen.Fix -> FixNowScreen(
                        queue = Health.fixQueue(entries, System.currentTimeMillis()),
                        onApply = { e, np -> applyFixedPassword(e, np) },
                        onClose = { screen = Screen.Health },
                    )
                }
            }
            pendingRemote?.let { RemotePasswordDialog(it) }
            trashTarget?.let { TrashDialog(it) }
            if (needMasterForExport) MasterConfirmDialog()
            if (pinDialog) PinSetupDialog()
            if (addDialog) AddTypeDialog()
        }
    }

    @Composable
    private fun RemotePasswordDialog(remote: VaultCrypto.VaultFile) {
        var pw by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { if (!busy) pendingRemote = null },
            title = { Text("ماستر باسورد الملف المستورد") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الملف ده متشفر بمفتاح مختلف. اكتب الماستر باسورد بتاعه.")
                    PasswordField("الماستر باسورد", pw, !busy) { pw = it }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && pw.isNotEmpty(), onClick = {
                    busy = true
                    val chars = pw.toCharArray()
                    scope.launch {
                        val data = withContext(Dispatchers.Default) {
                            try {
                                val k = VaultCrypto.unlock(remote, chars)
                                try { VaultData.fromBytes(VaultCrypto.readPayload(remote, k)) } finally { k.fill(0) }
                            } catch (e: Exception) {
                                null
                            } finally {
                                chars.fill('\u0000')
                            }
                        }
                        busy = false
                        val local = Session.data
                        if (data == null) {
                            message = "كلمة المرور غير صحيحة"
                        } else if (local != null) {
                            applyMerge(local, data)
                            pendingRemote = null
                        } else {
                            pendingRemote = null
                        }
                    }
                }) { Text("دمج") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { pendingRemote = null }) { Text("إلغاء") } },
        )
    }

    @Composable
    private fun SetupScreen() {
        var pw by remember { mutableStateOf("") }
        var pw2 by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = K2.Xxl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(48.dp))
            LogoMark(64.dp)
            Spacer(Modifier.height(K2.L))
            Text("أهلاً في K2Pass", style = K2Type.Title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                "اختار ماستر باسورد طويل (10 حروف على الأقل). مش بيتخزن ومفيش طريقة لاسترجاعه.",
                style = K2Type.RowSub, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(K2.Xxl))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(K2.M)) {
                PasswordField("الماستر باسورد", pw, !busy) { pw = it }
                PasswordField("تأكيد الماستر باسورد", pw2, !busy) { pw2 = it }
                K2PrimaryButton(
                    text = if (busy) "جاري الإنشاء..." else "إنشاء الخزنة",
                    onClick = {
                        if (pw.length < 10) {
                            message = "الماستر لازم يكون 10 حروف على الأقل"
                        } else if (pw != pw2) {
                            message = "التأكيد مش مطابق"
                        } else {
                            busy = true
                            val chars = pw.toCharArray()
                            scope.launch {
                                val created = withContext(Dispatchers.Default) {
                                    try {
                                        VaultCrypto.create(chars, VaultData(emptyList()).toBytes())
                                    } finally {
                                        chars.fill('\u0000')
                                    }
                                }
                                store.save(created.first)
                                store.markMasterUnlock()
                                Session.open(created.first, created.second)
                                pw = ""
                                pw2 = ""
                                busy = false
                                refreshEntries()
                                screen = Screen.Vault
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), enabled = !busy,
                )
                K2SecondaryButton(
                    text = "عندي ملف خزنة من جهاز تاني",
                    onClick = { importFileLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(), enabled = !busy,
                )
            }
            Spacer(Modifier.height(K2.Xxl))
        }
    }

    @Composable
    private fun VaultScreen() {
        var q by remember { mutableStateOf("") }
        // "" = root sections; "all", "fav", "trash", "t:<type>", or a folder category "f:<id>"
        var folderDlg by remember { mutableStateOf(false) }
        var bulk by remember { mutableStateOf<String?>(null) } // "add" | "remove"
        var backupHidden by remember { mutableStateOf(false) }
        val active = entries.filter { it.trashedAt == 0L }
        val trashed = entries.filter { it.trashedAt > 0L }
        val inTrash = vaultFilter == "trash"
        val searching = q.isNotBlank()
        val rep = remember(entries) { Health.analyze(entries, System.currentTimeMillis()) }
        androidx.activity.compose.BackHandler(enabled = vaultFilter != "" && !searching) { vaultFilter = "" }

        fun inSection(e: Entry): Boolean = when {
            vaultFilter == "all" || vaultFilter == "" -> true
            vaultFilter == "fav" -> e.favorite
            vaultFilter == "t:it" -> EntryTypes.isIt(e.type) && e.type != "ssh"
            vaultFilter.startsWith("t:") -> e.type == vaultFilter.removePrefix("t:")
            vaultFilter.startsWith(Folders.PREFIX) -> e.category == vaultFilter
            else -> true
        }
        val pool = if (inTrash) trashed else active
        // Searches title, username, URLs, notes, folder name and all NON-secret extra fields (IP, host, SSID...).
        // The query is lower-cased once and the per-type secret field list is cached: this runs for every
        // keystroke over the whole vault.
        val ql = q.lowercase()
        val secretKeyCache = remember { HashMap<String, Set<String>>() }
        val matchQ: (Entry) -> Boolean = { e ->
            val secretKeys = secretKeyCache.getOrPut(e.type) {
                EntryTypes.of(e.type).fields.filter { it.secret }.map { it.key }.toSet() + VOICE_KEY
            }
            e.title.lowercase().contains(ql) || e.username.lowercase().contains(ql) ||
                e.allUrls().any { u -> u.lowercase().contains(ql) } ||
                e.notes.lowercase().contains(ql) ||
                (Folders.nameOf(e.category, folders)?.lowercase()?.contains(ql) == true) ||
                e.extra.any { (k, v) -> k !in secretKeys && k != URLS_KEY && v.lowercase().contains(ql) }
        }
        val listMode = searching || vaultFilter != ""
        var typeChip by remember(vaultFilter) { mutableStateOf("") }   // type chip inside a folder / all / favourites
        val chipsOn = listMode && !searching && !inTrash && (vaultFilter == "all" || vaultFilter == "fav" || vaultFilter.startsWith(Folders.PREFIX))
        val sectionItems = if (!listMode) emptyList() else pool.filter { (searching || inTrash || inSection(it)) && (!searching || matchQ(it)) }
        val chipTypes = if (chipsOn) sectionItems.groupingBy { it.type }.eachCount() else emptyMap()
        if (typeChip.isNotEmpty() && typeChip !in chipTypes) typeChip = ""
        val shown = sectionItems.filter { typeChip.isEmpty() || it.type == typeChip }
            .sortedWith(compareByDescending<Entry> { !inTrash && it.favorite }.then(sortCmp()))
        val noFolder = active.filter { Folders.nameOf(it.category, folders) == null }
            .sortedWith(compareByDescending<Entry> { it.favorite }.then(sortCmp()))
        val typeRows = listOf(
            Triple("t:login", "دخول", active.count { it.type == "login" }),
            Triple("t:it", "أجهزة وشبكات", active.count { EntryTypes.isIt(it.type) && it.type != "ssh" }),
            Triple("t:note", "ملاحظات", active.count { it.type == "note" }),
            Triple("t:card", "كروت", active.count { it.type == "card" }),
            Triple("t:identity", "هويات", active.count { it.type == "identity" }),
            Triple("t:ssh", "SSH", active.count { it.type == "ssh" }),
        )
        val title = when {
            vaultFilter == "all" -> "كل العناصر"
            vaultFilter == "fav" -> "المفضلة"
            vaultFilter == "trash" -> "المهملات"
            vaultFilter.startsWith("t:") -> typeRows.firstOrNull { it.first == vaultFilter }?.second ?: "الأنواع"
            vaultFilter.startsWith(Folders.PREFIX) -> Folders.nameOf(vaultFilter, folders) ?: "فولدر"
            else -> "K2Pass"
        }
        Box(Modifier.fillMaxSize()) {
            if (folderDlg) {
                FolderDialog(
                    folders = folders,
                    counts = active.groupBy { it.category }.mapValues { it.value.size },
                    favCount = active.count { it.favorite },
                    trashCount = trashed.size,
                    totalCount = active.size,
                    filter = vaultFilter, onFilter = { vaultFilter = it },
                    onCreate = { createFolder(it) }, onRename = { f, n -> renameFolder(f, n) },
                    onDelete = { f -> if (vaultFilter == Folders.catOf(f)) vaultFilter = ""; deleteFolder(f) },
                    onClose = { folderDlg = false },
                )
            }
            if (bulk == "add") {
                val cands = active.filter { it.category != vaultFilter }
                    .sortedWith(compareBy<Entry> { Folders.nameOf(it.category, folders) != null }.thenBy { it.title.lowercase() })
                BulkPickDialog(
                    title = "إضافة عناصر للفولدر", confirmLabel = "إضافة", items = cands,
                    hint = { e -> Folders.nameOf(e.category, folders)?.let { "حاليًا في: $it" } ?: "بدون فولدر" },
                    onConfirm = { ids -> moveToCategory(ids, vaultFilter) }, onClose = { bulk = null },
                )
            }
            if (bulk == "remove") {
                BulkPickDialog(
                    title = "إزالة عناصر من الفولدر", confirmLabel = "إزالة", items = shown,
                    hint = { e -> e.username },
                    onConfirm = { ids -> moveToCategory(ids, "other") }, onClose = { bulk = null },
                )
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = K2.L, end = K2.L, top = K2.S, bottom = K2.ScreenBottomSpace),
                verticalArrangement = Arrangement.spacedBy(K2.M),
            ) {
                item {
                    if (vaultFilter == "") {
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                            LogoMark(38.dp)
                            Spacer(Modifier.width(K2.M))
                            Column(Modifier.weight(1f)) {
                                Text("K2Pass", style = K2Type.Title)
                                Text("${active.size} عنصر في الخزنة", style = K2Type.Caption)
                            }
                            K2IconButton(K2Icons.LockClosed, "قفل", { lockNow() })
                        }
                    } else {
                        K2Header(
                            title = title,
                            subtitle = if (inTrash) "${trashed.size} عنصر" else "${sectionItems.size} عنصر",
                            onBack = { vaultFilter = "" },
                            actions = { K2IconButton(K2Icons.LockClosed, "قفل", { lockNow() }) },
                        )
                    }
                }
                item {
                    K2Field(
                        label = null, value = q, onChange = { q = it },
                        placeholder = "ابحث في حساباتك", modifier = Modifier.fillMaxWidth(),
                        leading = { Icon(K2Icons.Search, contentDescription = null, tint = K2.Dim, modifier = Modifier.size(19.dp)) },
                    )
                }
                if (!listMode && !backupHidden && active.isNotEmpty()) {
                    val now = System.currentTimeMillis()
                    val last = prefs.lastExportMs
                    val days = if (last == 0L) -1L else (now - last) / 86_400_000L
                    if ((last == 0L || days >= 14) && now > prefs.backupSnoozeUntilMs) {
                        item {
                            K2Card {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconTile(K2Icons.Note, K2Colors.Fair, 34.dp)
                                    Spacer(Modifier.width(K2.M))
                                    Column(Modifier.weight(1f)) {
                                        Text("نسخة احتياطية", style = K2Type.RowTitle)
                                        Text(
                                            if (last == 0L) "لسه ما صدّرتش نسخة مشفرة. لو الموبايل ضاع هتخسر كل الباسوردات."
                                            else "آخر نسخة احتياطية من $days يوم.",
                                            style = K2Type.Caption, maxLines = 2,
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(K2.S)) {
                                    K2PrimaryButton(
                                        text = "صدّر دلوقتي",
                                        onClick = { backupHidden = true; exportLauncher.launch(exportName()) },
                                        modifier = Modifier.weight(1f),
                                    )
                                    K2SecondaryButton(
                                        text = "بعد أسبوع",
                                        onClick = { prefs.backupSnoozeUntilMs = now + 7 * 86_400_000L; backupHidden = true },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
                if (!listMode) {
                    val issues = rep.weak.size + rep.reused.sumOf { it.size } + rep.old.size
                    if (rep.total > 0 && issues > 0) {
                        item {
                            K2Group {
                                K2Row(
                                    title = "صحة الباسوردات",
                                    subtitle = listOfNotNull(
                                        rep.weak.size.takeIf { it > 0 }?.let { "$it ضعيفة" },
                                        rep.reused.sumOf { it.size }.takeIf { it > 0 }?.let { "$it مكررة" },
                                        rep.old.size.takeIf { it > 0 }?.let { "$it قديمة" },
                                    ).joinToString(" · "),
                                    leading = { IconTile(K2Icons.Shield, K2Colors.Fair) },
                                    trailing = { K2Chevron() },
                                    onClick = { screen = Screen.Health },
                                )
                            }
                        }
                    }
                    item {
                        K2ChipStrip {
                            K2Chip("الكل (${active.size})", false) { vaultFilter = "all" }
                            val favs = active.count { it.favorite }
                            if (favs > 0) K2Chip("المفضلة ($favs)", false, K2Icons.Star) { vaultFilter = "fav" }
                            for ((k, l, n) in typeRows) if (n > 0) K2Chip("$l ($n)", false) { vaultFilter = k }
                            if (trashed.isNotEmpty()) K2Chip("المهملات (${trashed.size})", false, K2Icons.Delete) { vaultFilter = "trash" }
                        }
                    }
                    item {
                        Column {
                            K2GroupHeader("الفولدرات")
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(K2.S),
                            ) {
                                for (f in folders) {
                                    val key = Folders.catOf(f)
                                    FolderTile(f.title, "${active.count { it.category == key }} عنصر") { vaultFilter = key }
                                }
                                FolderTile(if (folders.isEmpty()) "فولدر جديد" else "إدارة الفولدرات", if (folders.isEmpty()) "إنشاء" else "${folders.size}") { folderDlg = true }
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("بدون فولدر (${noFolder.size})", style = K2Type.Section, modifier = Modifier.weight(1f))
                            if (noFolder.size > 1) SortButton()
                        }
                    }
                    if (active.isEmpty()) {
                        item {
                            K2Card {
                                K2Empty("الخزنة فاضية", "اضغط + تحت وضيف أول عنصر، أو استورد من ملف")
                            }
                        }
                        item {
                            K2SecondaryButton(
                                text = "استيراد من ملف (Bitwarden / CSV / خزنة)",
                                onClick = { importFileLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else if (noFolder.isEmpty()) {
                        item { K2Card { K2Empty("كل العناصر جوه فولدرات", "افتح فولدر من فوق", K2Icons.Folder) } }
                    } else {
                        item {
                            K2Group {
                                noFolder.forEachIndexed { i, e ->
                                    if (i > 0) K2Divider()
                                    EntryRow(e, false)
                                }
                            }
                        }
                    }
                } else {
                    if (chipsOn && chipTypes.size > 1) {
                        item {
                            K2ChipStrip {
                                K2Chip("الكل (${sectionItems.size})", typeChip.isEmpty()) { typeChip = "" }
                                for ((t, n) in chipTypes.entries.sortedByDescending { it.value }) {
                                    K2Chip("${EntryTypes.of(t).short} ($n)", typeChip == t) { typeChip = t }
                                }
                            }
                        }
                    }
                    if (inTrash && !searching) {
                        item {
                            Text(
                                "العناصر هنا بتتمسح نهائيًا بعد 30 يوم. اضغط على عنصر للاسترجاع أو الحذف.",
                                style = K2Type.Caption,
                            )
                        }
                    }
                    if (!searching && vaultFilter.startsWith(Folders.PREFIX)) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(K2.S)) {
                                K2PrimaryButton("+ إضافة عناصر", { bulk = "add" }, Modifier.weight(1f))
                                K2SecondaryButton("إزالة", { bulk = "remove" }, Modifier.weight(1f), enabled = shown.isNotEmpty())
                            }
                        }
                    }
                    if (shown.size > 1) {
                        item {
                            Row(Modifier.fillMaxWidth()) {
                                Spacer(Modifier.weight(1f))
                                SortButton()
                            }
                        }
                    }
                    if (shown.isEmpty()) {
                        item {
                            K2Card {
                                K2Empty(
                                    when {
                                        searching -> "مفيش نتائج"
                                        inTrash -> "سلة المهملات فاضية"
                                        else -> "مفيش عناصر هنا"
                                    },
                                )
                            }
                        }
                    } else {
                        item {
                            K2Group {
                                shown.forEachIndexed { i, e ->
                                    if (i > 0) K2Divider()
                                    EntryRow(e, inTrash)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun sortCmp(): Comparator<Entry> = when (vaultSort) {
        1 -> compareByDescending { it.updatedAt }
        2 -> compareByDescending { it.lastUsedAt }
        else -> compareBy { it.title.lowercase() }
    }

    @Composable
    private fun SortButton() {
        K2TextAction(
            text = when (vaultSort) {
                1 -> "ترتيب: آخر تعديل"
                2 -> "ترتيب: آخر استخدام"
                else -> "ترتيب: الاسم"
            },
            onClick = { vaultSort = (vaultSort + 1) % 3 },
        )
    }

    @Composable
    private fun SectionHeader(text: String) {
        K2GroupHeader(text)
    }

    /** One folder as a small tile in the horizontal strip. */
    @Composable
    private fun FolderTile(name: String, caption: String, onClick: () -> Unit) {
        val shape = RoundedCornerShape(16.dp)
        Column(
            Modifier
                .width(126.dp)
                .height(84.dp)
                .clip(shape)
                .background(Color(0x0AFFFFFF))
                .border(1.dp, K2.Border, shape)
                .clickable { onClick() }
                .padding(K2.M),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(K2Icons.Folder, contentDescription = null, tint = K2.Primary, modifier = Modifier.size(20.dp))
            Column {
                Text(name, style = K2Type.RowTitle.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(caption, style = K2Type.Caption, maxLines = 1)
            }
        }
    }

    private fun subtitle(e: Entry): String = when (e.type) {
        "note" -> e.notes.lineSequence().firstOrNull { it.isNotBlank() } ?: "—"
        "card" -> e.extra["number"]?.takeIf { it.length >= 4 }?.let { "•••• " + it.takeLast(4) } ?: (e.extra["holder"] ?: "—")
        "identity" -> e.extra["name"] ?: e.extra["email"] ?: "—"
        else -> if (EntryTypes.isIt(e.type)) {
            listOfNotNull(e.extra["host"] ?: e.extra["ssid"], e.username.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { "—" }
        } else {
            e.username.ifBlank { "—" }
        }
    }

    /** One vault item: 40dp tile, name + one line of context, one action button (a menu) instead of four. */
    @Composable
    private fun EntryRow(e: Entry, inTrash: Boolean) {
        val ctx = LocalContext.current
        val info = EntryTypes.of(e.type)
        var menu by remember { mutableStateOf(false) }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { if (inTrash) trashTarget = e else { touchEntry(e); screen = Screen.View(e) } }
                .heightIn(min = K2.RowHeight)
                .padding(start = K2.L, end = K2.S, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (e.type == "login") Avatar(e.title) else IconTile(info.icon, info.color)
            Spacer(Modifier.width(K2.M))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.title, style = K2Type.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (e.favorite) {
                        Spacer(Modifier.width(6.dp))
                        Icon(K2Icons.Star, contentDescription = "مفضل", tint = K2Colors.Fav, modifier = Modifier.size(13.dp))
                    }
                }
                Text(subtitle(e), style = K2Type.RowSub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (inTrash) {
                Text("استرجاع", style = K2Type.Caption.copy(color = K2.Primary), modifier = Modifier.padding(horizontal = K2.S))
            } else {
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(38.dp)) {
                        Icon(K2Icons.Copy, contentDescription = "خيارات", tint = K2.Primary.copy(alpha = 0.85f), modifier = Modifier.size(19.dp))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (EntryTypes.hasCreds(e.type)) {
                            DropdownMenuItem(text = { Text("نسخ الباسورد") }, onClick = {
                                menu = false
                                copySensitive(ctx, "password", e.password)
                                touchEntry(e)
                                message = "اتنسخ الباسورد"
                            })
                            if (info.hasUser && e.username.isNotBlank()) {
                                DropdownMenuItem(text = { Text("نسخ اسم المستخدم") }, onClick = {
                                    menu = false
                                    copySensitive(ctx, "username", e.username)
                                    message = "اتنسخ اسم المستخدم"
                                })
                            }
                            if (!e.totpSecret.isNullOrBlank()) {
                                DropdownMenuItem(text = { Text("نسخ كود OTP") }, onClick = {
                                    menu = false
                                    val r = Totp.generate(e.totpSecret!!)
                                    if (r != null) copySensitive(ctx, "totp", r.code) else message = "مفتاح TOTP غير صالح"
                                })
                            }
                        }
                        DropdownMenuItem(text = { Text(if (e.favorite) "إزالة من المفضلة" else "إضافة للمفضلة") }, onClick = {
                            menu = false
                            toggleFavorite(e)
                        })
                    }
                }
            }
        }
    }

    @Composable
    private fun TrashDialog(e: Entry) {
        val daysLeft = (30 - (System.currentTimeMillis() - e.trashedAt) / (24L * 3600 * 1000)).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { trashTarget = null },
            title = { Text(e.title) },
            text = { Text("هيتمسح نهائيًا بعد $daysLeft يوم.") },
            confirmButton = { TextButton(onClick = { restoreEntry(e); trashTarget = null }) { Text("استرجاع") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { eraseEntry(e); trashTarget = null }) {
                        Text("حذف نهائي", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { trashTarget = null }) { Text("إلغاء") }
                }
            },
        )
    }

    /** Asks for the master password before an unencrypted export (the vault key proves who is asking). */
    @Composable
    private fun MasterConfirmDialog() {
        var pw by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var bad by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { if (!busy) needMasterForExport = false },
            title = { Text("تصدير غير مشفر") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("الملف هيحتوي كل الباسوردات كنص عادي. اكتب الماستر باسورد للتأكيد.")
                    PasswordField("الماستر باسورد", pw, !busy) { pw = it; bad = false }
                    if (bad) Text("كلمة المرور غير صحيحة", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && pw.isNotEmpty(), onClick = {
                    busy = true
                    val chars = pw.toCharArray()
                    scope.launch {
                        val ok = withContext(Dispatchers.Default) {
                            try {
                                VaultCrypto.unlock(Session.file!!, chars).fill(0)
                                true
                            } catch (e: Exception) {
                                false
                            } finally {
                                chars.fill('\u0000')
                            }
                        }
                        busy = false
                        if (ok) {
                            needMasterForExport = false
                            exportCsvLauncher.launch("k2pass-plain-" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".csv")
                        } else {
                            bad = true
                        }
                    }
                }) { Text("تصدير") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { needMasterForExport = false }) { Text("إلغاء") } },
        )
    }

    @Composable
    private fun PinSetupDialog() {
        var p1 by remember { mutableStateOf("") }
        var p2 by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var err by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        AlertDialog(
            onDismissRequest = { if (!busy) pinDialog = false },
            title = { Text("إعداد PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${PinStore.MIN_LEN} أرقام على الأقل. 5 محاولات غلط وبيتمسح. الماستر باسورد يفضل الأساسي.")
                    SecretField("PIN", p1, { v -> p1 = v.filter { it.isDigit() } }, false, {}, !busy, KeyboardType.NumberPassword)
                    PasswordField("تأكيد الـ PIN", p2, !busy) { v -> p2 = v.filter { it.isDigit() } }
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    if (p1.length < PinStore.MIN_LEN) {
                        err = "الـ PIN لازم ${PinStore.MIN_LEN} أرقام على الأقل"
                    } else if (p1 != p2) {
                        err = "التأكيد مش مطابق"
                    } else {
                        val k = Session.keyCopy()
                        if (k == null) {
                            pinDialog = false
                        } else {
                            busy = true
                            val chars = p1.toCharArray()
                            scope.launch {
                                withContext(Dispatchers.Default) {
                                    try { pinStore.set(chars, k) } finally { chars.fill('\u0000'); k.fill(0) }
                                }
                                busy = false
                                pinDialog = false
                                message = "اتفعّل الـ PIN"
                            }
                        }
                    }
                }) { Text("حفظ") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { pinDialog = false }) { Text("إلغاء") } },
        )
    }

    @Composable
    private fun Shell() {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (tab) {
                    Tab.Generator -> GeneratorScreen(onCreate = { mode, v ->
                        val base = Entry(id = "", title = "", username = if (mode == 2) v else "", password = if (mode == 2) "" else v, updatedAt = 0L)
                        screen = Screen.Edit(null, "login", base)
                    })
                    Tab.Vault -> VaultScreen()
                    Tab.Tools -> ToolsScreen()
                    Tab.Settings -> PrefsScreen()
                }
            }
            BottomBar()
        }
    }

    /** One bar, five equal slots: four tabs and the add button in the middle. */
    @Composable
    private fun BottomBar() {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(K2.Border))
            Row(
                Modifier.fillMaxWidth().background(K2.NavBar).padding(horizontal = K2.S, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TabItem(Tab.Vault, K2Icons.Vault, "الخزنة")
                TabItem(Tab.Generator, K2Icons.Auto, "المولّد")
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(BrandBrush).clickable { addDialog = true },
                        contentAlignment = Alignment.Center,
                    ) { Icon(K2Icons.Add, contentDescription = "إضافة", tint = K2.Ink, modifier = Modifier.size(26.dp)) }
                }
                TabItem(Tab.Tools, K2Icons.Tools, "الأدوات")
                TabItem(Tab.Settings, K2Icons.Settings, "الإعدادات")
            }
        }
    }

    @Composable
    private fun RowScope.TabItem(t: Tab, icon: ImageVector, label: String) {
        val sel = tab == t
        val tint = if (sel) K2.Primary else K2.Dim
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable { tab = t }.padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                label, style = K2Type.Caption.copy(fontSize = 11.sp, color = tint),
                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1,
            )
        }
    }

    @Composable
    private fun AddTypeDialog() {
        TypeGridDialog(selected = null, onPick = { id -> addDialog = false; screen = Screen.Edit(null, id) }, onClose = { addDialog = false })
    }

    @Composable
    private fun ToolsScreen() {
        val withTotp = entries.filter { it.trashedAt == 0L && !it.totpSecret.isNullOrBlank() }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = K2.L),
            verticalArrangement = Arrangement.spacedBy(K2.M),
        ) {
            K2Header("الأدوات", "${entries.size} عنصر في الخزنة")

            K2GroupHeader("المصادقة بخطوتين (TOTP)")
            K2Group {
                if (withTotp.isEmpty()) {
                    K2Row(
                        title = "مفيش مفاتيح TOTP",
                        subtitle = "ضيف المفتاح في حساب من نوع تسجيل دخول",
                        leading = { IconTile(K2Icons.Shield, K2.Dim) },
                    )
                } else {
                    withTotp.forEachIndexed { i, e ->
                        if (i > 0) K2Divider()
                        Column(Modifier.padding(horizontal = K2.L, vertical = K2.M), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconTile(K2Icons.Shield, K2.Primary, 30.dp)
                                Spacer(Modifier.width(K2.S))
                                Text(e.title, style = K2Type.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TotpLive(e.totpSecret!!)
                        }
                    }
                }
            }

            K2GroupHeader("الخزنة")
            K2Group {
                K2Row(
                    title = "صحة الخزنة",
                    subtitle = Health.summary(Health.analyze(entries, System.currentTimeMillis())),
                    leading = { IconTile(K2Icons.Shield, K2Colors.Fair) },
                    trailing = { K2Chevron() },
                    onClick = { screen = Screen.Health },
                )
                K2Divider()
                K2Row(
                    title = "استيراد من ملف",
                    subtitle = "Bitwarden JSON أو CSV (Chrome / KeePassXC / LastPass)",
                    leading = { IconTile(K2Icons.Note, K2.Primary) },
                    trailing = { K2Chevron() },
                    onClick = { importEntriesLauncher.launch(arrayOf("*/*")) },
                )
                K2Divider()
                K2Row(
                    title = "تصدير CSV غير مشفر",
                    subtitle = "نص عادي — بيتطلب الماستر باسورد",
                    leading = { IconTile(K2Icons.Card, K2Colors.Fair) },
                    trailing = { K2Chevron() },
                    onClick = { needMasterForExport = true },
                )
            }

            K2GroupHeader("المزامنة اليدوية")
            K2Group {
                K2Row(
                    title = "استيراد ودمج ملف",
                    subtitle = "من جهاز تاني — الأحدث بيفوز",
                    leading = { IconTile(K2Icons.Sync, K2.Cyan) },
                    trailing = { K2Chevron() },
                    onClick = { mergeLauncher.launch(arrayOf("*/*")) },
                )
                K2Divider()
                K2Row(
                    title = "تصدير نسخة مشفرة",
                    subtitle = "انقلها للجهاز التاني وامسحها بعدين",
                    leading = { IconTile(K2Icons.LockClosed, K2.Cyan) },
                    trailing = { K2Chevron() },
                    onClick = { exportLauncher.launch(exportName()) },
                )
            }

            LanSyncSection(rawVault = { try { store.rawJson() } catch (_: Exception) { null } }, prefs = prefs)
            Spacer(Modifier.height(K2.S))
        }
    }

    /**
     * Optional Drive backup. Off by default; the encrypted vault file (already sealed with the master
     * password) is the only thing uploaded, into the app's own `drive.file` folder.
     */
    @Composable
    private fun DriveBackupSection() {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        var connected by remember(resumeTick) { mutableStateOf(DriveBackup.isConnected(ctx)) }
        var busy by remember { mutableStateOf(false) }
        var reminder by remember { mutableStateOf(prefs.driveReminder) }
        val configured = DriveBackup.isConfigured()
        val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            reminder = granted
            prefs.driveReminder = granted
            BackupReminder.schedule(ctx, granted)
            if (!granted) message = "من غير إذن الإشعارات التذكير مش هيظهر"
        }
        val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

        K2GroupHeader("النسخة الاحتياطية على درايف")
        K2Group {
            if (!configured) {
                K2Row(
                    title = "مش متاحة في النسخة دي",
                    subtitle = "محتاجة OAuth client من Google Cloud (الخطوات في رسالة التسليم)",
                    leading = { IconTile(K2Icons.LockClosed, K2.Dim) },
                )
            } else {
                K2SwitchRow(
                    title = "نسخة مشفرة على درايفي",
                    subtitle = if (connected) "متوصل — الملف مشفر بالماستر باسورد" else "مش متوصل — فعّلها للتوثيق",
                    checked = prefs.driveEnabled && connected,
                ) { on ->
                    if (on) {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DriveConnect.begin(ctx))))
                        } catch (ex: Exception) {
                            message = "مفيش متصفح يفتح صفحة التوثيق"
                        }
                    } else {
                        DriveConnect.signOut(ctx)
                        prefs.driveEnabled = false
                        connected = false
                        message = "اتفصل درايف واتمسح التوكن من الجهاز"
                    }
                }
                K2Divider()
                K2Row(
                    title = "نسخ الآن",
                    subtitle = when {
                        busy -> "جاري الرفع…"
                        prefs.lastDriveMs == 0L -> "ما اتعملتش نسخة قبل كده"
                        else -> "آخر نسخة: " + fmt.format(Date(prefs.lastDriveMs))
                    },
                    leading = { IconTile(K2Icons.Sync, K2.Cyan) },
                    trailing = { K2Chevron() },
                    onClick = {
                        if (!connected) {
                            message = "وصّل درايف الأول"
                        } else if (!busy) {
                            busy = true
                            scope.launch {
                                val r = withContext(Dispatchers.IO) {
                                    try {
                                        val raw = store.rawJson().toByteArray(Charsets.UTF_8)
                                        "اترفعت نسخة: " + DriveBackup.upload(ctx, raw)
                                    } catch (e: Exception) {
                                        "فشل الرفع: " + (e.message ?: "خطأ")
                                    }
                                }
                                busy = false
                                prefs.driveNote = r
                                if (r.startsWith("اترفعت")) prefs.lastDriveMs = System.currentTimeMillis()
                                message = r
                            }
                        }
                    },
                )
                K2Divider()
                K2SwitchRow(
                    title = "تذكير أسبوعي",
                    subtitle = "إشعار على الموبايل لو بقالك أسبوع من غير نسخة",
                    checked = reminder,
                    onChange = { on ->
                    if (on && Build.VERSION.SDK_INT >= 33 && !BackupReminder.canNotify(ctx)) {
                        permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        reminder = on
                        prefs.driveReminder = on
                        BackupReminder.schedule(ctx, on)
                    }
                    },
                )
            }
        }
    }

    @Composable
    private fun PrefsScreen() {
        var bioOn by remember { mutableStateOf(store.loadBlob() != null) }
        var pinOn by remember(pinDialog) { mutableStateOf(pinStore.isSet()) }
        var autoLock by remember { mutableStateOf(prefs.autoLockMs) }
        var clipSec by remember { mutableStateOf(prefs.clipClearSec) }
        var blockScr by remember { mutableStateOf(prefs.blockScreens) }
        var copyTotp by remember { mutableStateOf(prefs.copyTotp) }
        var blocked by remember { mutableStateOf(prefs.blockedDomains) }
        var pwOpen by remember { mutableStateOf(false) }
        var cur by remember { mutableStateOf("") }
        var new1 by remember { mutableStateOf("") }
        var new2 by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val autofillOn = remember(resumeTick) {
            (Settings.Secure.getString(contentResolver, "autofill_service") ?: "").startsWith(packageName)
        }

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = K2.L),
            verticalArrangement = Arrangement.spacedBy(K2.M),
        ) {
            K2Header("الإعدادات", "K2Pass 1.10")

            K2GroupHeader("الملء التلقائي")
            K2Group {
                K2Row(
                    title = "الحالة",
                    subtitle = if (autofillOn) "مُفعّل" else "غير مُفعّل",
                    leading = { IconTile(K2Icons.Person, if (autofillOn) K2.Success else K2.Dim) },
                )
                if (!autofillOn) {
                    K2Divider()
                    Box(Modifier.padding(K2.L)) {
                        K2PrimaryButton(
                            text = "تفعيل الملء التلقائي",
                            onClick = {
                                startActivity(
                                    Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:$packageName")),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                K2Divider()
                K2SwitchRow("نسخ كود TOTP بعد التعبئة", checked = copyTotp) { copyTotp = it; prefs.copyTotp = it }
                K2Divider()
                Box(Modifier.padding(K2.L)) {
                    K2Field(
                        label = "مواقع / تطبيقات ممنوعة",
                        value = blocked, onChange = { blocked = it; prefs.blockedDomains = it },
                        placeholder = "example.com أو androidapp://com.pkg — واحد في السطر",
                        singleLine = false, minLines = 3, modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            K2GroupHeader("الأمان")
            K2Group {
                K2SwitchRow("فتح بالبصمة / الوجه", checked = bioOn) { want ->
                    val bio = BiometricUnlock(this@MainActivity)
                    if (want) {
                        val k = Session.keyCopy()
                        if (!bio.isAvailable()) {
                            message = "سجّل بصمة أو وجه في إعدادات الجهاز الأول"
                            k?.fill(0)
                        } else if (k != null) {
                            bio.enroll(
                                k,
                                onDone = { blob -> store.saveBlob(blob); bioOn = true; k.fill(0) },
                                onError = { m -> message = m; k.fill(0) },
                            )
                        }
                    } else {
                        bio.deleteKey()
                        store.deleteBlob()
                        bioOn = false
                    }
                }
                K2Divider()
                K2SwitchRow("فتح بـ PIN", checked = pinOn) { want ->
                    if (want) pinDialog = true else { pinStore.clear(); pinOn = false }
                }
                K2Divider()
                K2SwitchRow("منع لقطات الشاشة", checked = blockScr) { blockScr = it; prefs.blockScreens = it; applyScreenFlag() }
            }

            K2GroupHeader("القفل والنسخ")
            K2Group {
                Column(Modifier.padding(K2.L), verticalArrangement = Arrangement.spacedBy(K2.S)) {
                    Text("القفل التلقائي بعد الخروج من التطبيق", style = K2Type.RowTitle)
                    K2ChipStrip {
                        for ((ms, label) in listOf(60_000L to "دقيقة", 300_000L to "5 دقايق", 900_000L to "15 دقيقة", 3_600_000L to "ساعة")) {
                            K2Chip(label, autoLock == ms) { autoLock = ms; prefs.autoLockMs = ms }
                        }
                    }
                }
                K2Divider()
                Column(Modifier.padding(K2.L), verticalArrangement = Arrangement.spacedBy(K2.S)) {
                    Text("مسح الحافظة بعد النسخ", style = K2Type.RowTitle)
                    K2ChipStrip {
                        for ((sec, label) in listOf(10 to "10 ث", 20 to "20 ث", 30 to "30 ث", 60 to "60 ث", 0 to "مفيش")) {
                            K2Chip(label, clipSec == sec) { clipSec = sec; prefs.clipClearSec = sec }
                        }
                    }
                }
            }

            K2GroupHeader("الماستر باسورد")
            K2Card {
                K2SecondaryButton(
                    text = if (pwOpen) "إخفاء" else "تغيير الماستر باسورد",
                    onClick = { pwOpen = !pwOpen },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (pwOpen) {
                    PasswordField("الحالي", cur, !busy) { cur = it }
                    PasswordField("الجديد (10 حروف على الأقل)", new1, !busy) { new1 = it }
                    PasswordField("تأكيد الجديد", new2, !busy) { new2 = it }
                    K2PrimaryButton(
                        text = "تغيير",
                        onClick = {
                            if (new1.length < 10) {
                                message = "الماستر الجديد لازم يكون 10 حروف على الأقل"
                            } else if (new1 != new2) {
                                message = "التأكيد مش مطابق"
                            } else {
                                busy = true
                                val curChars = cur.toCharArray()
                                val newChars = new1.toCharArray()
                                scope.launch {
                                    val nf = withContext(Dispatchers.Default) {
                                        try {
                                            val f = Session.file!!
                                            VaultCrypto.unlock(f, curChars).fill(0) // verifies the current password
                                            val k = Session.keyCopy()!!
                                            try { VaultCrypto.changeMasterPassword(f, k, newChars) } finally { k.fill(0) }
                                        } catch (e: Exception) {
                                            null
                                        } finally {
                                            curChars.fill('\u0000')
                                            newChars.fill('\u0000')
                                        }
                                    }
                                    busy = false
                                    if (nf == null) {
                                        message = "الماستر الحالي غلط"
                                    } else {
                                        store.save(nf)
                                        Session.setFile(nf)
                                        store.markMasterUnlock()
                                        cur = ""; new1 = ""; new2 = ""
                                        message = "اتغيّر الماستر باسورد"
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(), enabled = !busy,
                    )
                }
            }

            DriveBackupSection()

            UpdateSection()

            Text(
                "K2Pass — الخزنة أوفلاين بالكامل. الإنترنت لزر التحديث وللنسخة الاحتياطية على درايف (اختياري) بس",
                style = K2Type.Caption, modifier = Modifier.padding(horizontal = 4.dp, vertical = K2.S),
            )
            Spacer(Modifier.height(K2.S))
        }
    }
}

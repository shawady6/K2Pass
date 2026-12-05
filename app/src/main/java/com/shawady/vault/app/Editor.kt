package com.shawady.vault.app

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shawady.vault.core.Entry
import com.shawady.vault.core.Totp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * One form for adding and editing an item (used by the app and by the autofill pages).
 *  - [orig]: the item being edited, or null for a new one.
 *  - [prefill]: initial values for a new item (title / url / username / password / category).
 *  - [autoGenerate]: start with a freshly generated password (sign-up forms).
 *  - [allowTypes]: show the item-type chooser (new items only; autofill pages are always logins).
 *
 * Layout rule: a fixed header, one scrollable body of grouped cards, and a fixed footer with save / cancel,
 * so the save button is always reachable and every field keeps its label.
 */
@Composable
fun EntryEditor(
    heading: String,
    orig: Entry?,
    prefill: Entry? = null,
    autoGenerate: Boolean = false,
    allowTypes: Boolean = true,
    initialType: String = "login",
    saveLabel: String = "حفظ",
    onSave: (Entry) -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)? = null,
    newFolders: MutableList<Entry>? = null,
) {
    val ctx = LocalContext.current
    val base = orig ?: prefill
    var type by remember { mutableStateOf(base?.type ?: initialType) }
    val info = EntryTypes.of(type)
    var title by remember { mutableStateOf(base?.title ?: "") }
    var username by remember { mutableStateOf(base?.username ?: "") }
    var password by remember {
        mutableStateOf(
            base?.password?.takeIf { it.isNotEmpty() } ?: (if (autoGenerate) PasswordGenerator.generate(20, true) else ""),
        )
    }
    var url by remember { mutableStateOf(base?.url ?: "") }
    var notes by remember { mutableStateOf(base?.notes ?: "") }
    var totp by remember { mutableStateOf(base?.totpSecret ?: "") }
    var cat by remember { mutableStateOf(base?.category ?: "other") }
    var fav by remember { mutableStateOf(base?.favorite ?: false) }
    val extra = remember { mutableStateMapOf<String, String>().also { m -> base?.extra?.let { m.putAll(it) } } }
    val shown = remember { mutableStateMapOf<String, Boolean>() }
    var showPass by remember { mutableStateOf(autoGenerate) }
    var showTotp by remember { mutableStateOf(false) }
    var len by remember { mutableStateOf(20f) }
    var symbols by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf<String?>(null) }
    var historyOpen by remember { mutableStateOf(false) }
    var typeDlg by remember { mutableStateOf(false) }
    val scanLauncher = androidx.activity.compose.rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        val c = r.contents
        if (c != null) {
            if (com.shawady.vault.core.Totp.generate(c) != null) { totp = c.trim(); showTotp = false }
            else android.widget.Toast.makeText(ctx, "الـ QR ده مش مفتاح تحقق صالح", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val wifiScan = androidx.activity.compose.rememberLauncherForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        val n = r.contents?.let { com.shawady.vault.core.WifiQr.parse(it) }
        if (r.contents != null) {
            if (n == null) android.widget.Toast.makeText(ctx, "الـ QR ده مش بتاع شبكة واي فاي", android.widget.Toast.LENGTH_SHORT).show()
            else { extra["ssid"] = n.ssid; extra["security"] = n.security; password = n.password; if (title.isBlank()) title = n.ssid }
        }
    }
    // Unsaved-changes guard: compare against the values the screen started with.
    fun snap() = listOf(title, username, password, url, notes, totp, cat, fav.toString(), type, extra.toSortedMap().toString()).joinToString("\u0001")
    val initialSnap = remember { snap() }
    val dirty = snap() != initialSnap
    var confirmLeave by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = dirty) { confirmLeave = true }

    fun doSave() {
        val t = title.trim()
        if (t.isEmpty()) {
            err = "اكتب اسم"
            return
        }
        val now = System.currentTimeMillis()
        val isLogin = type == "login"
        val un = if (info.creds && info.hasUser) username.trim() else ""
        val pw = if (info.creds) password else ""
        val u = if (isLogin) url.trim() else ""
        val tp = if (isLogin) totp.trim().ifEmpty { null } else null
        val keys = info.fields.map { it.key }
        val ex: Map<String, String> = extra.filter {
            (it.key in keys || (type == "note" && it.key == VOICE_KEY) || (type == "login" && it.key == URLS_KEY)) && it.value.isNotBlank()
        }.toMap()
        val e = if (orig == null) {
            Entry(
                id = UUID.randomUUID().toString(), title = t, username = un, password = pw, url = u,
                notes = notes, totpSecret = tp, updatedAt = now, category = cat, type = type,
                favorite = fav, extra = ex,
            )
        } else {
            val content = orig.title != t || orig.username != un || orig.password != pw ||
                orig.url != u || orig.notes != notes || orig.totpSecret != tp || orig.extra != ex
            val meta = orig.category != cat || orig.favorite != fav
            if (!content && !meta) {
                orig
            } else {
                val hist = if (content) (listOf(orig.copy(history = emptyList()).withoutVoice()) + orig.history).take(20) else orig.history
                orig.copy(
                    title = t, username = un, password = pw, url = u, notes = notes, totpSecret = tp,
                    extra = ex, category = cat, favorite = fav, updatedAt = now, history = hist,
                )
            }
        }
        onSave(e)
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = K2.L),
            verticalArrangement = Arrangement.spacedBy(K2.M),
        ) {
            K2Header(
                title = heading,
                subtitle = info.label,
                onBack = { if (dirty) confirmLeave = true else onCancel() },
                actions = { if (onDelete != null) K2IconButton(K2Icons.Delete, "نقل للمهملات", onDelete, tint = K2.Danger) },
            )

            // Type + name: always the first two things on the screen.
            K2Group {
                K2Row(
                    title = "النوع",
                    subtitle = info.label,
                    leading = { IconTile(info.icon, info.color) },
                    trailing = { K2Chevron() },
                    onClick = { if (orig == null && allowTypes) typeDlg = true },
                )
                K2Divider()
                Box(Modifier.padding(K2.L)) {
                    K2Field(
                        label = if (info.creds && !info.isIt) "اسم الحساب" else "الاسم",
                        value = title, onChange = { title = it; err = null },
                        placeholder = "مثال: Gmail — شغل", modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (info.isIt) {
                K2GroupHeader("بيانات الجهاز / الشبكة")
                K2Card {
                    for (f in info.fields) ExtraField(f, extra, shown)
                }
            }

            if (info.creds) {
                K2GroupHeader("بيانات الدخول")
                K2Card {
                    if (info.hasUser) {
                        K2Field(
                            label = "اسم المستخدم / الإيميل", value = username, onChange = { username = it },
                            placeholder = "user@site.com", keyboardType = KeyboardType.Email, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    SecretField(info.passLabel, password, { password = it }, showPass, { showPass = !showPass })
                    if (password.isNotEmpty()) StrengthBar(password)
                    Row(horizontalArrangement = Arrangement.spacedBy(K2.S)) {
                        if (info.hasUser) {
                            K2SecondaryButton(
                                text = "نسخ المستخدم", onClick = { copySensitive(ctx, "username", username) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        K2SecondaryButton(
                            text = "نسخ الباسورد", onClick = { copySensitive(ctx, "password", password) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    K2Divider()
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(K2.S)) {
                        K2Stepper(
                            value = len.toInt(), min = 8, max = 48, onChange = { len = it.toFloat() },
                            label = "طول الباسورد", modifier = Modifier.weight(1f),
                        )
                        K2PrimaryButton(
                            text = "توليد",
                            onClick = { password = PasswordGenerator.generate(len.toInt(), symbols); showPass = true },
                            icon = K2Icons.Auto,
                        )
                    }
                    K2SwitchRow("رموز (!@#\$%)", checked = symbols) { symbols = it }
                }
            }

            if (type == "login") {
                K2GroupHeader("الروابط والتحقق")
                K2Card {
                    K2Field(
                        label = "الرابط", value = url, onChange = { url = it },
                        placeholder = "https://site.com", keyboardType = KeyboardType.Uri, modifier = Modifier.fillMaxWidth(),
                    )
                    K2Field(
                        label = "روابط / تطبيقات تانية", value = extra[URLS_KEY] ?: "",
                        onChange = { extra[URLS_KEY] = it }, placeholder = "androidapp://com.example — واحد في السطر",
                        singleLine = false, minLines = 2, modifier = Modifier.fillMaxWidth(),
                    )
                    SecretField("مفتاح TOTP (base32 أو otpauth://)", totp, { totp = it }, showTotp, { showTotp = !showTotp })
                    if (totp.isNotBlank()) TotpLive(totp)
                    Row(horizontalArrangement = Arrangement.spacedBy(K2.S)) {
                        K2SecondaryButton(
                            text = "مسح QR", icon = K2Icons.Scan, modifier = Modifier.weight(1f),
                            onClick = {
                                scanLauncher.launch(
                                    com.journeyapps.barcodescanner.ScanOptions()
                                        .setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                                        .setPrompt("وجّه الكاميرا على QR بتاع التحقق بخطوتين")
                                        .setBeepEnabled(false).setOrientationLocked(false),
                                )
                            },
                        )
                    }
                }
            }

            if (!info.isIt) {
                K2GroupHeader(if (info.fields.isEmpty()) "تفاصيل إضافية" else info.label)
                K2Card {
                    if (info.fields.isEmpty()) {
                        Text("مفيش حقول إضافية للنوع ده.", style = K2Type.Caption)
                    }
                    for (f in info.fields) ExtraField(f, extra, shown)
                    if (type == "wifi") {
                        K2SecondaryButton(
                            text = "مسح QR الشبكة", icon = K2Icons.Scan, modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                wifiScan.launch(
                                    com.journeyapps.barcodescanner.ScanOptions()
                                        .setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                                        .setPrompt("وجّه الكاميرا على QR بتاع الواي فاي")
                                        .setBeepEnabled(false).setOrientationLocked(false),
                                )
                            },
                        )
                    }
                }
            }

            K2GroupHeader("التنظيم")
            K2Group {
                FolderPicker(selected = cat, onSelect = { cat = it }, newFolders = newFolders)
                K2Divider()
                K2SwitchRow("مفضل", checked = fav) { fav = it }
            }

            K2GroupHeader("ملاحظات")
            K2Card {
                K2Field(
                    label = null, value = notes, onChange = { notes = it },
                    placeholder = "أي حاجة تحب تفتكرها…", singleLine = false,
                    minLines = if (type == "note") 8 else 3, modifier = Modifier.fillMaxWidth(),
                )
                if (type == "note") VoiceSection(extra)
            }

            if (orig != null && orig.history.isNotEmpty()) {
                K2SecondaryButton(
                    text = "السجل (${orig.history.size} نسخة قديمة)", icon = K2Icons.History,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { historyOpen = true },
                )
            }
            Spacer(Modifier.height(K2.S))
        }

        // Fixed footer: the primary action never scrolls away.
        Column(
            Modifier.fillMaxWidth().background(K2.Bg).padding(horizontal = K2.L, vertical = K2.M),
            verticalArrangement = Arrangement.spacedBy(K2.S),
        ) {
            err?.let { Text(it, style = K2Type.Caption.copy(color = K2.Danger)) }
            Row(horizontalArrangement = Arrangement.spacedBy(K2.S)) {
                K2PrimaryButton(text = saveLabel, onClick = { doSave() }, modifier = Modifier.weight(1f))
                K2SecondaryButton(
                    text = "إلغاء",
                    onClick = { if (dirty) confirmLeave = true else onCancel() },
                    modifier = Modifier.width(110.dp),
                )
            }
        }
    }

    if (typeDlg) {
        TypeGridDialog(
            selected = type,
            onPick = { typeDlg = false; type = it },
            onClose = { typeDlg = false },
        )
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = K2.Card,
            titleContentColor = K2.Text,
            textContentColor = K2.Dim,
            title = { Text("تخرج من غير حفظ؟", style = K2Type.RowTitle.copy(fontSize = 18.sp)) },
            text = { Text("فيه تعديلات لسه ما اتحفظتش وهتضيع.", style = K2Type.Body) },
            confirmButton = {
                TextButton(onClick = { confirmLeave = false; onCancel() }) {
                    Text("اخرج بدون حفظ", style = K2Type.Chip, color = K2.Danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLeave = false }) {
                    Text("كمّل التعديل", style = K2Type.Chip, color = K2.Primary)
                }
            },
        )
    }
    if (historyOpen && orig != null) {
        HistoryDialog(
            hist = orig.history,
            onRestore = { h -> username = h.username; password = h.password; url = h.url; historyOpen = false },
            onClose = { historyOpen = false },
        )
    }
}

@Composable
private fun ExtraField(f: Field, extra: MutableMap<String, String>, shown: MutableMap<String, Boolean>) {
    val value = extra[f.key] ?: ""
    if (f.secret) {
        val show = shown[f.key] == true
        SecretField(
            f.label, value, { extra[f.key] = it }, show, { shown[f.key] = !show },
            keyboardType = if (f.numeric) KeyboardType.Number else KeyboardType.Text,
        )
    } else {
        K2Field(
            label = f.label, value = value, onChange = { extra[f.key] = it },
            singleLine = !f.multiline, minLines = if (f.multiline) 3 else 1,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Live one-time code with a countdown; tap to copy. */
@Composable
fun TotpLive(secret: String) {
    val ctx = LocalContext.current
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(secret) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val r = Totp.generate(secret, now)
    if (r == null) {
        Text("المفتاح غير صالح", style = K2Type.Caption.copy(color = K2.Danger))
        return
    }
    val pretty = if (r.code.length == 6) r.code.substring(0, 3) + " " + r.code.substring(3) else r.code
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(K2.M)) {
        Text(pretty, style = K2Type.Mono.copy(fontSize = 20.sp, color = K2.Primary))
        Column(Modifier.weight(1f)) {
            Text("${r.secondsLeft} ث", style = K2Type.Caption)
            LinearProgressIndicator(
                progress = { r.secondsLeft.toFloat() / r.period },
                modifier = Modifier.fillMaxWidth().heightIn(max = 3.dp),
                color = K2.Primary, trackColor = K2.Field,
            )
        }
        K2TextAction("نسخ", onClick = { copySensitive(ctx, "totp", r.code) })
    }
}

@Composable
private fun HistoryDialog(hist: List<Entry>, onRestore: (Entry) -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(24.dp),
        containerColor = K2.Card,
        titleContentColor = K2.Text,
        textContentColor = K2.Dim,
        title = { Text("السجل", style = K2Type.RowTitle.copy(fontSize = 18.sp)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(K2.M)) {
                for (h in hist) HistoryRow(h, onRestore)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("إغلاق", style = K2Type.Chip, color = K2.Primary) } },
    )
}

@Composable
private fun HistoryRow(h: Entry, onRestore: (Entry) -> Unit) {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }
    Column {
        Text(fmt.format(Date(h.updatedAt)), style = K2Type.Caption)
        Text(h.username.ifBlank { "—" }, style = K2Type.RowSub)
        Text(if (show) h.password else "••••••••", style = K2Type.Body)
        Row {
            K2TextAction(if (show) "إخفاء" else "عرض", onClick = { show = !show })
            K2TextAction("نسخ", onClick = { copySensitive(ctx, "password", h.password) })
            K2TextAction("استرجاع", onClick = { onRestore(h) })
        }
    }
}

@Composable
private fun StrengthBar(p: String) {
    val lvl = Health.strength(p)
    val (label, color) = when (lvl) {
        0 -> "ضعيف جدًا" to K2Colors.Weak
        1 -> "ضعيف" to K2Colors.Fair
        2 -> "كويس" to K2Colors.Good
        else -> "قوي" to K2Colors.Strong
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(K2.S)) {
        for (i in 0..3) {
            Box(
                Modifier.weight(1f).height(5.dp).background(
                    if (i <= lvl) color else K2.Field,
                    RoundedCornerShape(3.dp),
                ),
            )
        }
        K2Badge(label, color)
    }
}

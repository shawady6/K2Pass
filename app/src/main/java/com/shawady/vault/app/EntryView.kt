package com.shawady.vault.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shawady.vault.core.Entry

private class ViewSpec(val label: String, val value: String, val secret: Boolean, val copy: String)

/** Read-only item screen: view + copy. Editing happens only after pressing "تعديل". */
@Composable
fun EntryView(e: Entry, folderName: String?, onEdit: () -> Unit, onClone: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val info = EntryTypes.of(e.type)
    val voice = remember(e.id) { mutableStateMapOf<String, String>().apply { putAll(e.extra) } }

    val specs = buildList {
        if (info.creds) {
            if (info.hasUser && e.username.isNotBlank()) add(ViewSpec("اسم المستخدم / الإيميل", e.username, false, "username"))
            if (e.password.isNotEmpty()) add(ViewSpec(info.passLabel, e.password, true, "password"))
            if (e.type == "login" && e.url.isNotBlank()) add(ViewSpec("الرابط", e.url, false, "url"))
            if (e.type == "login" && !e.extra[URLS_KEY].isNullOrBlank()) add(ViewSpec("روابط / تطبيقات تانية", e.extra[URLS_KEY]!!, false, "urls"))
        }
        for (f in info.fields) {
            val v = e.extra[f.key].orEmpty()
            if (v.isNotBlank()) add(ViewSpec(f.label, v, f.secret, f.key))
        }
        if (e.notes.isNotBlank()) add(ViewSpec("ملاحظات", e.notes, false, "notes"))
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = K2.L),
        verticalArrangement = Arrangement.spacedBy(K2.M),
    ) {
        K2Header(
            title = e.title,
            subtitle = info.label + (folderName?.let { " · $it" } ?: ""),
            onBack = onBack,
            actions = {
                if (e.favorite) Icon(K2Icons.Star, contentDescription = "مفضل", tint = K2Colors.Fav, modifier = Modifier.size(16.dp))
            },
        )

        Row(horizontalArrangement = Arrangement.spacedBy(K2.S)) {
            K2PrimaryButton(text = "تعديل", onClick = onEdit, icon = K2Icons.Edit, modifier = Modifier.weight(1f))
            K2SecondaryButton(text = "نسخ العنصر", onClick = onClone, modifier = Modifier.weight(1f))
        }

        if (e.type == "wifi") {
            K2PrimaryButton(
                text = "اتصل بالشبكة", icon = K2Icons.Wifi, modifier = Modifier.fillMaxWidth(),
                onClick = { WifiConnect.connect(ctx, e.extra["ssid"].orEmpty().ifBlank { e.title }, e.password, e.extra["security"].orEmpty()) },
            )
        }

        if (e.type == "login" && !e.totpSecret.isNullOrBlank()) {
            K2Card {
                Text("كود التحقق (TOTP)", style = K2Type.Section)
                TotpLive(e.totpSecret!!)
            }
        }

        if (specs.isNotEmpty()) {
            K2GroupHeader(if (info.creds) "البيانات" else info.label)
            K2Group {
                specs.forEachIndexed { i, s ->
                    if (i > 0) K2Divider()
                    ViewRow(s)
                }
            }
        }

        if (!e.extra[VOICE_KEY].isNullOrEmpty()) {
            K2Card { VoiceSection(voice, readOnly = true) }
        }
        Spacer(Modifier.height(K2.S))
    }
}

@Composable
private fun ViewRow(s: ViewSpec) {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = K2.L, end = K2.S, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(s.label, style = K2Type.Section)
            Text(
                if (s.secret && !show) "••••••••••" else s.value,
                style = K2Type.Body, maxLines = if (s.copy == "notes") 6 else 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (s.secret) K2TextAction(if (show) "إخفاء" else "عرض", onClick = { show = !show })
        IconButton(onClick = { copySensitive(ctx, s.copy, s.value) }, modifier = Modifier.size(38.dp)) {
            Icon(K2Icons.Copy, contentDescription = "نسخ", tint = K2.Primary.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        }
    }
}

/** Multi-select picker used to add items to / remove items from a folder in one go. */
@Composable
fun BulkPickDialog(
    title: String, confirmLabel: String, items: List<Entry>, hint: (Entry) -> String,
    onConfirm: (List<String>) -> Unit, onClose: () -> Unit,
) {
    val picked = remember { mutableStateListOf<String>() }
    var q by remember { mutableStateOf("") }
    val shown = items.filter { q.isBlank() || it.title.contains(q, true) || it.username.contains(q, true) }
    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(24.dp),
        containerColor = K2.Card,
        titleContentColor = K2.Text,
        textContentColor = K2.Dim,
        title = { Text(title, style = K2Type.RowTitle.copy(fontSize = 18.sp)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(K2.S)) {
                K2Field(
                    label = null, value = q, onChange = { q = it }, placeholder = "بحث",
                    modifier = Modifier.fillMaxWidth(),
                    leading = { Icon(K2Icons.Search, contentDescription = null, tint = K2.Dim, modifier = Modifier.size(18.dp)) },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    K2TextAction("تحديد الكل (${shown.size})", onClick = { shown.forEach { if (it.id !in picked) picked.add(it.id) } })
                    K2TextAction("إلغاء التحديد", onClick = { picked.clear() })
                }
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    if (shown.isEmpty()) Text("مفيش عناصر", style = K2Type.Caption)
                    for (it in shown) {
                        Row(
                            Modifier.fillMaxWidth().clickable { if (it.id in picked) picked.remove(it.id) else picked.add(it.id) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = it.id in picked,
                                onCheckedChange = { c -> if (c) picked.add(it.id) else picked.remove(it.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = K2.Primary, uncheckedColor = K2.Dim, checkmarkColor = K2.Ink,
                                ),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(it.title, style = K2Type.RowTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val h = hint(it)
                                if (h.isNotBlank()) Text(h, style = K2Type.Caption, maxLines = 1)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picked.isNotEmpty(), onClick = { onConfirm(picked.toList()); onClose() }) {
                Text("$confirmLabel (${picked.size})", style = K2Type.Chip, color = if (picked.isEmpty()) K2.Dim else K2.Primary)
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("إلغاء", style = K2Type.Chip, color = K2.Dim) } },
    )
}

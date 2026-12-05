package com.shawady.vault.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shawady.vault.core.Entry

/**
 * "Fix now": walks the weak / reused / stale passwords one item at a time.
 *
 * Safety rule: the stored password is only replaced after the user says the site accepted the new
 * one ([onApply]). Nothing here changes a password on a remote site by itself — it opens the site,
 * generates a replacement and copies it, then waits for the user's confirmation.
 */
@Composable
fun FixNowScreen(
    queue: List<Entry>,
    onApply: (Entry, String) -> Unit,
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    var fixed by remember { mutableIntStateOf(0) }
    var showOld by remember(index) { mutableStateOf(false) }
    // A fresh suggestion per item; regenerating is explicit so the copied one stays the copied one.
    var suggestion by remember(index) { mutableStateOf(Gen.password(16, true, true, true, true, false)) }

    val total = queue.size
    val done = index >= total
    val e = if (done) null else queue[index]

    fun next() { index++; fixed++ }
    fun skip() { index++ }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = K2.L),
        verticalArrangement = Arrangement.spacedBy(K2.M),
    ) {
        K2Header(
            "صلّح دلوقتي",
            if (done) "خلصت" else "${index + 1} من $total",
            onBack = onClose,
        )

        if (done) {
            K2Card {
                Text("خلصت المراجعة", style = K2Type.Title)
                Spacer(Modifier.height(K2.S))
                Text(
                    if (fixed == 0) "مفيش حاجة اتغيرت. تقدر ترجع للخزنة في أي وقت."
                    else "اتغيّر $fixed باسورد. الباقي سيبناه زي ما هو.",
                    style = K2Type.Body, color = K2.Dim,
                )
                Spacer(Modifier.height(K2.M))
                K2PrimaryButton("تم", onClick = onClose, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(K2.ScreenBottomSpace))
            return@Column
        }

        val info = EntryTypes.of(e!!.type)

        K2Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.type == "login") Avatar(e.title, 40.dp) else IconTile(info.icon, info.color)
                Spacer(Modifier.width(K2.M))
                Column(Modifier.weight(1f)) {
                    Text(e.title, style = K2Type.RowTitle)
                    Text(info.label, style = K2Type.Caption, color = K2.Dim)
                }
                K2Badge(
                    when (Health.strength(e.password)) { 0 -> "ضعيف جدًا"; 1 -> "ضعيف"; 2 -> "كويس"; else -> "قوي" },
                    when (Health.strength(e.password)) {
                        0 -> K2Colors.Weak
                        1 -> K2Colors.Fair
                        2 -> K2Colors.Good
                        else -> K2Colors.Strong
                    },
                )
            }
            Spacer(Modifier.height(K2.M))
            Text(e.username.ifBlank { "مفيش اسم مستخدم" }, style = K2Type.Body)
            if (e.url.isNotBlank()) {
                Text(e.url, style = K2Type.Caption, color = K2.Dim)
            }
        }

        K2GroupHeader("الباسورد الحالي")
        K2Group {
            K2Row(
                title = if (showOld) e.password else "••••••••••",
                subtitle = "ده اللي في الخزنة دلوقتي",
                trailing = {
                    K2TextAction(if (showOld) "إخفاء" else "عرض", onClick = { showOld = !showOld })
                    K2IconButton(K2Icons.Copy, "نسخ", { copySensitive(ctx, "password", e.password) }, tint = K2.Primary)
                },
                minHeight = 56.dp,
            )
        }

        K2GroupHeader("البديل المقترح")
        K2Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    suggestion,
                    style = K2Type.Mono.copy(fontSize = 17.sp),
                    modifier = Modifier.weight(1f),
                )
                K2IconButton(K2Icons.Sync, "اقتراح تاني", { suggestion = Gen.password(16, true, true, true, true, false) })
                K2IconButton(K2Icons.Copy, "نسخ البديل", { copySensitive(ctx, "password", suggestion) }, tint = K2.Primary)
            }
            Spacer(Modifier.height(K2.M))
            K2PrimaryButton(
                text = if (e.url.isNotBlank()) "افتح الموقع" else "مفيش رابط — انسخ البديل",
                onClick = {
                    copySensitive(ctx, "password", suggestion)
                    val u = e.url.trim()
                    if (u.isNotBlank()) {
                        try {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(if (u.startsWith("http")) u else "https://$u"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        } catch (ex: Exception) {
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                icon = K2Icons.Sync,
            )
            Spacer(Modifier.height(K2.S))
            K2SecondaryButton(
                text = "غيّرت الباسورد — احفظ الجديد",
                onClick = { onApply(e, suggestion); next() },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text(
            "الخزنة ما بتتغيّرش غير لما تأكد إن الموقع قبل الباسورد الجديد. لو حصلت مشكلة، " +
                "سيبها زي ما هي وارجع لها بعدين.",
            style = K2Type.Caption, color = K2.Dim,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(K2.M)) {
            K2TextAction("تخطّى", onClick = { skip() })
            K2TextAction("بعدين", onClick = onClose)
        }
        Spacer(Modifier.height(K2.ScreenBottomSpace))
    }
}

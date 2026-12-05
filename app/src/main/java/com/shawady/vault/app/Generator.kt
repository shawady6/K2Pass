package com.shawady.vault.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DigitColor = Color(0xFF6FA8FF)
private val SymbolColor = Color(0xFFFF8AC8)

/** Generator tab: Password / Passphrase / Username. [onCreate] opens a new item with the result filled in. */
@Composable
fun GeneratorScreen(onCreate: (mode: Int, value: String) -> Unit) {
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("generator", 0) }
    var mode by remember { mutableIntStateOf(0) }
    // password
    var len by remember { mutableStateOf(sp.getInt("len", 16).toFloat()) }
    var up by remember { mutableStateOf(sp.getBoolean("up", true)) }
    var lo by remember { mutableStateOf(sp.getBoolean("lo", true)) }
    var dg by remember { mutableStateOf(sp.getBoolean("dg", true)) }
    var sy by remember { mutableStateOf(sp.getBoolean("sy", true)) }
    var amb by remember { mutableStateOf(sp.getBoolean("amb", false)) }
    // passphrase
    var words by remember { mutableIntStateOf(sp.getInt("words", 4)) }
    var sep by remember { mutableStateOf(sp.getString("sep", "-") ?: "-") }
    var cap by remember { mutableStateOf(sp.getBoolean("cap", true)) }
    var num by remember { mutableStateOf(sp.getBoolean("num", false)) }
    // username
    var ukind by remember { mutableIntStateOf(0) }
    var email by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }

    var tick by remember { mutableIntStateOf(0) }
    fun save() = sp.edit().putInt("len", len.toInt()).putBoolean("up", up).putBoolean("lo", lo).putBoolean("dg", dg)
        .putBoolean("sy", sy).putBoolean("amb", amb).putInt("words", words).putString("sep", sep)
        .putBoolean("cap", cap).putBoolean("num", num).apply()

    // recomputed on every state change or tick
    @Suppress("UNUSED_EXPRESSION") tick
    val result = when (mode) {
        0 -> Gen.password(len.toInt(), up, lo, dg, sy, amb)
        1 -> Gen.passphrase(ctx, words, sep, cap, num)
        else -> Gen.username(ctx, ukind, email, domain)
    }
    val shownResult = remember(result) { result }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = K2.L),
        verticalArrangement = Arrangement.spacedBy(K2.M),
    ) {
        K2Header("المولّد", "باسورد قوي من غير ما تفكر")

        K2ChipStrip {
            K2Chip("باسورد", mode == 0) { mode = 0 }
            K2Chip("عبارة مرور", mode == 1) { mode = 1 }
            K2Chip("اسم مستخدم", mode == 2) { mode = 2 }
        }

        // Result first: one line, no wrapping, with the two actions next to it.
        K2Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val styled = buildAnnotatedString {
                    for (c in shownResult) {
                        val col = when {
                            c.isDigit() -> DigitColor
                            !c.isLetterOrDigit() && c != '-' && c != '.' && c != '@' -> SymbolColor
                            else -> Color.Unspecified
                        }
                        withStyle(SpanStyle(color = col)) { append(c) }
                    }
                }
                if (shownResult.isEmpty()) {
                    Text("اكتب الإيميل / الدومين تحت", style = K2Type.RowSub, modifier = Modifier.weight(1f))
                } else {
                    Text(
                        styled, style = K2Type.Mono.copy(fontSize = 17.sp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.width(K2.S))
                K2IconButton(K2Icons.Sync, "جديد", { tick++ }, tint = K2.Dim)
                K2IconButton(K2Icons.Copy, "نسخ", {
                    if (shownResult.isNotEmpty()) copySensitive(ctx, "K2Pass", shownResult)
                }, tint = K2.Primary)
            }
            K2PrimaryButton(
                text = "إنشاء عنصر بالنتيجة دي",
                onClick = { if (shownResult.isNotEmpty()) onCreate(mode, shownResult) },
                modifier = Modifier.fillMaxWidth(), enabled = shownResult.isNotEmpty(),
            )
        }

        when (mode) {
            0 -> {
                K2GroupHeader("خيارات الباسورد")
                K2Group {
                    Box(Modifier.padding(K2.L)) {
                        K2Stepper(
                            value = len.toInt(), min = 8, max = 64,
                            onChange = { len = it.toFloat(); save() },
                            label = "الطول", modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    K2Divider()
                    K2SwitchRow("حروف كبيرة A–Z", checked = up) { up = it; save() }
                    K2Divider()
                    K2SwitchRow("حروف صغيرة a–z", checked = lo) { lo = it; save() }
                    K2Divider()
                    K2SwitchRow("أرقام 0–9", checked = dg) { dg = it; save() }
                    K2Divider()
                    K2SwitchRow("رموز !@#\$%^&*", checked = sy) { sy = it; save() }
                    K2Divider()
                    K2SwitchRow("تجنّب الحروف المتشابهة", subtitle = "l I O 0", checked = amb) { amb = it; save() }
                }
            }
            1 -> {
                K2GroupHeader("خيارات عبارة المرور")
                K2Group {
                    Box(Modifier.padding(K2.L)) {
                        K2Stepper(
                            value = words, min = 3, max = 10,
                            onChange = { words = it; save() },
                            label = "عدد الكلمات", modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    K2Divider()
                    Box(Modifier.padding(K2.L)) {
                        K2Field(
                            label = "الفاصل", value = sep, onChange = { sep = it.take(3); save() },
                            placeholder = "-", modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    K2Divider()
                    K2SwitchRow("أول حرف كابيتال", checked = cap) { cap = it; save() }
                    K2Divider()
                    K2SwitchRow("إضافة رقم", checked = num) { num = it; save() }
                    K2Divider()
                    Box(Modifier.padding(K2.L)) {
                        Text("قايمة الكلمات: EFF Long (7776 كلمة، بدون إنترنت).", style = K2Type.Caption)
                    }
                }
            }
            else -> {
                K2GroupHeader("خيارات اسم المستخدم")
                K2Card {
                    K2ChipStrip {
                        K2Chip("إيميل بـ +", ukind == 0) { ukind = 0 }
                        K2Chip("كل الإيميلات", ukind == 1) { ukind = 1 }
                        K2Chip("كلمات عشوائية", ukind == 2) { ukind = 2 }
                    }
                    when (ukind) {
                        0 -> K2Field(
                            label = "إيميلك (مطلوب)", value = email, onChange = { email = it.trim() },
                            placeholder = "you@gmail.com", modifier = Modifier.fillMaxWidth(),
                        )
                        1 -> K2Field(
                            label = "الدومين", value = domain, onChange = { domain = it.trim() },
                            placeholder = "example.com", modifier = Modifier.fillMaxWidth(),
                        )
                        else -> Text("كلمات عشوائية من القايمة المحلية.", style = K2Type.Caption)
                    }
                }
            }
        }
        Spacer(Modifier.height(K2.S))
    }
}

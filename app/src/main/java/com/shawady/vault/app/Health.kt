package com.shawady.vault.app

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shawady.vault.core.Entry

/**
 * Vault health: weak, reused and old passwords, plus stale network-device credentials.
 * Everything runs on the unlocked list in memory; nothing leaves the device.
 */
object Health {
    class Report(
        val weak: List<Entry>,
        val reused: List<List<Entry>>,
        val old: List<Entry>,
        val stale: List<Entry>,
        val total: Int,
    )

    private val common = listOf(
        "password", "123456", "qwerty", "admin", "letmein", "welcome", "iloveyou", "abc123",
        "111111", "000000", "1q2w3e", "monkey", "dragon", "login", "passw0rd", "p@ssw0rd",
    )
    private const val YEAR_MS = 365L * 24 * 3600 * 1000

    /** Router / switch / firewall / server credentials that have not changed in a long time. */
    private const val DEVICE_STALE_MS = 180L * 24 * 3600 * 1000

    fun isWeak(p: String): Boolean {
        if (p.length < 10) return true
        var classes = 0
        if (p.any { it.isLowerCase() }) classes++
        if (p.any { it.isUpperCase() }) classes++
        if (p.any { it.isDigit() }) classes++
        if (p.any { !it.isLetterOrDigit() }) classes++
        if (classes < 3) return true
        if (p.toSet().size <= 3) return true
        val l = p.lowercase()
        return common.any { it in l }
    }

    /** 0 = weak, 1 = fair, 2 = good, 3 = strong (heuristic, offline). */
    fun strength(p: String): Int {
        if (isWeak(p)) return if (p.length < 8) 0 else 1
        val classes = listOf(p.any { it.isLowerCase() }, p.any { it.isUpperCase() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() }).count { it }
        return if (p.length >= 16 && classes == 4) 3 else 2
    }

    /** Devices whose password is old enough to be worth rotating (routers, switches, firewalls, servers, AD). */
    private fun isNetworkDevice(type: String) =
        type == "router" || type == "switch" || type == "firewall" || type == "server" || type == "ad" || type == "device"

    fun analyze(all: List<Entry>, now: Long): Report {
        val logins = all.filter { !it.deleted && it.trashedAt == 0L && it.password.isNotEmpty() }
        val weak = logins.filter { isWeak(it.password) }
        val reused = logins.groupBy { it.password }.values.filter { it.size > 1 }
        val old = logins.filter { now - it.updatedAt > YEAR_MS }
        val stale = logins.filter { isNetworkDevice(it.type) && now - it.updatedAt > DEVICE_STALE_MS }
        return Report(weak, reused, old, stale, logins.size)
    }

    /**
     * The "fix now" queue: every weak or reused password once, weakest first, then oldest.
     * A reused password appears as many items as it is used on, which is what the user has to fix.
     */
    fun fixQueue(all: List<Entry>, now: Long): List<Entry> {
        val r = analyze(all, now)
        val seen = LinkedHashSet<String>()
        return (r.weak + r.reused.flatten() + r.stale)
            .filter { seen.add(it.id) }
            .sortedWith(compareBy<Entry> { strength(it.password) }.thenBy { it.updatedAt })
    }

    /** One line for the Tools row, e.g. "3 ضعيفة · 2 مكررة". */
    fun summary(r: Report): String {
        val parts = mutableListOf<String>()
        if (r.weak.isNotEmpty()) parts += "${r.weak.size} ضعيف"
        if (r.reused.isNotEmpty()) parts += "${r.reused.sumOf { it.size }} مكرر"
        if (r.stale.isNotEmpty()) parts += "${r.stale.size} جهاز قديم"
        return if (parts.isEmpty()) "كل حاجة تمام" else parts.joinToString(" · ")
    }
}

@Composable
fun HealthScreen(entries: List<Entry>, onOpen: (Entry) -> Unit, onFix: () -> Unit, onBack: () -> Unit) {
    val now = System.currentTimeMillis()
    val r = remember(entries) { Health.analyze(entries, now) }
    val queue = remember(entries) { Health.fixQueue(entries, now) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = K2.L),
        verticalArrangement = Arrangement.spacedBy(K2.M),
    ) {
        K2Header("صحة الخزنة", "${r.total} عنصر فيه باسورد", onBack = onBack)

        K2Card {
            Text(
                if (queue.isEmpty()) "مفيش باسورد ضعيف ولا مكرر. تمام." else "${queue.size} باسورد محتاج تعديل",
                style = K2Type.RowTitle,
            )
            Spacer(Modifier.height(K2.S))
            Text(
                "كل الفحص بيحصل على الجهاز. الباسوردات مش بتخرج منه.",
                style = K2Type.Caption, color = K2.Dim,
            )
            Spacer(Modifier.height(K2.M))
            K2PrimaryButton(
                text = if (queue.isEmpty()) "مفيش حاجة تتصلح" else "صلّح دلوقتي (${queue.size})",
                onClick = onFix,
                enabled = queue.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        HealthGroup("باسوردات ضعيفة (${r.weak.size})", "قصيرة أو بسيطة أو شائعة", r.weak, onOpen)
        HealthGroup(
            "باسوردات مكررة (${r.reused.sumOf { it.size }})",
            "نفس الباسورد على أكتر من عنصر",
            r.reused.flatten(), onOpen,
        )
        HealthGroup("باسوردات قديمة (${r.old.size})", "ما اتغيرتش من أكتر من سنة", r.old, onOpen)
        HealthGroup(
            "أجهزة وشبكات قديمة (${r.stale.size})",
            "راوتر / سويتش / فايروول / سيرفر — باسورد ما اتغيرش من 6 شهور",
            r.stale, onOpen,
        )
        Spacer(Modifier.height(K2.ScreenBottomSpace))
    }
}

@Composable
private fun HealthGroup(title: String, hint: String, list: List<Entry>, onOpen: (Entry) -> Unit) {
    K2GroupHeader(title)
    K2Group {
        if (list.isEmpty()) {
            K2Row(title = "لا يوجد", subtitle = hint)
        } else {
            list.forEachIndexed { i, e ->
                if (i > 0) K2Divider()
                val info = EntryTypes.of(e.type)
                K2Row(
                    title = e.title,
                    subtitle = e.username.ifBlank { hint },
                    leading = { if (e.type == "login") Avatar(e.title, 40.dp) else IconTile(info.icon, info.color) },
                    trailing = {
                        K2Badge(
                            when (Health.strength(e.password)) {
                                0 -> "ضعيف جدًا"
                                1 -> "ضعيف"
                                2 -> "كويس"
                                else -> "قوي"
                            },
                            when (Health.strength(e.password)) {
                                0 -> K2Colors.Weak
                                1 -> K2Colors.Fair
                                2 -> K2Colors.Good
                                else -> K2Colors.Strong
                            },
                        )
                    },
                    onClick = { onOpen(e) },
                )
            }
        }
    }
}

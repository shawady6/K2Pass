package com.shawady.vault.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.shawady.vault.core.BiometricUnlock
import com.shawady.vault.core.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One soft, rounded text-field look for the whole app (no hard outlines until focused). */
@Composable
fun k2FieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
    unfocusedBorderColor = Color.Transparent,
    disabledBorderColor = Color.Transparent,
    focusedBorderColor = MaterialTheme.colorScheme.primary,
)

/** Text field for secrets with an eye button that shows / hides the value. */
@Composable
fun SecretField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    show: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Password,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onDone: (() -> Unit)? = null,
) {
    OutlinedTextField(
        colors = k2FieldColors(),
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = if (onDone != null) ImeAction.Done else ImeAction.Default),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        shape = RoundedCornerShape(16.dp),
        trailingIcon = {
            IconButton(onClick = onToggle) {
                Icon(
                    imageVector = if (show) EyeIcons.EyeOff else EyeIcons.Eye,
                    contentDescription = if (show) "إخفاء" else "إظهار",
                )
            }
        },
        modifier = modifier,
    )
}

@Composable
fun PasswordField(label: String, value: String, enabled: Boolean = true, onDone: (() -> Unit)? = null, onChange: (String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    SecretField(label, value, onChange, show, { show = !show }, enabled, onDone = onDone)
}

/**
 * Shared unlock screen (used by the app and by the autofill auth screen).
 * Tries biometrics automatically when enabled; PIN (if set up) or the master password are alternatives.
 * Wrong master password => exponential delay (1s, 2s, 4s ... max 30s). Wrong PIN => 5 tries then PIN is removed.
 * On success the caller owns the returned key and must wipe it.
 */
@Composable
fun UnlockScreen(
    activity: FragmentActivity,
    store: VaultStore,
    onUnlocked: (VaultCrypto.VaultFile, ByteArray) -> Unit,
    subtitle: String = "الخزنة مقفولة",
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    var pw by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val limiter = remember { AttemptLimiter(activity.applicationContext) }
    val scope = rememberCoroutineScope()
    val bio = remember { BiometricUnlock(activity) }
    val blob = remember { store.loadBlob() }
    val bioOk = blob != null && bio.isAvailable() && store.biometricStillAllowed()
    val pinStore = remember { PinStore(activity.applicationContext) }
    var pinOk by remember { mutableStateOf(pinStore.isSet() && store.biometricStillAllowed()) }
    var usePin by remember { mutableStateOf(pinOk) }
    var showSecret by remember { mutableStateOf(false) }

    fun tryBio() {
        if (!bioOk || blob == null) return
        bio.unlock(
            blob,
            onKey = { k ->
                try {
                    onUnlocked(store.load(), k)
                } catch (e: Exception) {
                    k.fill(0)
                    error = "مقدرناش نفتح الخزنة"
                }
            },
            onError = { msg -> error = msg },
        )
    }

    LaunchedEffect(Unit) { tryBio() }

    fun submit() {
        if (busy) return
        val wait = limiter.secondsLeft()
        if (wait > 0) { error = "محاولات كتير غلط. استنى $wait ثانية."; return }
        busy = true
        error = null
        val chars = pw.toCharArray()
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                try {
                    val f = store.load()
                    Pair(f, VaultCrypto.unlock(f, chars))
                } catch (e: Exception) {
                    null
                } finally {
                    chars.fill('\u0000')
                }
            }
            if (result == null) {
                limiter.fail()
                val w = limiter.secondsLeft()
                error = if (w > 0) "كلمة المرور غير صحيحة. استنى $w ثانية قبل المحاولة الجاية." else "كلمة المرور غير صحيحة"
                busy = false
            } else {
                limiter.reset()
                store.markMasterUnlock()
                pw = ""
                busy = false
                onUnlocked(result.first, result.second)
            }
        }
    }

    fun submitPin() {
        if (busy) return
        busy = true
        error = null
        val chars = pin.toCharArray()
        scope.launch {
            val key = withContext(Dispatchers.Default) {
                try {
                    pinStore.unlock(chars)
                } finally {
                    chars.fill('\u0000')
                }
            }
            busy = false
            pin = ""
            if (key == null) {
                if (!pinStore.isSet()) {
                    pinOk = false
                    usePin = false
                    error = "اتمسح الـ PIN بعد محاولات غلط. استخدم الماستر باسورد."
                } else {
                    error = "PIN غلط (باقي ${pinStore.attemptsLeft()} محاولات)"
                }
            } else {
                try {
                    onUnlocked(store.load(), key)
                } catch (e: Exception) {
                    key.fill(0)
                    error = "مقدرناش نفتح الخزنة"
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandHero("K2Pass", subtitle)
        Spacer(Modifier.height(20.dp))

        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (bioOk) {
                    FilledTonalButton(
                        onClick = { tryBio() }, enabled = !busy,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) { Text("افتح بالبصمة / الوجه") }
                    Text(
                        "أو", color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
                if (usePin) {
                    SecretField(
                        label = "PIN", value = pin, onChange = { v -> pin = v.filter { it.isDigit() } },
                        show = showSecret, onToggle = { showSecret = !showSecret }, enabled = !busy,
                        keyboardType = KeyboardType.NumberPassword,
                        onDone = { if (pin.length >= PinStore.MIN_LEN) submitPin() },
                    )
                } else {
                    SecretField(
                        label = "الماستر باسورد", value = pw, onChange = { pw = it },
                        show = showSecret, onToggle = { showSecret = !showSecret }, enabled = !busy,
                        onDone = { if (pw.isNotEmpty()) submit() },
                    )
                }
                error?.let {
                    Text(
                        it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)).padding(10.dp),
                    )
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)))
                Button(
                    onClick = { if (usePin) submitPin() else submit() },
                    enabled = !busy && (if (usePin) pin.length >= PinStore.MIN_LEN else pw.isNotEmpty()),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text(if (busy) "جاري الفتح..." else if (usePin) "فتح بالـ PIN" else "فتح") }
                if (usePin) {
                    TextButton(onClick = { usePin = false; error = null }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("استخدم الماستر باسورد") }
                } else if (pinOk) {
                    TextButton(onClick = { usePin = true; error = null }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("استخدم PIN") }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        extra()
    }
}


/** Persistent (survives app restarts) back-off for wrong master passwords: free 3 tries, then 10s doubling up to 15 min. */
class AttemptLimiter(ctx: android.content.Context) {
    private val p = ctx.getSharedPreferences("k2_attempts", android.content.Context.MODE_PRIVATE)
    fun secondsLeft(): Long = ((p.getLong("until", 0L) - System.currentTimeMillis()) / 1000L + 1).coerceAtLeast(0)
        .let { if (p.getLong("until", 0L) <= System.currentTimeMillis()) 0 else it }
    fun fail() {
        val n = p.getInt("fails", 0) + 1
        val delayMs = if (n < 3) 0L else minOf(15 * 60_000L, 10_000L shl minOf(n - 3, 7))
        p.edit().putInt("fails", n).putLong("until", System.currentTimeMillis() + delayMs).apply()
    }
    fun reset() { p.edit().clear().apply() }
}


/** One tappable line of a settings/tools list: tinted icon tile, title, one-line hint, chevron. Group several inside a [GlassCard]. */
@Composable
fun ToolRow(icon: ImageVector, title: String, hint: String, tint: Color = BrandViolet, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        IconTile(icon, tint, 44.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(K2Icons.Back, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}


/** A setting with a title, optional hint and a switch; the whole row is tappable. */
@Composable
fun SwitchRow(title: String, hint: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Small coloured status line: a dot and a label ("مُفعّل" / "غير مُفعّل"). */
@Composable
fun StatusLine(on: Boolean, onText: String, offText: String) {
    val c = if (on) K2Colors.Strong else K2Colors.Fair
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).background(c, RoundedCornerShape(5.dp)))
        Text(if (on) onText else offText, color = c, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Logo on a soft glow, with title and subtitle: the top of the lock and setup screens. */
@Composable
fun BrandHero(title: String, subtitle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(168.dp)) {
            Box(
                Modifier.size(168.dp).background(
                    Brush.radialGradient(listOf(BrandViolet.copy(alpha = 0.38f), BrandCyan.copy(alpha = 0.10f), Color.Transparent)),
                    RoundedCornerShape(84.dp),
                ),
            )
            LogoMark(88.dp)
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

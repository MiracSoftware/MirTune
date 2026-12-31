package com.mir.mirtune

import androidx.compose.animation.AnimatedVisibility
import kotlinx.coroutines.delay
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.produceState
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Switch
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.pow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf

private val Accent = Color(0xF2FFFFFF)
private val Glass = Color(0x26FFFFFF)
private val Edge = Color(0x40FFFFFF)
private val PanelColor = Color(0xF22B2C30)
private val Muted = Color(0xFFE0E2E6)
private val OnAccent = Color(0xFF17181C)
private val Danger = Color(0xFFFF9A90)
private val Scheme = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    secondaryContainer = Edge,
    surfaceContainerHigh = Color(0xFF2B2C30),
    surfaceContainerHighest = Glass,
    onSurface = Color.White,
    onSurfaceVariant = Muted,
    outline = Edge,
)
private val CardShape = RoundedCornerShape(18.dp)

@Composable
fun App(
    onChange: (Settings) -> Unit,
    onPower: (Boolean) -> Unit,
    onAddTile: () -> Unit,
    onAuto: () -> Unit,
    onUndo: () -> Unit,
) {
    val s by Repo.settings.collectAsState()
    val status by Repo.status.collectAsState()
    MaterialTheme(colorScheme = Scheme) {
        Box(Modifier.fillMaxSize()) {
            // Sabit arka plan: sayfa kayarken veya kartlar açılırken kırılmaz. Kırparak her ekranı doldurur.
            Image(
                painterResource(R.drawable.bg),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().blur(36.dp),
                contentScale = ContentScale.Crop,
            )
            Box(Modifier.fillMaxSize().background(Color(0x66000000))) // yazılar resme karışmasın
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Header(status, onPower)
                UpdateCard()
                AnimatedVisibility(status.running) { CompareButton() }
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Choice("Ev", !s.outdoor, Modifier.weight(1f).height(48.dp)) { onChange(s.copy(outdoor = false)) }
                    Choice("Açık hava", s.outdoor, Modifier.weight(1f).height(48.dp)) { onChange(s.copy(outdoor = true)) }
                }
                Card {
                    Title("Ses modu")
                    ModePicker(s, onChange)
                    Hint("Önerilen mesafe: ${s.usage.distance}, telefon yatay (tahmini).")
                }
                if (Repo.surroundSupported) {
                    SwitchRow("Sanal surround", "Sesi daha geniş duyurmayı dener.", s.surround) {
                        onChange(s.copy(surround = it))
                    }
                }
                SpatialCard(s, onChange)
                VibeCard(s, onChange)
                if (s.isCustom()) {
                    Card {
                        Title("Ekolayzer (dB)")
                        Curve(s)
                        Row(Modifier.fillMaxWidth()) {
                            SLIDER_HZ.forEachIndexed { i, hz ->
                                val label = if (hz >= 1000) "${(hz / 1000).toInt()}k" else "${hz.toInt()}"
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(signed(s.gains[i]), color = Color.White, fontSize = 11.sp)
                                    VerticalSlider(s.gains[i], label) { v ->
                                        val current = Repo.settings.value
                                        onChange(current.copy(gains = current.gains.toMutableList().also { it[i] = v }))
                                    }
                                    Text(label, color = Muted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    Card {
                        Labeled("Bas gücü", "%${(s.bass * 100).roundToInt()}", s.bass, 0f..1f, title = true) {
                            onChange(s.copy(bass = it))
                        }
                    }
                } else {
                    Card {
                        Title("Ekolayzer")
                        Hint("${s.mode} modu kendi ayarını arka planda uygular. Elle ayarlamak için Özel'e dokun.")
                    }
                }
                AutoCard(onAuto, onUndo)
                Advanced(s, onChange)
                val tileAdded by Repo.tileAdded.collectAsState()
                if (!tileAdded) {
                    TextButton(onClick = onAddTile, modifier = Modifier.fillMaxWidth()) {
                        Text("Hızlı panele aç/kapat tuşu ekle")
                    }
                }
                PresetBar(s, onChange)
                val context = LocalContext.current
                Hint("Sürüm ${remember { installedVersion(context) }}")
            }
        }
    }
}

/** Basılı tutma menüsü: ortada başlık, altında kart, en altta "Bitti". Boşluğa dokununca kapanır. */
@Composable
fun QuickPanel(
    onChange: (Settings) -> Unit,
    onPower: (Boolean) -> Unit,
    onOpenApp: () -> Unit,
    onClose: () -> Unit,
) {
    val s by Repo.settings.collectAsState()
    val status by Repo.status.collectAsState()
    MaterialTheme(colorScheme = Scheme) {
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onClose() } }
                .safeDrawingPadding().padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("MirTune", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Card(
                    // Kartın içine dokunmak menüyü kapatmaz.
                    Modifier.background(PanelColor, CardShape).pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Title(if (status.running) "Açık" else "Kapalı", Modifier.weight(1f))
                        Switch(status.running, onPower, Modifier.semantics { contentDescription = "MirTune aç/kapat" })
                    }
                    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val half = Modifier.weight(1f).height(40.dp)
                        Choice("Ev", !s.outdoor, half) { onChange(s.copy(outdoor = false)) }
                        Choice("Açık hava", s.outdoor, half) { onChange(s.copy(outdoor = true)) }
                    }
                    ModePicker(s, onChange)
                    if (s.isCustom()) {
                        Labeled("Bas gücü", "%${(s.bass * 100).roundToInt()}", s.bass, 0f..1f) {
                            onChange(s.copy(bass = it))
                        }
                    }
                    Text("3B ses", color = Color.White, fontSize = 14.sp)
                    SpatialChoices(s, onChange)
                    val saved by Repo.saved.collectAsState()
                    PresetGrid(saved, { s.matches(it) }) { onChange(s.load(it)) }
                    if (Repo.surroundSupported) {
                        SwitchRow("Sanal surround", null, s.surround) { onChange(s.copy(surround = it)) }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = onOpenApp) { Text("Uygulamayı aç") }
                        TextButton(onClick = onClose) { Text("Bitti") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpatialChoices(s: Settings, onChange: (Settings) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("Kapalı" to 0f, "Hafif" to 0.5f, "Güçlü" to 1f).forEach { (name, value) ->
            Choice(name, s.spatial == value, Modifier.weight(1f).height(40.dp)) { onChange(s.copy(spatial = value)) }
        }
    }
}

@Composable
private fun SpatialCard(s: Settings, onChange: (Settings) -> Unit) {
    Card {
        Title("3B ses")
        SpatialChoices(s, onChange)
        val session by Repo.session.collectAsState()
        if (s.spatial > 0f && session == null) Hint("Yankı için çalan uygulama bekleniyor.")
        Hint("Sesi genişletir ve çevresine yankı ekler; bas ortada kalır. 5.1 değildir.")
    }
}

@Composable
private fun VibeCard(s: Settings, onChange: (Settings) -> Unit) {
    val context = LocalContext.current
    Card {
        Title("Titreşim")
        Source.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { src ->
                    Chip(src.title, s.has(src), Modifier.weight(1f).height(40.dp)) { onChange(s.toggled(src)) }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        if (s.sources == 0) return@Card
        val now by produceState(System.currentTimeMillis(), s.boostUntil) {
            while (true) {
                value = System.currentTimeMillis()
                delay(10_000)
            }
        }
        val percent = (s.vibe * powerCap(s, now) * 100).roundToInt()
        Labeled("Titreşim gücü", "%$percent", s.vibe, 0.2f..1f) { onChange(s.copy(vibe = it)) }
        if (s.has(Source.SUB)) SubRange(s, onChange)
        if (s.has(Source.KICK)) {
            Text("Kick dokusu", color = Color.White, fontSize = 14.sp)
            Picker(KICK_STYLES.map { it.first }, s.kickStyle) { onChange(s.copy(kickStyle = it)) }
            if (s.kickStyle == 0) {
                Labeled("Kick süresi", "${s.kickMs.roundToInt()} ms", s.kickMs, 20f..100f) { onChange(s.copy(kickMs = it)) }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val conductor = { beat: Beat ->
                Conductor().next(beat, s, SystemClock.elapsedRealtime())?.let { Haptics.play(context, it) }
            }
            TextButton(onClick = { conductor(Beat(kick = true)) }, enabled = s.has(Source.KICK)) { Text("Kick'i dene") }
            TextButton(
                onClick = { Haptics.play(context, Command.Play(pulseTrain((s.subLo + s.subHi) / 2, 10, s.vibe * powerCap(s, now)))) },
                enabled = s.has(Source.SUB),
            ) { Text("Sub'ı dene") }
        }
        Boost(s, now, onChange)
    }
}

@Composable
private fun SubRange(s: Settings, onChange: (Settings) -> Unit) {
    val session by Repo.session.collectAsState()
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Sub bas aralığı", color = Color.White, fontSize = 14.sp)
            Text("${s.subLo.roundToInt()}–${s.subHi.roundToInt()} Hz", color = Color.White, fontSize = 14.sp)
        }
        RangeSlider(
            s.subLo..s.subHi,
            { r ->
                if (r.endInclusive - r.start >= 6f) {
                    onChange(s.copy(subLo = r.start.roundToInt().toFloat(), subHi = r.endInclusive.roundToInt().toFloat()))
                }
            },
            valueRange = 30f..63f,
            modifier = Modifier.semantics { contentDescription = "Sub bas aralığı" },
        )
        Hint(if (session != null) "Çalan uygulama dinleniyor." else "Sub bas için çalan uygulama bekleniyor.")
    }
}

/** Motor normalde %70'i geçmez; kullanıcı isterse bir saatliğine %100. */
@Composable
private fun Boost(s: Settings, now: Long, onChange: (Settings) -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (boosted(s, now)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val minutes = ((s.boostUntil - now + 59_999) / 60_000).coerceAtMost(60)
            Text("Sınırlar zorlanıyor · $minutes dk", Modifier.weight(1f), color = Color.White, fontSize = 14.sp)
            TextButton(onClick = { onChange(s.copy(boostUntil = 0)) }) { Text("Durdur") }
        }
    } else {
        Choice("Sınırları zorla (1 saat)", false, Modifier.fillMaxWidth().height(40.dp)) { asking = true }
    }
    if (asking) {
        GlassDialog("Sınırları zorla", { asking = false }) {
            Hint("Motor 1 saat boyunca %100 güçte çalışır, sonra %70'e döner. Uzun süreli kullanım motoru yorabilir.")
            DialogButtons("Zorla", { asking = false }) {
                onChange(s.copy(boostUntil = System.currentTimeMillis() + BOOST_MS))
                asking = false
            }
        }
    }
}

@Composable
private fun Picker(names: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        names.forEachIndexed { i, name -> Choice(name, i == selected, Modifier.weight(1f).height(40.dp)) { onPick(i) } }
    }
}

/** Çoklu seçilebilen tuş. */
@Composable
private fun Chip(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color by animateColorAsState(if (on) Accent else Glass, label = "chip")
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(color)
            .toggleable(on, role = Role.Checkbox, onValueChange = { onClick() }),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (on) OnAccent else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** Ön ayarlar üçerli sıralar halinde. */
@Composable
private fun PresetGrid(list: List<SavedPreset>, selected: (SavedPreset) -> Boolean, onPick: (SavedPreset) -> Unit) {
    list.chunked(3).forEach { row ->
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            row.forEach { p -> Choice(p.name, selected(p), Modifier.weight(1f).height(40.dp)) { onPick(p) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** En altta: solda ön ayar seçme menüsü, sağda kaydetme. */
@Composable
private fun PresetBar(s: Settings, onChange: (Settings) -> Unit) {
    val saved by Repo.saved.collectAsState()
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var edited by rememberSaveable { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.weight(1f)) {
            val current = saved.firstOrNull { s.matches(it) }?.name
            Choice("${current ?: "Ön ayar seç"}  ▾", false, Modifier.fillMaxWidth().height(48.dp), saved.isNotEmpty()) {
                open = true
            }
            DropdownMenu(
                open,
                { open = false },
                Modifier.widthIn(min = 220.dp),
                shape = CardShape,
                containerColor = PanelColor.copy(alpha = 1f),
                border = BorderStroke(1.dp, Edge),
            ) {
                saved.forEach { p ->
                    DropdownMenuItem(
                        text = { Text(p.name, fontWeight = if (p.name == current) FontWeight.Bold else FontWeight.Normal) },
                        trailingIcon = {
                            TextButton(onClick = {
                                open = false
                                edited = p.name
                            }) { Text("Düzenle") }
                        },
                        onClick = {
                            open = false
                            onChange(s.load(p))
                        },
                    )
                }
            }
        }
        Choice("Kaydet", false, Modifier.weight(1f).height(48.dp)) { adding = true }
    }
    if (adding) {
        var name by rememberSaveable { mutableStateOf("") }
        GlassDialog("Yeni ön ayar", { adding = false }) {
            NameField(name) { name = it }
            DialogButtons("Kaydet", { adding = false }, cleanName(name).isNotEmpty()) {
                Repo.savePresets(context, saved.save(name, s))
                adding = false
            }
        }
    }
    val target = edited ?: return
    var name by rememberSaveable(target) { mutableStateOf(target) }
    GlassDialog("Ön ayarı düzenle", { edited = null }) {
        NameField(name) { name = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogButton("Üzerine yaz", Modifier.weight(1f)) {
                Repo.savePresets(context, saved.save(target, s))
                edited = null
            }
            DialogButton("Sil", Modifier.weight(1f), textColor = Danger) {
                Repo.savePresets(context, saved.delete(target))
                edited = null
            }
        }
        DialogButtons("Adı kaydet", { edited = null }, cleanName(name).isNotEmpty()) {
            Repo.savePresets(context, saved.rename(target, name))
            edited = null
        }
    }
}

/** Tüm pencerelerin ortak camlı görünümü. */
@Composable
private fun GlassDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier.fillMaxWidth().background(PanelColor.copy(alpha = 1f), shape).border(1.dp, Edge, shape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
private fun NameField(value: String, onValue: (String) -> Unit) {
    OutlinedTextField(
        value,
        { onValue(it.take(MAX_NAME)) },
        Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("Ad") },
        shape = RoundedCornerShape(14.dp),
    )
}

@Composable
private fun DialogButtons(confirm: String, onDismiss: () -> Unit, enabled: Boolean = true, onConfirm: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DialogButton("Vazgeç", Modifier.weight(1f), onClick = onDismiss)
        DialogButton(confirm, Modifier.weight(1f), primary = true, enabled = enabled, onClick = onConfirm)
    }
}

@Composable
private fun DialogButton(
    text: String,
    modifier: Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    textColor: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        modifier.height(50.dp).clip(RoundedCornerShape(14.dp))
            .background(if (primary) Accent.copy(alpha = if (enabled) 0.95f else 0.3f) else Glass)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (primary) OnAccent else textColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Kullanım (Müzik/Film/Oyun) ve o kullanımın modları. */
@Composable
private fun ModePicker(s: Settings, onChange: (Settings) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Usage.entries.forEach { u ->
            Choice(u.title, s.usage == u, Modifier.weight(1f).height(40.dp)) { onChange(s.withUsage(u)) }
        }
    }
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        val segment = Modifier.weight(1f).height(40.dp)
        presetsFor(s.usage).forEach { p ->
            Choice(p.name, s.matches(p), segment) { onChange(s.with(p)) }
        }
        Choice("Özel", s.isCustom(), segment) { onChange(s.copy(mode = null)) }
    }
}

/** Yalnızca GitHub'da daha yeni bir sürüm varsa görünür. */
@Composable
private fun UpdateCard() {
    val update by Updater.state.collectAsState()
    val release = update.release ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Title("Yeni sürüm: ${release.version}", Modifier.weight(1f))
            Button(onClick = { scope.launch { Updater.install(context) } }, enabled = !update.busy) { Text("Güncelle") }
        }
        update.message?.let { Hint(it) }
    }
}

/** Başlık, sağında aç/kapat anahtarı, altında durum. */
@Composable
private fun Header(status: Status, onPower: (Boolean) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("MirTune", Modifier.weight(1f), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Switch(
                status.running,
                onPower,
                Modifier.testTag("power").semantics { contentDescription = "MirTune aç/kapat" },
            )
        }
        val note = when {
            status.error != null -> status.error
            !status.running -> "Kapalı. Yalnızca telefon hoparlöründe çalışır."
            !status.speaker -> "Kulaklık veya Bluetooth bağlı, beklemede."
            !status.global -> "Genel efekt alınamadı. Wavelet gibi başka bir ekolayzer açıksa kapat, sonra MirTune'u kapatıp aç."
            else -> "Hoparlör ayarı uygulanıyor."
        }
        Text(note, color = Muted, fontSize = 13.sp)
    }
}

/** Tek seçimli tuş (ortam ve ses modu). */
@Composable
private fun Choice(
    text: String,
    selected: Boolean,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val color by animateColorAsState(if (selected) Accent else Glass, label = "choice")
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(color)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 2.dp),
            color = when {
                selected -> OnAccent
                enabled -> Color.White
                else -> Muted.copy(alpha = 0.5f)
            },
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            // Yedi mod tek satıra sığsın; büyük yazı ayarında küçülür.
            autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 14.sp),
        )
    }
}

@Composable
private fun SwitchRow(title: String, note: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().clip(CardShape).background(Glass)
                .toggleable(on, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Title(title, Modifier.weight(1f))
            Switch(on, onCheckedChange = null, modifier = Modifier.padding(vertical = 8.dp))
        }
        if (note != null) Hint(note, Modifier.padding(horizontal = 14.dp))
    }
}

@Composable
private fun Advanced(s: Settings, onChange: (Settings) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    val view = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.bringIntoViewRequester(view).onSizeChanged {
            // Açılırken sayfa da kayar, kart ekranın altında kalmaz.
            if (open) scope.launch { view.bringIntoView() }
        },
    ) {
        TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) {
            Text("Gelişmiş ayarlar")
            Text("▾", Modifier.padding(start = 6.dp).rotate(turn))
        }
        AnimatedVisibility(
            open,
            enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeOut(),
        ) {
            Card {
                Labeled("Hoparlör alt sınırı", "${floorFor(s).roundToInt()} Hz", floorFor(s), floorMin(s)..200f) {
                    onChange(s.withFloor(it.roundToInt().toFloat()))
                }
                Hint(
                    "Bundan daha kalın sesler kısılır. Yükseltirsen hoparlör daha az zorlanır ama derin bas azalır. " +
                        "Ev ve açık hava ayrı saklanır. " +
                        "En düşük ve varsayılan: ${floorMin(s).roundToInt()} Hz.",
                )
                Labeled("Limiter tavanı", "${signed(s.limiterDb)} dB", s.limiterDb, -12f..MAX_LIMITER_DB) {
                    onChange(s.copy(limiterDb = it.roundToInt().toFloat()))
                }
                Hint(
                    "Sesin çıkabileceği en yüksek seviye. Düşürürsen çatlama azalır ama en yüksek ses de kısılır. " +
                        "Varsayılan: ${signed(MAX_LIMITER_DB)} dB.",
                )
            }
        }
    }
}

/** Basılı tutulduğu sürece efekt devre dışı kalır. */
@Composable
private fun CompareButton() {
    val bypass by Repo.bypass.collectAsState()
    Box(
        Modifier.fillMaxWidth().height(40.dp)
            .background(if (bypass) Color(0x33FFFFFF) else Glass, RoundedCornerShape(12.dp))
            .semantics { contentDescription = "Orijinali duy" }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    Repo.bypass.value = true
                    try {
                        tryAwaitRelease()
                    } finally {
                        Repo.bypass.value = false
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (bypass) "Orijinal ses" else "Orijinali duymak için basılı tut", color = Color.White, fontSize = 14.sp)
    }
}

/** Uygulanan yaklaşık kazanç eğrisi (kısık sesler için), 31 Hz..16 kHz. */
@Composable
private fun Curve(s: Settings) {
    val params = engineParams(s)
    Canvas(Modifier.fillMaxWidth().height(72.dp).semantics { contentDescription = "Kazanç eğrisi" }) {
        fun y(db: Float) = size.height / 2 - db.coerceIn(-24f, 24f) / 24f * size.height / 2
        drawLine(Glass, Offset(0f, y(0f)), Offset(size.width, y(0f)), 1.dp.toPx())
        val path = Path()
        val points = 120
        for (i in 0..points) {
            val hz = 31f * (16000f / 31f).pow(i / points.toFloat())
            val band = BAND_EDGES.indexOfFirst { hz <= it }.coerceAtLeast(0)
            val db = (params.bandGainsDb[band] + params.rightGainsDb[band]) / 2 + (params.dynamics.firstOrNull { hz <= it.upToHz }?.gainDb ?: 0f)
            val x = size.width * i / points
            if (i == 0) path.moveTo(x, y(db)) else path.lineTo(x, y(db))
        }
        drawPath(path, Accent, style = Stroke(2.dp.toPx()))
    }
}

@Composable
private fun AutoCard(onAuto: () -> Unit, onUndo: () -> Unit) {
    val c by Calibrator.state.collectAsState()
    Card {
        // Başlık ve eylemler aynı satırda, açıklama altında.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Title("Otomatik kalibrasyon", Modifier.weight(1f))
            if (!c.running) {
                if (c.previous != null) TextButton(onClick = onUndo) { Text("Geri al") }
                Button(onClick = onAuto) { Text("Başlat") }
            }
        }
        Hint(c.message ?: "Yaklaşık 30 saniye test sesi çalar. Sessiz bir yerde yap.")
        if (c.running) {
            LinearProgressIndicator(progress = { c.progress }, modifier = Modifier.fillMaxWidth())
        }
    }
}

private fun signed(v: Float): String {
    val n = v.roundToInt()
    return if (n > 0) "+$n" else "$n"
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().background(Glass, CardShape).border(1.dp, Edge, CardShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = Muted, fontSize = 13.sp, lineHeight = 18.sp)

@Composable
private fun Labeled(
    name: String,
    value: String,
    position: Float,
    range: ClosedFloatingPointRange<Float>,
    title: Boolean = false,
    onValue: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (title) Title(name) else Text(name, color = Color.White, fontSize = 14.sp)
            Text(value, color = Color.White, fontSize = 14.sp)
        }
        Slider(position, onValue, valueRange = range, modifier = Modifier.semantics { contentDescription = name })
    }
}

/** -12..+12 dB dikey kaydırıcı. Dokunma ve sürükleme ile ayarlanır. */
@Composable
private fun VerticalSlider(value: Float, label: String, onValue: (Float) -> Unit) {
    val update by rememberUpdatedState(onValue)
    val current by rememberUpdatedState(value)
    fun toDb(y: Float, height: Float) =
        ((0.5f - y / height) * 2f * MAX_GAIN_DB).coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB).roundToInt().toFloat()
    Canvas(
        Modifier.fillMaxWidth().height(180.dp).padding(vertical = 8.dp)
            .semantics { contentDescription = "$label Hz" }
            .pointerInput(Unit) {
                detectTapGestures { update(toDb(it.y, size.height.toFloat())) }
            }
            // Yalnızca tutamaktan başlayan sürükleme değeri değiştirir;
            // çubuğun başka yerinden başlayan hareket sayfayı kaydırır.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val knob = size.height * (0.5f - current / (2f * MAX_GAIN_DB))
                    if (abs(down.position.y - knob) > 28.dp.toPx()) return@awaitEachGesture
                    down.consume()
                    verticalDrag(down.id) { change ->
                        change.consume()
                        update(toDb(change.position.y, size.height.toFloat()))
                    }
                }
            },
    ) {
        val x = size.width / 2
        val track = 4.dp.toPx()
        val y = size.height * (0.5f - value / (2f * MAX_GAIN_DB))
        val mid = size.height / 2
        drawRoundRect(Glass, Offset(x - track / 2, 0f), Size(track, size.height), CornerRadius(track))
        drawRect(Accent, Offset(x - track / 2, minOf(y, mid)), Size(track, abs(mid - y)))
        drawCircle(Color.White, 8.dp.toPx(), Offset(x, y))
    }
}

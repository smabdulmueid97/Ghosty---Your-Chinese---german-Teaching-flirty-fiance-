package com.ghosty.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import java.io.File
import java.util.Locale

private val Purple = Color(0xFF9C7CF4)
private val Teal = Color(0xFF5EE6D0)
private val Bg = Color(0xFF12101C)
private val Card = Color(0xFF1F1B2E)
private val UserBubble = Color(0xFF3B2F6B)

class MainActivity : ComponentActivity() {
    private val vm: GhostyViewModel by viewModels()
    private var tts: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        tts = TextToSpeech(this) { st -> if (st == TextToSpeech.SUCCESS) tts?.language = Locale.SIMPLIFIED_CHINESE }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Purple, secondary = Teal, background = Bg, surface = Card)) {
                Surface(Modifier.fillMaxSize(), color = Bg) { App(vm) { t, l -> speak(t, l) } }
            }
        }
    }

    private fun speak(text: String, lang: Lang) {
        val say = when (lang) {
            Lang.ZH -> chineseLines(text)
            else -> text.lines().firstOrNull { it.startsWith(lang.tag + ":") }?.substringAfter(":")?.trim() ?: text
        }
        if (say.isBlank()) return
        tts?.language = when (lang) { Lang.ZH -> Locale.SIMPLIFIED_CHINESE; Lang.DE -> Locale.GERMAN; Lang.EN -> Locale.US }
        tts?.setSpeechRate(if (lang == Lang.ZH && vm.hsk <= 2) 0.75f else 0.95f)
        tts?.speak(say, TextToSpeech.QUEUE_FLUSH, null, "g")
    }

    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }
}

fun chineseLines(text: String) = text.lines()
    .filterNot { it.startsWith("Pinyin", true) || it.startsWith("EN:") || it.startsWith("DE:") || it.startsWith("💡") || it.startsWith("Notes", true) }
    .joinToString(" ").replace("ZH:", "").replace("Chinese:", "").replace("Sichuan:", "")

typealias Speak = (String, Lang) -> Unit

fun avatarRes(mood: String, male: Boolean) = if (male) when (mood) {
    "happy" -> R.drawable.guige_happy; "shy" -> R.drawable.guige_shy; "pout" -> R.drawable.guige_pout
    "sad" -> R.drawable.guige_sad; "love" -> R.drawable.guige_love; else -> R.drawable.guige_normal
} else when (mood) {
    "happy" -> R.drawable.ghosty_happy; "shy" -> R.drawable.ghosty_shy; "pout" -> R.drawable.ghosty_pout
    "sad" -> R.drawable.ghosty_sad; "love" -> R.drawable.ghosty_love; else -> R.drawable.ghosty_normal
}

@Composable
fun Avatar(mood: String, male: Boolean, size: Int) {
    Image(painterResource(avatarRes(mood, male)), "avatar", Modifier.size(size.dp).clip(CircleShape))
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tap(onClick: () -> Unit) = this.combinedClickable(onClick = onClick)

@Composable
fun App(vm: GhostyViewModel, speak: Speak) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    vm.toast?.let { t -> LaunchedEffect(t) { Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show(); vm.toast = null } }
    when (vm.screen) {
        Screen.ONBOARD -> Onboarding(vm)
        Screen.CHAT -> ChatScreen(vm, speak)
        Screen.SETTINGS -> { BackHandler { vm.screen = Screen.CHAT }; SettingsScreen(vm) }
    }
}

// ================================================================== onboarding
@Composable
fun Onboarding(vm: GhostyViewModel) {
    var name by remember { mutableStateOf("") }
    var level by remember { mutableIntStateOf(1) }
    var adult by remember { mutableStateOf(false) }
    var male by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Choose your ghost", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Purple)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            listOf(false to "鬼鬼 Ghosty", true to "鬼哥 Guige").forEach { (m, label) ->
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.background(if (male == m) UserBubble else Card, RoundedCornerShape(16.dp)).tap { male = m }.padding(12.dp)) {
                    Avatar("happy", m, 110)
                    Text(label, color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
        OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Your Chinese level: HSK $level", color = Teal)
        Slider(level.toFloat(), { level = it.toInt() }, valueRange = 1f..5f, steps = 3)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(adult, { adult = it }); Text("I confirm I am 18 or older.", color = Color.White)
        }
        Button({ vm.confirmAdult(name, level, male) }, enabled = adult, modifier = Modifier.fillMaxWidth()) { Text("Start") }
        Text("Next: add your own model files in Settings.", color = Color.Gray, fontSize = 12.sp)
    }
}

// ================================================================== chat
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: GhostyViewModel, speak: Speak) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    var menuFor by remember { mutableStateOf<Msg?>(null) }
    var plusOpen by remember { mutableStateOf(false) }
    var styleOpen by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<Msg?>(null) }
    val total = vm.messages.size + if (vm.generating && vm.translatingId == null) 1 else 0
    LaunchedEffect(total, vm.streaming.length / 40) { if (total > 0) list.animateScrollToItem(total - 1) }

    val pickRef = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { vm.attachReference(it) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { input = it }
    }
    val lastMood = Persona.mood(if (vm.generating) vm.streaming else vm.messages.lastOrNull { it.role == "assistant" }?.text ?: "")

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        // top bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (vm.showAvatar) Avatar(lastMood, vm.male, 40) else Text("👻", fontSize = 26.sp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(vm.buddyName, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    when { vm.busyMedia -> vm.streaming; vm.modelLoading -> "loading…"; vm.modelStatus == "No chat model" -> "no chat model"; else -> "❤ ${vm.love} · ${Love.title(vm.love)}" },
                    fontSize = 11.sp, color = Teal, maxLines = 1
                )
            }
            IconButton({ vm.screen = Screen.SETTINGS }) { Icon(Icons.Default.Settings, "Settings", tint = Color.LightGray) }
        }

        LazyColumn(Modifier.weight(1f).padding(horizontal = 10.dp), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vm.messages.isEmpty()) item {
                Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar("normal", vm.male, 96)
                    Text(if (vm.modelStatus == "No chat model") "Add a chat model in Settings to start." else "Say hi 👋", color = Color.Gray, modifier = Modifier.padding(top = 12.dp))
                }
            }
            items(vm.messages, key = { it.time }) { m ->
                Bubble(m, vm, Modifier.combinedClickable(onClick = { if (m.media.isNotEmpty()) viewer = m }, onLongClick = { menuFor = m }),
                    onSpeak = { speak(m.text, Lang.ZH) })
            }
            if (vm.generating && vm.translatingId == null && !vm.busyMedia) item {
                Bubble(Msg("assistant", vm.streaming.ifEmpty { "…" }), vm, Modifier, onSpeak = {})
            }
            if (vm.busyMedia) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("  " + vm.streaming, color = Teal, fontSize = 13.sp)
                }
            }
        }

        // composer
        Column(Modifier.padding(10.dp).fillMaxWidth().background(Card, RoundedCornerShape(22.dp)).padding(8.dp)) {
            vm.reference?.let { b ->
                Box(Modifier.padding(bottom = 6.dp)) {
                    Image(b.asImageBitmap(), "reference", Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    Icon(Icons.Default.Close, "Remove", tint = Color.White, modifier = Modifier.align(Alignment.TopEnd).size(18.dp).background(Color(0xAA000000), CircleShape).tap { vm.attachReference(null) })
                }
            }
            TextField(
                input, { input = it }, Modifier.fillMaxWidth(),
                placeholder = { Text(when (vm.compose) { Compose.CHAT -> "Message ${vm.buddyName.substringAfter(' ')}…"; Compose.IMAGE -> "Describe the image…"; Compose.VIDEO -> "Describe the video…" }) },
                maxLines = 5,
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    IconButton({ plusOpen = true }) { Icon(Icons.Default.Add, "More", tint = Color.LightGray) }
                    DropdownMenu(plusOpen, { plusOpen = false }) {
                        DropdownMenuItem({ Text("Attach reference image") }, { plusOpen = false; pickRef.launch("image/*") }, leadingIcon = { Icon(Icons.Default.Image, null) })
                        HorizontalDivider()
                        Compose.entries.forEach { c ->
                            DropdownMenuItem({ Text(c.label + if (vm.compose == c) "  ✓" else "") }, { vm.compose = c; plusOpen = false },
                                leadingIcon = { Icon(when (c) { Compose.CHAT -> Icons.Default.ChatBubbleOutline; Compose.IMAGE -> Icons.Default.Brush; Compose.VIDEO -> Icons.Default.Movie }, null) })
                        }
                    }
                }
                AssistChip({ styleOpen = true }, label = {
                    Text(if (vm.compose == Compose.CHAT) "${vm.mode.label} · ${vm.region.label} · HSK ${vm.hsk}" else vm.compose.label, fontSize = 11.sp, maxLines = 1)
                })
                Spacer(Modifier.weight(1f))
                IconButton({
                    val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    try { mic.launch(i) } catch (e: ActivityNotFoundException) { vm.toast = "No speech recognizer on this phone" }
                }) { Icon(Icons.Default.Mic, "Speak", tint = Color.LightGray) }
                if (vm.generating) IconButton({ vm.stop() }) { Icon(Icons.Default.Stop, "Stop", tint = Color(0xFFFF6B6B)) }
                else FilledIconButton({ vm.send(input); input = "" }, enabled = input.isNotBlank()) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
            }
        }
    }

    // quick style sheet: mode / dialect / HSK
    if (styleOpen) ModalBottomSheet(onDismissRequest = { styleOpen = false }, containerColor = Card) {
        Column(Modifier.padding(16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Mode", color = Teal)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Mode.entries.filter { it != Mode.XXX || vm.xxxUnlocked }.forEach { m -> FilterChip(vm.mode == m, { vm.chooseMode(m) }, label = { Text(m.label) }) }
            }
            Text("Dialect", color = Teal)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Region.entries.forEach { r -> FilterChip(vm.region == r, { vm.chooseRegion(r) }, label = { Text(r.label) }) }
            }
            Text("HSK level: ${vm.hsk}", color = Teal)
            Slider(vm.hsk.toFloat(), { vm.setHskLevel(it.toInt()) }, valueRange = 1f..5f, steps = 3)
            Text("Send as", color = Teal)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Compose.entries.forEach { c -> FilterChip(vm.compose == c, { vm.compose = c }, label = { Text(c.label) }) }
            }
        }
    }

    menuFor?.let { m ->
        AlertDialog(onDismissRequest = { menuFor = null }, confirmButton = {}, text = {
            Column {
                if (m.media.isEmpty()) {
                    TextButton({ vm.translateMessage(m); menuFor = null }) { Text("🌐 Translate to the other 2 languages") }
                    TextButton({ speak(m.text, if (m.role == "user") Persona.detect(m.text) else Lang.ZH); menuFor = null }) { Text("🔊 Read aloud") }
                    TextButton({ vm.remember(Mem.text(m.text.lines().first().take(140)), MemCat.PERSONAL); menuFor = null }) { Text("🧠 Remember this") }
                    TextButton({
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ghosty", m.text)); menuFor = null
                    }) { Text("📋 Copy") }
                    if (m == vm.messages.lastOrNull() && m.role == "assistant") TextButton({ vm.regenerate(); menuFor = null }) { Text("🔄 New answer") }
                } else {
                    TextButton({ vm.saveMedia(m); menuFor = null }) { Text("💾 Save to phone") }
                    TextButton({ vm.send(m.text.removePrefix("🎨 ").removePrefix("🎬 ").let { if (m.isVideo) "/video $it" else "/image $it" }); menuFor = null }) { Text("🔄 Make another") }
                }
                TextButton({ vm.deleteMessage(m); menuFor = null }) { Text("🗑 Delete", color = Color(0xFFFF8A80)) }
            }
        })
    }

    viewer?.let { m ->
        Dialog(onDismissRequest = { viewer = null }) {
            Box(Modifier.fillMaxWidth().background(Color.Black, RoundedCornerShape(12.dp)).padding(4.dp)) {
                if (m.isVideo) VideoPlayer(m.media, Modifier.fillMaxWidth().aspectRatio(1f)) else MediaImage(m.media, 1600, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun MediaImage(path: String, maxPx: Int, modifier: Modifier) {
    val bmp = remember(path) {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(path, o)
        var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxPx) s *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    }
    if (bmp != null) Image(bmp.asImageBitmap(), null, modifier.clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth)
    else Text("(file missing)", color = Color.Gray)
}

@Composable
fun VideoPlayer(path: String, modifier: Modifier) {
    AndroidView(factory = { c ->
        VideoView(c).apply {
            setVideoPath(path)
            setOnPreparedListener { mp -> mp.isLooping = true; mp.setVolume(0f, 0f); start() }
        }
    }, modifier = modifier.clip(RoundedCornerShape(12.dp)))
}

@Composable
fun Bubble(m: Msg, vm: GhostyViewModel, modifier: Modifier, onSpeak: () -> Unit) {
    val mine = m.role == "user"
    val translation = vm.translations[m.time]
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Top) {
        if (!mine && vm.showAvatar) { Avatar(Persona.mood(m.text), vm.male, 30); Spacer(Modifier.width(6.dp)) }
        Column(modifier.widthIn(max = 300.dp).background(if (mine) UserBubble else Card, RoundedCornerShape(18.dp)).padding(12.dp)) {
            if (m.media.isNotEmpty()) {
                if (m.isVideo) VideoPlayer(m.media, Modifier.width(260.dp).aspectRatio(1f)) else MediaImage(m.media, 700, Modifier.width(if (mine) 120.dp else 260.dp))
                Text(m.text, color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            } else {
                m.text.lines().filter { it.isNotBlank() }.forEach { line ->
                    when {
                        line.startsWith("Pinyin", true) -> Text(line.substringAfter(":").trim(), color = Teal, fontSize = 13.sp)
                        line.startsWith("EN:") || line.startsWith("DE:") -> Text(line.drop(3).trim(), color = Color.LightGray, fontSize = 13.sp, fontStyle = FontStyle.Italic)
                        line.startsWith("💡") -> Text(line, color = Color(0xFFFFD27A), fontSize = 13.sp,
                            modifier = Modifier.padding(top = 4.dp).background(Color(0x22FFD27A), RoundedCornerShape(8.dp)).padding(6.dp))
                        else -> Text(line, color = Color.White, fontSize = 16.sp)
                    }
                }
                if (translation != null) {
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Color(0x33FFFFFF))
                    Text(translation.ifEmpty { "🌐 …" }, color = Color(0xFFB9F3EA), fontSize = 13.sp)
                }
                if (!mine) Row { Spacer(Modifier.weight(1f)); Icon(Icons.AutoMirrored.Filled.VolumeUp, "Listen", tint = Purple, modifier = Modifier.size(18.dp).tap(onSpeak)) }
            }
        }
    }
}

// ================================================================== settings
@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = Purple, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
    Column(Modifier.fillMaxWidth().background(Card, RoundedCornerShape(14.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Color.White); Switch(value, onChange)
    }
}

@Composable
fun SlotRow(vm: GhostyViewModel, slot: Slot) {
    val v = vm.slotsVersion
    val name = remember(v) { vm.store.slotName(slot.name) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.linkSlot(slot, it) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(slot.label, color = Color.White, fontSize = 14.sp)
            Text(name.ifEmpty { slot.hint }, color = if (name.isEmpty()) Color.Gray else Teal, fontSize = 12.sp, maxLines = 2)
        }
        TextButton({ picker.launch(arrayOf("*/*")) }) { Text(if (name.isEmpty()) "Add" else "Change") }
        if (name.isNotEmpty()) IconButton({ vm.clearSlot(slot) }) { Icon(Icons.Default.Close, "Remove", tint = Color.Gray) }
    }
}

@Composable
fun NumField(vm: GhostyViewModel, key: String, label: String, default: String, modifier: Modifier = Modifier, decimal: Boolean = false) {
    var t by remember(key) { mutableStateOf(vm.store.getStr(key, default)) }
    OutlinedTextField(t, { t = it; vm.store.putStr(key, it.trim()) }, modifier, label = { Text(label, fontSize = 11.sp) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number))
}

@Composable
fun TextSetting(vm: GhostyViewModel, key: String, label: String, modifier: Modifier = Modifier) {
    var t by remember(key) { mutableStateOf(vm.store.getStr(key, "")) }
    OutlinedTextField(t, { t = it; vm.store.putStr(key, it.trim()) }, modifier.fillMaxWidth(), label = { Text(label, fontSize = 11.sp) })
}

@Composable
fun SettingsScreen(vm: GhostyViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var confirmXxx by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var showMem by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    var newMem by remember { mutableStateOf("") }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { ctx.contentResolver.openOutputStream(it)?.use { o -> o.write(vm.store.exportAll().toByteArray()) }; vm.toast = "Backup saved" }
    }
    Column(Modifier.fillMaxSize().systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.screen = Screen.CHAT }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text("Settings", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).verticalScroll(rememberScrollState())) {
            Section("Models (your own files)") {
                Text("Chat: ${vm.modelStatus}", color = Color.LightGray, fontSize = 12.sp)
                SlotRow(vm, Slot.CHAT)
                HorizontalDivider()
                Slot.entries.filter { it.group == "Image" }.forEach { SlotRow(vm, it) }
                HorizontalDivider()
                Slot.entries.filter { it.group == "Video" }.forEach { SlotRow(vm, it) }
                Text("Files are used where they are, not copied. RAM: %.1f GB".format(ModelFiles.ramGb(ctx)), color = Color.Gray, fontSize = 11.sp)
            }
            Section("Image settings (empty = fast default)") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(vm, "img_w", "Width", "384", Modifier.weight(1f)); NumField(vm, "img_h", "Height", "384", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(vm, "img_steps", "Steps", "12", Modifier.weight(1f)); NumField(vm, "img_cfg", "CFG", "0", Modifier.weight(1f), true)
                    NumField(vm, "img_strength", "Ref strength", "0.6", Modifier.weight(1f), true)
                }
                TextSetting(vm, "img_method", "Sampler (euler_a, euler, dpm++2m, lcm…)")
                TextSetting(vm, "img_neg", "Negative prompt")
            }
            Section("Video settings (empty = fast default)") {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(vm, "vid_w", "Width", "256", Modifier.weight(1f)); NumField(vm, "vid_h", "Height", "256", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(vm, "vid_frames", "Frames", "13", Modifier.weight(1f)); NumField(vm, "vid_fps", "FPS", "16", Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NumField(vm, "vid_steps", "Steps", "20", Modifier.weight(1f)); NumField(vm, "vid_cfg", "CFG", "0", Modifier.weight(1f), true)
                }
                TextSetting(vm, "vid_method", "Sampler")
                TextSetting(vm, "vid_neg", "Negative prompt")
            }
            Section("You") {
                OutlinedTextField(vm.userName, { vm.setName(it) }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(!vm.male, { vm.chooseMale(false) }, label = { Text("鬼鬼 Ghosty") })
                    FilterChip(vm.male, { vm.chooseMale(true) }, label = { Text("鬼哥 Guige") })
                }
            }
            Section("Learning") {
                SwitchRow("Show pinyin", vm.showPinyin) { vm.setPinyin(it) }
                SwitchRow("Show translation line", vm.showEnglish) { vm.setEnglish(it) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Explains in", color = Color.White, modifier = Modifier.weight(1f))
                    listOf(Lang.EN, Lang.DE).forEach { l -> FilterChip(vm.supportLang == l, { vm.chooseLang(l) }, label = { Text(l.label) }) }
                }
                SwitchRow("Gen Z style", vm.genZ) { vm.chooseGenZ(it) }
                SwitchRow("Show avatar", vm.showAvatar) { vm.chooseAvatar(it) }
            }
            Section("Memory (${vm.memories.size})") {
                TextButton({ showMem = !showMem }) { Text(if (showMem) "Hide" else "Show and edit") }
                if (showMem) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(newMem, { newMem = it }, Modifier.weight(1f), placeholder = { Text("Add a memory") }, singleLine = true)
                        IconButton({ if (newMem.isNotBlank()) { vm.remember(newMem.trim()); newMem = "" } }) { Icon(Icons.Default.Add, "Add", tint = Teal) }
                    }
                    vm.memories.reversed().forEach { m ->
                        Row(Modifier.fillMaxWidth().tap { editing = m }, verticalAlignment = Alignment.CenterVertically) {
                            Text(Mem.cat(m).emoji); Text(Mem.text(m), Modifier.weight(1f).padding(start = 8.dp), color = Color.White, fontSize = 13.sp)
                            IconButton({ vm.forget(m) }) { Icon(Icons.Default.Delete, "Forget", tint = Color.Gray) }
                        }
                    }
                }
            }
            Section("Adult") {
                SwitchRow("XXX mode (18+)", vm.xxxUnlocked) { if (it) confirmXxx = true else vm.unlockXxx(false) }
                if (vm.xxxUnlocked) OutlinedTextField(vm.xxxPrompt, { vm.setXxxPromptText(it) }, Modifier.fillMaxWidth().heightIn(min = 120.dp), label = { Text("XXX mode instructions") })
            }
            Section("Data") {
                OutlinedButton({ exporter.launch("ghosty-backup.json") }, Modifier.fillMaxWidth()) { Text("Export backup") }
                OutlinedButton({ confirmClear = true }, Modifier.fillMaxWidth()) { Text("Clear chat") }
            }
            Text("Ghosty v2.0 · fully offline · data stays on this phone", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.padding(vertical = 20.dp))
        }
    }
    editing?.let { m ->
        var txt by remember(m) { mutableStateOf(Mem.text(m)) }
        var c by remember(m) { mutableStateOf(Mem.cat(m)) }
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("Edit memory") }, text = {
            Column {
                OutlinedTextField(txt, { txt = it }, Modifier.fillMaxWidth())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MemCat.entries.forEach { k -> FilterChip(c == k, { c = k }, label = { Text(k.emoji + " " + k.label, fontSize = 11.sp) }) }
                }
            }
        }, confirmButton = { TextButton({ vm.editMemory(m, txt, c); editing = null }) { Text("Save") } },
            dismissButton = { TextButton({ vm.forget(m); editing = null }) { Text("Delete") } })
    }
    if (confirmXxx) AlertDialog(onDismissRequest = { confirmXxx = false }, title = { Text("Turn on XXX mode?") },
        text = { Text("Adults only. Confirm you are 18 or older.") },
        confirmButton = { TextButton({ vm.unlockXxx(true); confirmXxx = false }) { Text("I'm 18+") } },
        dismissButton = { TextButton({ confirmXxx = false }) { Text("Cancel") } })
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear all messages?") },
        text = { Text("Love points and memories are kept.") },
        confirmButton = { TextButton({ vm.clearChat(); confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton({ confirmClear = false }) { Text("Cancel") } })
}

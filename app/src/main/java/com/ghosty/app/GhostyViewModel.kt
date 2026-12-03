package com.ghosty.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ghosty.sd.ImageGen
import com.ghosty.sd.SdFiles
import com.ghosty.sd.SdParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Screen { ONBOARD, CHAT, SETTINGS }
enum class Compose(val label: String) { CHAT("Chat"), IMAGE("Image"), VIDEO("Video") }

class GhostyViewModel(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    private val ctx get() = getApplication<Application>()

    var screen by mutableStateOf(if (store.adultConfirmed) Screen.CHAT else Screen.ONBOARD)
    val messages = mutableStateListOf<Msg>().apply { addAll(store.loadChat()) }
    val memories = mutableStateListOf<String>().apply { addAll(store.loadMemories()) }

    var streaming by mutableStateOf("")
    var generating by mutableStateOf(false)
    var busyMedia by mutableStateOf(false)
    var modelStatus by mutableStateOf("No chat model")
    var modelLoading by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    var slotsVersion by mutableStateOf(0)

    var compose by mutableStateOf(Compose.CHAT)
    var reference by mutableStateOf<Bitmap?>(null)

    var mode by mutableStateOf(store.mode)
    var region by mutableStateOf(store.region)
    var hsk by mutableStateOf(store.hsk)
    var love by mutableStateOf(store.lovePoints)
    var streak by mutableStateOf(store.streak)
    var userName by mutableStateOf(store.userName)
    var showPinyin by mutableStateOf(store.showPinyin)
    var showEnglish by mutableStateOf(store.showEnglish)
    var xxxUnlocked by mutableStateOf(store.xxxUnlocked)
    var xxxPrompt by mutableStateOf(store.xxxPrompt)
    var supportLang by mutableStateOf(store.supportLang)
    var showAvatar by mutableStateOf(store.showAvatar)
    var genZ by mutableStateOf(store.genZ)
    var male by mutableStateOf(store.male)
    val buddyName get() = if (male) "鬼哥 Guige" else "鬼鬼 Ghosty"

    /** message time -> translation into the two other languages */
    val translations = mutableStateMapOf<Long, String>()
    var translatingId by mutableStateOf<Long?>(null)

    private var nCtx = 2048
    private val mediaDir get() = File(ctx.filesDir, "media").apply { mkdirs() }

    init { if (ModelFiles.has(store, Slot.CHAT)) loadChatModel() }

    // ---------------------------------------------------------------- models
    fun linkSlot(slot: Slot, uri: Uri) {
        ModelFiles.link(ctx, store, slot, uri); slotsVersion++
        if (slot == Slot.CHAT) { Llama.unload(); loadChatModel() } else if (ImageGen.loaded != null) ImageGen.free()
    }

    fun clearSlot(slot: Slot) {
        if (slot == Slot.CHAT) { Llama.unload(); modelStatus = "No chat model" } else ImageGen.free()
        ModelFiles.clear(store, slot); slotsVersion++
    }

    fun loadChatModel() {
        if (modelLoading) return
        modelLoading = true
        modelStatus = "Loading ${store.slotName(Slot.CHAT.name)}…"
        viewModelScope.launch {
            val ok = try {
                val p = withContext(Dispatchers.IO) { ModelFiles.path(ctx, store, Slot.CHAT) }
                nCtx = if (ModelFiles.ramGb(ctx) < 5) 2048 else 4096
                Llama.load(p, nCtx)
            } catch (e: Exception) { toast = e.message; false }
            modelLoading = false
            modelStatus = if (ok) store.slotName(Slot.CHAT.name) else "Chat model failed to load (not enough RAM or not a GGUF chat model)"
            if (ok && messages.isEmpty()) greet()
        }
    }

    private fun greet() {
        val name = userName.ifBlank { "stranger" }
        messages += if (male) Msg("assistant", "嘿, $name。我是鬼哥, 在成都飘了一千年了。别怕, 我只吓坏人 😏👻\nPinyin: Hēi, $name. Wǒ shì Guǐgē, zài Chéngdū piāo le yìqiān nián le. Bié pà, wǒ zhǐ xià huài rén\nEN: Hey $name. I'm Guige, I've been floating around Chengdu for 1000 years. Don't worry, I only scare bad guys 😏👻\n💡 Try replying: 你好, 鬼哥! (Nǐ hǎo, Guǐgē!)")
        else Msg("assistant", "你好呀, $name～ 我是鬼鬼, 成都的一个鬼。别怕, 我不咬人… 大概吧 👻\nPinyin: Nǐ hǎo ya, $name～ Wǒ shì Guǐguǐ, Chéngdū de yí ge guǐ. Bié pà, wǒ bù yǎo rén… dàgài ba\nEN: Hiii $name~ I'm Ghosty, a ghost from Chengdu. Don't be scared, I don't bite… probably 👻\n💡 Try replying: 你好, 鬼鬼! (Nǐ hǎo, Guǐguǐ!)")
        store.saveChat(messages)
    }

    // ---------------------------------------------------------------- send (chat, image or video)
    fun send(text: String) {
        var t = text.trim()
        if (t.isEmpty() || generating || busyMedia) return
        var kind = compose
        when {
            t.startsWith("/image ", true) || t.startsWith("/img ", true) -> { kind = Compose.IMAGE; t = t.substringAfter(' ').trim() }
            t.startsWith("/video ", true) -> { kind = Compose.VIDEO; t = t.substringAfter(' ').trim() }
        }
        if (kind == Compose.CHAT) sendChat(t) else generateMedia(t, kind == Compose.VIDEO)
    }

    private fun sendChat(t: String) {
        if (Llama.loadedPath == null) { toast = "Add a chat model in Settings"; return }
        messages += Msg("user", t)
        val gain = store.addLove(t); love = store.lovePoints; streak = store.streak
        AutoMemory.nameFrom(t)?.let { if (userName.isBlank()) setName(it) }
        AutoMemory.extract(t).forEach { f ->
            val c = if (Regex("(?i)like|love|喜欢|mag |liebe").containsMatchIn(f)) MemCat.LIKES else MemCat.PERSONAL
            if (memories.none { Mem.text(it) == f }) memories += Mem.make(c, f)
        }
        if (Love.title(love) != Love.title(love - gain)) memories += Mem.make(MemCat.MILESTONE, "${Mem.today()}: you became ${Love.title(love)}")
        store.saveMemories(memories); store.saveChat(messages)
        generate()
    }

    fun regenerate() {
        if (generating) return
        if (messages.lastOrNull()?.role == "assistant" && messages.last().media.isEmpty()) messages.removeAt(messages.lastIndex)
        if (messages.lastOrNull()?.role == "user") generate()
    }

    private fun buildPrompt(scale: Double): List<Pair<String, String>> {
        val sys = Persona.system(mode, region, hsk, userName, memories, love, xxxPrompt, showPinyin, showEnglish, supportLang, genZ, male)
        var budget = ((nCtx - 400) * 1.4 * scale).toInt() - sys.length
        val hist = ArrayList<Pair<String, String>>()
        for (m in messages.asReversed()) {
            val text = if (m.media.isNotEmpty()) (if (m.role == "user") "[sent a picture] " else "[you made a picture/video for the user] ") + m.text else m.text
            budget -= text.length
            if (budget < 0 && hist.isNotEmpty()) break
            hist += m.role to text
        }
        hist.reverse()
        return listOf("system" to sys) + hist
    }

    private fun generate() {
        generating = true; streaming = ""
        viewModelScope.launch {
            var reply = Llama.chat(buildPrompt(1.0), 350, temperature()) { p -> viewModelScope.launch(Dispatchers.Main) { streaming += p } }
            if (reply == "[context full]") {
                streaming = ""
                reply = Llama.chat(buildPrompt(0.5), 350, temperature()) { p -> viewModelScope.launch(Dispatchers.Main) { streaming += p } }
            }
            delay(50)
            messages += Msg("assistant", reply.trim().ifBlank { "…\nEN: (no answer, try again)" })
            streaming = ""; generating = false
            store.saveChat(messages)
            maybeSummarize()
        }
    }

    private fun temperature() = when (mode) { Mode.NORMAL -> 0.7f; Mode.FLIRT -> 0.85f; Mode.XXX -> 0.9f }
    fun stop() { Llama.stop(); ImageGen.cancel() }
    fun clearChat() { messages.clear(); translations.clear(); store.saveChat(messages); if (Llama.loadedPath != null) greet() }

    // ---------------------------------------------------------------- image / video
    fun attachReference(uri: Uri?) {
        if (uri == null) { reference = null; return }
        viewModelScope.launch(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 768) sample *= 2
            val b = try {
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            } catch (e: Throwable) { null }
            withContext(Dispatchers.Main) { reference = b; if (b == null) toast = "Couldn't open that image" else if (compose == Compose.CHAT) compose = Compose.IMAGE }
        }
    }

    private fun num(k: String, d: Int) = store.getStr(k, d.toString()).toIntOrNull() ?: d
    private fun numF(k: String, d: Float) = store.getStr(k, d.toString()).toFloatOrNull() ?: d

    fun imageParams() = SdParams(
        width = num("img_w", 384), height = num("img_h", 384),
        steps = num("img_steps", 12), cfg = numF("img_cfg", 0f), method = store.getStr("img_method", ""),
        negative = store.getStr("img_neg", ""), strength = numF("img_strength", 0.6f)
    )
    fun videoParams() = SdParams(
        width = num("vid_w", 256), height = num("vid_h", 256), steps = num("vid_steps", 20), cfg = numF("vid_cfg", 0f),
        method = store.getStr("vid_method", ""), negative = store.getStr("vid_neg", ""),
        frames = num("vid_frames", 13), fps = num("vid_fps", 16)
    )

    private fun sdFiles(video: Boolean): SdFiles {
        val p = { s: Slot -> ModelFiles.path(ctx, store, s) }
        return if (video) SdFiles(diffusion = p(Slot.VID_MODEL), vae = p(Slot.VID_VAE), t5xxl = p(Slot.VID_T5))
        else {
            val split = listOf(Slot.IMG_CLIP, Slot.IMG_T5, Slot.IMG_LLM).any { ModelFiles.has(store, it) }
            val main = p(Slot.IMG_MODEL)
            SdFiles(model = if (split) "" else main, diffusion = if (split) main else "", vae = p(Slot.IMG_VAE),
                clipL = p(Slot.IMG_CLIP), t5xxl = p(Slot.IMG_T5), llm = p(Slot.IMG_LLM))
        }
    }

    private fun generateMedia(prompt: String, video: Boolean) {
        val need = if (video) Slot.VID_MODEL else Slot.IMG_MODEL
        if (!ModelFiles.has(store, need)) { toast = "Add a ${if (video) "video" else "image"} model in Settings"; return }
        ImageSafety.check(prompt)?.let { toast = it; return }
        val ref = reference
        val refFile = ref?.let { b -> File(mediaDir, "ref_${System.currentTimeMillis()}.png").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 95, it) } } }
        messages += Msg("user", (if (video) "🎬 " else "🎨 ") + prompt, media = refFile?.absolutePath ?: "")
        store.saveChat(messages)
        reference = null
        busyMedia = true; generating = true; streaming = "Loading model…"
        viewModelScope.launch {
            val chatWasLoaded = Llama.loadedPath != null
            if (chatWasLoaded && ModelFiles.ramGb(ctx) < 10) Llama.unload()
            var result: String? = null
            try {
                val files = withContext(Dispatchers.IO) { sdFiles(video) }
                if (!ImageGen.load(files)) throw IllegalStateException("Model failed to load: " + ImageGen.lastError())
                val seed = System.nanoTime() and 0x7fffffff
                val onStep = { s: Int, n: Int -> viewModelScope.launch(Dispatchers.Main) { streaming = "${if (video) "Making video" else "Drawing"}… step $s / $n" }; Unit }
                streaming = if (video) "Making video…" else "Drawing…"
                if (video) {
                    val out = File(mediaDir, "vid_${System.currentTimeMillis()}.mp4")
                    if (ImageGen.video(prompt, videoParams(), seed, ref, out, onStep)) result = out.absolutePath
                    else throw IllegalStateException(ImageGen.lastError().ifBlank { "Video generation failed" })
                } else {
                    val bmp = ImageGen.image(prompt, imageParams(), seed, ref, onStep)
                        ?: throw IllegalStateException(ImageGen.lastError().ifBlank { "Image generation failed" })
                    val out = File(mediaDir, "img_${System.currentTimeMillis()}.png")
                    withContext(Dispatchers.IO) { out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    result = out.absolutePath
                }
            } catch (e: Throwable) {
                toast = e.message ?: "Generation failed"
            }
            ImageGen.free()
            if (result != null) messages += Msg("assistant", prompt, media = result)
            store.saveChat(messages)
            streaming = ""; busyMedia = false; generating = false
            if (chatWasLoaded && Llama.loadedPath == null) loadChatModel()
        }
    }

    fun saveMedia(m: Msg) {
        val f = File(m.media); if (!f.exists()) return
        viewModelScope.launch(Dispatchers.IO) {
            val video = m.isVideo
            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, f.name)
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/png")
                if (android.os.Build.VERSION.SDK_INT >= 29)
                    put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, if (video) "Movies/Ghosty" else "Pictures/Ghosty")
            }
            val coll = if (video) android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI else android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val uri = ctx.contentResolver.insert(coll, values)
            uri?.let { ctx.contentResolver.openOutputStream(it)?.use { o -> f.inputStream().copyTo(o) } }
            withContext(Dispatchers.Main) { toast = if (uri != null) "Saved to ${if (video) "Movies" else "Pictures"}/Ghosty" else "Save failed" }
        }
    }

    fun deleteMessage(m: Msg) {
        messages.remove(m); translations.remove(m.time)
        if (m.media.isNotEmpty()) File(m.media).delete()
        store.saveChat(messages)
    }

    // ---------------------------------------------------------------- memory
    fun remember(text: String, cat: MemCat = MemCat.PERSONAL) {
        if (memories.none { Mem.text(it) == text }) { memories += Mem.make(cat, text); store.saveMemories(memories); toast = "Saved to memory" }
    }
    fun forget(entry: String) { memories.remove(entry); store.saveMemories(memories) }
    fun editMemory(old: String, text: String, cat: MemCat) {
        val i = memories.indexOf(old); if (i < 0) return
        memories[i] = Mem.make(cat, text.trim()); store.saveMemories(memories)
    }

    private fun maybeSummarize() {
        val textMsgs = messages.filter { it.media.isEmpty() }
        if (textMsgs.size < 20 || textMsgs.size % 20 != 0 || Llama.loadedPath == null) return
        val chunk = textMsgs.takeLast(20).joinToString("\n") { (if (it.role == "user") "User: " else "Character: ") + it.text.lines().first().take(200) }
        generating = true
        viewModelScope.launch {
            val sum = Llama.chat(listOf("system" to Mem.SUMMARY_PROMPT, "user" to chunk), 120, 0.3f) { }
            generating = false
            if (sum.isNotBlank() && !sum.startsWith("[")) {
                memories += Mem.make(MemCat.SUMMARY, "${Mem.today()}: ${sum.trim()}")
                val sums = memories.filter { Mem.cat(it) == MemCat.SUMMARY }
                if (sums.size > 6) memories.remove(sums.first())
                store.saveMemories(memories)
            }
        }
    }

    // ---------------------------------------------------------------- translate one message
    fun translateMessage(m: Msg) {
        if (generating) return
        if (Llama.loadedPath == null) { toast = "Add a chat model in Settings"; return }
        val src = if (m.role == "assistant") chineseLines(m.text) else m.text
        val targets = Lang.entries.filter { it != Persona.detect(src) }
        generating = true; translatingId = m.time; translations[m.time] = ""
        viewModelScope.launch {
            val out = Llama.chat(listOf("system" to Persona.multi(targets), "user" to src), 220, 0.2f) { p ->
                viewModelScope.launch(Dispatchers.Main) { translations[m.time] = (translations[m.time] ?: "") + p }
            }
            delay(50); translations[m.time] = out.trim(); translatingId = null; generating = false
        }
    }

    // ---------------------------------------------------------------- settings
    fun chooseLang(l: Lang) { supportLang = l; store.supportLang = l }
    fun chooseAvatar(v: Boolean) { showAvatar = v; store.showAvatar = v }
    fun chooseGenZ(v: Boolean) { genZ = v; store.genZ = v }
    fun chooseMale(v: Boolean) { if (v != male) { male = v; store.male = v; clearChat() } }
    fun chooseMode(m: Mode) { mode = m; store.mode = m }
    fun chooseRegion(r: Region) { region = r; store.region = r }
    fun setHskLevel(l: Int) { hsk = l; store.hsk = l }
    fun setName(n: String) { userName = n; store.userName = n }
    fun setPinyin(v: Boolean) { showPinyin = v; store.showPinyin = v }
    fun setEnglish(v: Boolean) { showEnglish = v; store.showEnglish = v }
    fun unlockXxx(v: Boolean) { xxxUnlocked = v; store.xxxUnlocked = v; if (!v && mode == Mode.XXX) chooseMode(Mode.FLIRT) }
    fun setXxxPromptText(s: String) { xxxPrompt = s; store.xxxPrompt = s }
    fun confirmAdult(name: String, level: Int, isMale: Boolean) {
        male = isMale; store.male = isMale
        store.adultConfirmed = true; setName(name.trim()); setHskLevel(level)
        screen = if (Llama.loadedPath == null) Screen.SETTINGS else Screen.CHAT
    }
}

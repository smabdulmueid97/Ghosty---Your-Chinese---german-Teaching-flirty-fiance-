package com.ghosty.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

data class Msg(val role: String, val text: String, val time: Long = System.currentTimeMillis(), val media: String = "")

val Msg.isImage get() = media.endsWith(".png")
val Msg.isVideo get() = media.endsWith(".mp4")

/** All app data lives in the app's private storage on the phone. */
class Store(private val ctx: Context) {
    private val prefs = ctx.getSharedPreferences("ghosty", Context.MODE_PRIVATE)
    private val chatFile = File(ctx.filesDir, "chat.json")
    private val memFile = File(ctx.filesDir, "memories.json")
    private val wordsFile = File(ctx.filesDir, "saved_words.json")

    var adultConfirmed: Boolean
        get() = prefs.getBoolean("adult", false)
        set(v) = prefs.edit().putBoolean("adult", v).apply()
    var xxxUnlocked: Boolean
        get() = prefs.getBoolean("xxx", false)
        set(v) = prefs.edit().putBoolean("xxx", v).apply()
    var userName: String
        get() = prefs.getString("name", "") ?: ""
        set(v) = prefs.edit().putString("name", v).apply()
    var hsk: Int
        get() = prefs.getInt("hsk", 1)
        set(v) = prefs.edit().putInt("hsk", v).apply()
    var mode: Mode
        get() = Mode.valueOf(prefs.getString("mode", "NORMAL")!!)
        set(v) = prefs.edit().putString("mode", v.name).apply()
    var region: Region
        get() = Region.valueOf(prefs.getString("region", "STANDARD")!!)
        set(v) = prefs.edit().putString("region", v.name).apply()
    var showPinyin: Boolean
        get() = prefs.getBoolean("pinyin", true)
        set(v) = prefs.edit().putBoolean("pinyin", v).apply()
    var showEnglish: Boolean
        get() = prefs.getBoolean("english", true)
        set(v) = prefs.edit().putBoolean("english", v).apply()
    var supportLang: Lang
        get() = Lang.valueOf(prefs.getString("lang", "EN")!!)
        set(v) = prefs.edit().putString("lang", v.name).apply()
    var showAvatar: Boolean
        get() = prefs.getBoolean("avatar", true)
        set(v) = prefs.edit().putBoolean("avatar", v).apply()
    var male: Boolean
        get() = prefs.getBoolean("male", false)
        set(v) = prefs.edit().putBoolean("male", v).apply()
    var genZ: Boolean
        get() = prefs.getBoolean("genz", true)
        set(v) = prefs.edit().putBoolean("genz", v).apply()
    /** Unfinished downloads ("fileName|url"); resumed automatically on next launch. */
    var pendingDownloads: Set<String>
        get() = prefs.getStringSet("pending", emptySet()) ?: emptySet()
        set(v) = prefs.edit().putStringSet("pending", v).apply()
    var xxxPrompt: String
        get() = prefs.getString("xxxPrompt", "") ?: ""
        set(v) = prefs.edit().putString("xxxPrompt", v).apply()
    var modelPath: String
        get() = prefs.getString("modelPath", "") ?: ""
        set(v) = prefs.edit().putString("modelPath", v).apply()
    /** Model file links: slot name -> content URI (the user's own files). */
    fun slotUri(slot: String): String = prefs.getString("slot_$slot", "") ?: ""
    fun setSlotUri(slot: String, uri: String) = prefs.edit().putString("slot_$slot", uri).apply()
    fun slotName(slot: String): String = prefs.getString("slotname_$slot", "") ?: ""
    fun setSlotName(slot: String, n: String) = prefs.edit().putString("slotname_$slot", n).apply()
    fun getStr(k: String, d: String) = prefs.getString(k, d) ?: d
    fun putStr(k: String, v: String) = prefs.edit().putString(k, v).apply()

    var lovePoints: Int
        get() = prefs.getInt("love", 0)
        set(v) = prefs.edit().putInt("love", v).apply()
    var streak: Int
        get() = prefs.getInt("streak", 0)
        set(v) = prefs.edit().putInt("streak", v).apply()
    private var lastDay: String
        get() = prefs.getString("lastDay", "") ?: ""
        set(v) = prefs.edit().putString("lastDay", v).apply()

    /** Adds points for a message and handles the daily streak bonus. Returns points gained. */
    fun addLove(text: String): Int {
        var gain = Love.pointsFor(text)
        val today = LocalDate.now()
        if (lastDay != today.toString()) {
            streak = if (lastDay == today.minusDays(1).toString()) streak + 1 else 1
            lastDay = today.toString()
            gain += 10 + minOf(streak, 7) * 2
        }
        lovePoints += gain
        return gain
    }

    fun loadChat(): MutableList<Msg> = readList(chatFile) { o -> Msg(o.getString("r"), o.getString("t"), o.optLong("ts"), o.optString("m", "")) }
    fun saveChat(list: List<Msg>) = writeList(chatFile, list) { JSONObject().put("r", it.role).put("t", it.text).put("ts", it.time).put("m", it.media) }

    fun loadMemories(): MutableList<String> = readList(memFile) { it.getString("m") }
    fun saveMemories(list: List<String>) = writeList(memFile, list) { JSONObject().put("m", it) }

    fun loadWords(): MutableList<String> = readList(wordsFile) { it.getString("w") }
    fun saveWords(list: List<String>) = writeList(wordsFile, list) { JSONObject().put("w", it) }

    fun exportAll(): String = JSONObject()
        .put("name", userName).put("hsk", hsk).put("love", lovePoints).put("streak", streak)
        .put("chat", JSONArray(loadChat().map { JSONObject().put("r", it.role).put("t", it.text).put("ts", it.time).put("m", it.media) }))
        .put("memories", JSONArray(loadMemories()))
        .put("words", JSONArray(loadWords()))
        .toString(2)

    private fun <T> readList(f: File, map: (JSONObject) -> T): MutableList<T> = try {
        if (!f.exists()) mutableListOf() else {
            val a = JSONArray(f.readText())
            MutableList(a.length()) { map(a.getJSONObject(it)) }
        }
    } catch (e: Exception) { mutableListOf() }

    private fun <T> writeList(f: File, list: List<T>, map: (T) -> JSONObject) {
        val a = JSONArray(); list.forEach { a.put(map(it)) }
        val tmp = File(f.path + ".tmp"); tmp.writeText(a.toString()); tmp.renameTo(f)
    }
}

/** Picks up simple facts automatically so Ghosty remembers them. */
object AutoMemory {
    private val patterns = listOf(
        Regex("(?i)\\bmy name is ([\\p{L} ]{2,20})"),
        Regex("(?i)\\bcall me ([\\p{L}]{2,20})"),
        Regex("我叫([\\p{L}]{1,10})"),
        Regex("(?i)\\bi(?:'m| am) from ([\\p{L} ]{2,30})"),
        Regex("我是([\\p{IsHan}]{1,6})人"),
        Regex("(?i)\\bi (?:like|love) ([\\p{L} ]{2,30})"),
        Regex("我喜欢([\\p{IsHan}A-Za-z]{1,12})"),
        Regex("(?i)\\bmy birthday is ([\\p{L}0-9 ]{3,20})"),
    )
    fun extract(text: String): List<String> = patterns.mapNotNull { p ->
        p.find(text)?.let { m -> "User said: \"${m.value.trim()}\"" }
    }
    fun nameFrom(text: String): String? =
        patterns.take(3).firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1)?.trim() }
}

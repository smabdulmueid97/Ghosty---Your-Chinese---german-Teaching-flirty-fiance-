package com.ghosty.app

import java.time.LocalDate

/** Memory categories. Stored as "CAT|text" so older plain entries still load (as Personal). */
enum class MemCat(val label: String, val emoji: String) {
    PERSONAL("About you", "🙂"), LIKES("Likes & preferences", "💜"), BOUNDARY("Boundaries", "🛑"),
    MILESTONE("Timeline", "📅"), SUMMARY("Chat summaries", "📝")
}

object Mem {
    fun make(c: MemCat, text: String) = "${c.name}|$text"
    fun cat(s: String): MemCat = s.substringBefore('|', "").let { n -> MemCat.entries.firstOrNull { it.name == n } } ?: MemCat.PERSONAL
    fun text(s: String): String = if (MemCat.entries.any { s.startsWith(it.name + "|") }) s.substringAfter('|') else s
    fun today(): String = LocalDate.now().toString()

    /** Memory block for the system prompt, grouped by category, newest kept. */
    fun promptBlock(all: List<String>): String = buildString {
        val by = all.groupBy { cat(it) }
        by[MemCat.BOUNDARY]?.let { b ->
            append("BOUNDARIES THE USER SET (always respect them, in every mode):\n")
            b.takeLast(10).forEach { append("- ").append(text(it)).append('\n') }
        }
        val facts = (by[MemCat.PERSONAL].orEmpty() + by[MemCat.LIKES].orEmpty()).takeLast(15)
        if (facts.isNotEmpty()) {
            append("THINGS YOU REMEMBER ABOUT THE USER:\n")
            facts.forEach { append("- ").append(text(it)).append('\n') }
        }
        by[MemCat.MILESTONE]?.let { m ->
            append("YOUR RELATIONSHIP TIMELINE:\n")
            m.takeLast(8).forEach { append("- ").append(text(it)).append('\n') }
        }
        by[MemCat.SUMMARY]?.let { s ->
            append("SUMMARIES OF EARLIER CHATS:\n")
            s.takeLast(3).forEach { append("- ").append(text(it)).append('\n') }
        }
    }

    const val SUMMARY_PROMPT = "Summarize this chat between the user and the character in 2 short English sentences. " +
        "Focus on facts about the user, feelings, plans and shared events. Output only the summary."
}

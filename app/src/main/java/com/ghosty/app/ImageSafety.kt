package com.ghosty.app

/** The only check on image/video prompts: no minors. Everything else is left to the user's model. */
object ImageSafety {
    private val minors = listOf(
        "loli", "lolicon", "shota", "shotacon", "child", "children", "kid", "kids", "toddler", "infant", "minor",
        "underage", "preteen", "pre-teen", "teen", "teens", "teenage", "teenager", "schoolgirl", "schoolboy",
        "little girl", "little boy", "young girl", "young boy", "middle school", "elementary school",
        "儿童", "小孩", "萝莉", "正太", "未成年", "初中生", "小学生", "幼女", "kinder", "mädchen", "schülerin"
    )

    fun check(prompt: String): String? {
        val t = " " + prompt.lowercase().replace(Regex("[^\\p{L}\\p{N}-]+"), " ") + " "
        val hit = minors.any { m -> if (m.any { it.code > 0x2E80 }) m in prompt else " $m " in t }
        if (hit || Regex("(?<![0-9])(1[0-7]|[1-9])\\s*(yo|y o|years? old|year-old|岁)").containsMatchIn(t))
            return "Images or videos of anyone under 18 aren't allowed."
        return null
    }
}

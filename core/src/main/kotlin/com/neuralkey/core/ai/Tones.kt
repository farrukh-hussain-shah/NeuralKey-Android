package com.neuralkey.core.ai

/** The AI tones (Settings > AI Tone Adjustment), the same 33 as iOS, in the same order. */
enum class AiTone(val id: String, val title: String) {
    HUMANIZE("humanize", "Humanize"),
    TRANSLATE("translate", "Translate"),
    FIX_GRAMMAR("fixGrammar", "Fix Grammar"),
    SHORTEN("shorten", "Shorten"),
    EXPAND("expand", "Expand"),
    SIMPLIFY("simplify", "Simplify"),
    BULLETS("bullets", "Bullets"),
    EMOJIFY("emojify", "Emojify"),
    PROFESSIONAL("professional", "Professional"),
    EMAIL("email", "Email"),
    FORMAL("formal", "Formal"),
    DIPLOMATIC("diplomatic", "Diplomatic"),
    PERSUASIVE("persuasive", "Persuasive"),
    ASSERTIVE("assertive", "Assertive"),
    URGENT("urgent", "Urgent"),
    CASUAL("casual", "Casual"),
    FUNNY("funny", "Funny"),
    FRIENDLY("friendly", "Friendly"),
    WITTY("witty", "Witty"),
    SARCASTIC("sarcastic", "Sarcastic"),
    GEN_Z("genZ", "Gen Z"),
    EMPATHETIC("empathetic", "Empathetic"),
    POLITE("polite", "Polite"),
    POETIC("poetic", "Poetic"),
    EXCITED("excited", "Excited"),
    CONFIDENT("confident", "Confident"),
    ROMANTIC("romantic", "Romantic"),
    DRAMATIC("dramatic", "Dramatic"),
    FLIRTY("flirty", "Flirty"),
    APOLOGETIC("apologetic", "Apologetic"),
    STORYTELLER("storyteller", "Storyteller"),
    OLD_ENGLISH("oldEnglish", "Old English"),
    ROBOT("robot", "Robot");

    companion object {
        const val MINIMUM_SELECTION = 5
        val DEFAULT_SELECTION: Set<AiTone> = setOf(
            HUMANIZE, FIX_GRAMMAR, SIMPLIFY, EMOJIFY, PROFESSIONAL, FORMAL, FUNNY, CONFIDENT, ROMANTIC, DRAMATIC,
        )
        const val DEFAULT_TONE_FREQUENCY = 3

        fun byId(id: String): AiTone? = entries.firstOrNull { it.id == id }

        fun initialUsage(): Map<String, Int> = DEFAULT_SELECTION.associate { it.id to DEFAULT_TONE_FREQUENCY }
    }
}

enum class AiToneCategory(val title: String, val tones: List<AiTone>) {
    ESSENTIALS("Essentials", listOf(AiTone.HUMANIZE, AiTone.TRANSLATE, AiTone.FIX_GRAMMAR, AiTone.SHORTEN, AiTone.EXPAND, AiTone.SIMPLIFY, AiTone.BULLETS, AiTone.EMOJIFY)),
    PROFESSIONAL("Professional", listOf(AiTone.PROFESSIONAL, AiTone.EMAIL, AiTone.FORMAL, AiTone.DIPLOMATIC, AiTone.PERSUASIVE, AiTone.ASSERTIVE, AiTone.URGENT)),
    SOCIAL("Social", listOf(AiTone.CASUAL, AiTone.FUNNY, AiTone.FRIENDLY, AiTone.WITTY, AiTone.SARCASTIC, AiTone.GEN_Z)),
    EMOTIONAL_CREATIVE("Emotional & Creative", listOf(
        AiTone.EMPATHETIC, AiTone.POLITE, AiTone.POETIC, AiTone.EXCITED, AiTone.CONFIDENT, AiTone.ROMANTIC,
        AiTone.DRAMATIC, AiTone.FLIRTY, AiTone.APOLOGETIC, AiTone.STORYTELLER, AiTone.OLD_ENGLISH, AiTone.ROBOT,
    )),
}

/** One chip in the Improve panel: Improve, Rephrase, or one of the user's tones. */
sealed class RewriteTone {
    abstract val id: String
    abstract val title: String

    object Improve : RewriteTone() { override val id = "improve"; override val title = "Improve" }
    object Rephrase : RewriteTone() { override val id = "rephrase"; override val title = "Rephrase" }
    data class Tone(val tone: AiTone) : RewriteTone() {
        override val id: String get() = tone.id
        override val title: String get() = tone.title
    }

    /** The English name in the training data ("Improve", "Fix Grammar"). */
    val trainingName: String
        get() = when (this) {
            is Tone -> tone.id.fold(StringBuilder()) { sb, c ->
                if (c.isUpperCase()) sb.append(' ')
                sb.append(if (sb.isEmpty()) c.uppercaseChar() else c)
            }.toString()
            else -> title
        }

    val instruction: String
        get() = when (this) {
            Improve -> "Improve the text: fix grammar, spelling and punctuation, and make it clearer and more natural while keeping the meaning and the writer's voice."
            Rephrase -> "Rephrase the text with different wording and sentence structure, keeping the same meaning and a similar length."
            is Tone -> INSTRUCTIONS[tone] ?: "Rewrite the text in a ${tone.id} tone."
        }

    companion object {
        /** Improve and Rephrase, then the user's tones, most used first (ties keep the screen order). */
        fun available(selected: Set<AiTone>, usage: Map<String, Int>): List<RewriteTone> {
            val tones = AiTone.entries
                .filter { it in selected && it != AiTone.TRANSLATE }
                .withIndex()
                .sortedWith(compareByDescending<IndexedValue<AiTone>> { usage[it.value.id] ?: 0 }.thenBy { it.index })
                .map { Tone(it.value) }
            return listOf(Improve, Rephrase) + tones
        }

        private val INSTRUCTIONS: Map<AiTone, String> = mapOf(
            AiTone.HUMANIZE to "Make the text sound natural and human, like a real person typed it: relaxed wording, no robotic or overly formal phrasing.",
            AiTone.TRANSLATE to "Rewrite the text faithfully, changing only what is needed for the target language.",
            AiTone.FIX_GRAMMAR to "Fix only grammar, spelling and punctuation mistakes. Keep the wording otherwise unchanged.",
            AiTone.SHORTEN to "Make the text shorter and more concise while keeping its key meaning.",
            AiTone.EXPAND to "Expand the text with a little more detail and context, without inventing facts.",
            AiTone.SIMPLIFY to "Simplify the text: short sentences and everyday words that anyone can understand.",
            AiTone.BULLETS to "Turn the text into a short bulleted list (use \"• \" bullets on separate lines).",
            AiTone.EMOJIFY to "Keep the text and add fitting emojis to make it expressive.",
            AiTone.PROFESSIONAL to "Make the text professional and polished, suitable for work.",
            AiTone.EMAIL to "Rewrite the text as a short, well-formed email message body.",
            AiTone.FORMAL to "Make the text formal and respectful.",
            AiTone.DIPLOMATIC to "Make the text diplomatic and tactful, softening anything that could offend.",
            AiTone.PERSUASIVE to "Make the text persuasive and convincing.",
            AiTone.ASSERTIVE to "Make the text assertive and direct, confident without being rude.",
            AiTone.URGENT to "Make the text convey urgency clearly and politely.",
            AiTone.CASUAL to "Make the text casual and relaxed, like chatting with a friend.",
            AiTone.FUNNY to "Make the text funny and light-hearted while keeping the message.",
            AiTone.FRIENDLY to "Make the text warm and friendly.",
            AiTone.WITTY to "Make the text witty and clever.",
            AiTone.SARCASTIC to "Make the text playfully sarcastic, never mean.",
            AiTone.GEN_Z to "Rewrite the text in Gen Z style, with current casual slang.",
            AiTone.EMPATHETIC to "Make the text empathetic and caring, showing understanding.",
            AiTone.POLITE to "Make the text polite and courteous.",
            AiTone.POETIC to "Make the text poetic and lyrical.",
            AiTone.EXCITED to "Make the text excited and enthusiastic.",
            AiTone.CONFIDENT to "Make the text confident and self-assured.",
            AiTone.ROMANTIC to "Make the text romantic and affectionate.",
            AiTone.DRAMATIC to "Make the text dramatic and expressive.",
            AiTone.FLIRTY to "Make the text playful and flirty, keeping it tasteful.",
            AiTone.APOLOGETIC to "Make the text apologetic and sincere.",
            AiTone.STORYTELLER to "Retell the text as a short, engaging little story.",
            AiTone.OLD_ENGLISH to "Rewrite the text in an old-fashioned, Shakespearean English style.",
            AiTone.ROBOT to "Rewrite the text as a robot would say it: precise, mechanical and playful.",
        )
    }
}

/** The language rewritten options (or a translation) are written in. */
data class RewriteLanguage(val id: String, val name: String, val shortName: String, val promptName: String?) {
    val isDetect: Boolean get() = promptName == null
    val trainingName: String get() = if (isDetect) "Detect" else name

    companion object {
        val DETECT = RewriteLanguage("detect", "Detect Language", "Auto", null)
        val ENGLISH_US = RewriteLanguage("en-US", "English (US)", "English", "American English")

        val ALL: List<RewriteLanguage> = listOf(
            ENGLISH_US,
            DETECT,
            RewriteLanguage("en-GB", "English (UK)", "English", "British English"),
            RewriteLanguage("en-AU", "English (Australia)", "English", "Australian English"),
            RewriteLanguage("es-ES", "Spanish (Spain)", "Spanish", "Spanish as spoken in Spain"),
            RewriteLanguage("es-419", "Spanish (Latin America)", "Spanish", "Latin American Spanish"),
            RewriteLanguage("fr-FR", "French (France)", "French", "French"),
            RewriteLanguage("pt-BR", "Portuguese (Brazil)", "Portuguese", "Brazilian Portuguese"),
            RewriteLanguage("de-DE", "German", "German", "German"),
            RewriteLanguage("it-IT", "Italian", "Italian", "Italian"),
            RewriteLanguage("ru-RU", "Russian", "Russian", "Russian"),
            RewriteLanguage("ar", "Arabic", "Arabic", "Arabic"),
            RewriteLanguage("zh-Hans", "Chinese (Simplified)", "Chinese", "Simplified Chinese"),
            RewriteLanguage("hi-IN", "Hindi", "Hindi", "Hindi"),
            RewriteLanguage("ur-PK", "Urdu", "Urdu", "Urdu"),
            RewriteLanguage("tr-TR", "Turkish", "Turkish", "Turkish"),
            RewriteLanguage("ja-JP", "Japanese", "Japanese", "Japanese"),
            RewriteLanguage("ko-KR", "Korean", "Korean", "Korean"),
        )

        fun withId(id: String?): RewriteLanguage = ALL.firstOrNull { it.id == id } ?: ENGLISH_US
    }
}

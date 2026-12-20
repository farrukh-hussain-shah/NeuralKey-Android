package com.neuralkey.aikeyboard.data

import android.content.Context
import android.graphics.Paint

/** One emoji of the panel: what it draws, its skin tones, and the words that find it. */
data class Emoji(val value: String, val name: String, val tones: List<String>, val keywords: String)

enum class EmojiCategory(val id: String, val title: String, val symbol: String) {
    RECENT("recent", "Recently Used", "🕘"),
    SMILEYS("smileys", "Smileys & People", "😀"),
    ANIMALS("animals", "Animals & Nature", "🐻"),
    FOOD("food", "Food & Drink", "🍔"),
    ACTIVITY("activity", "Activity", "⚽"),
    TRAVEL("travel", "Travel & Places", "🚗"),
    OBJECTS("objects", "Objects", "💡"),
    SYMBOLS("symbols", "Symbols", "❤️"),
    FLAGS("flags", "Flags", "🏳️"),
}

/**
 * The emoji list from the iOS app (assets/Emoji.txt), keeping only emoji this phone can draw.
 * Loaded once, off the main thread, the first time the panel opens.
 */
object EmojiCatalog {
    @Volatile private var loaded: Map<EmojiCategory, List<Emoji>>? = null
    @Volatile private var keywords: Map<String, Map<String, String>> = emptyMap()

    fun categories(context: Context): Map<EmojiCategory, List<Emoji>> {
        loaded?.let { return it }
        synchronized(this) {
            loaded?.let { return it }
            val paint = Paint()
            val result = LinkedHashMap<EmojiCategory, MutableList<Emoji>>()
            runCatching {
                context.assets.open("Emoji.txt").bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val f = line.split('\t')
                        if (f.size < 4) continue
                        val category = EmojiCategory.entries.firstOrNull { it.id == f[0] } ?: continue
                        val value = f[1]
                        if (!paint.hasGlyph(value)) continue
                        val tones = f.getOrNull(4)?.split(' ')?.filter { it.isNotBlank() && paint.hasGlyph(it) }.orEmpty()
                        result.getOrPut(category) { ArrayList() } += Emoji(value, f[3], tones, f.getOrNull(5).orEmpty().lowercase())
                    }
                }
            }
            loaded = result
            return result
        }
    }

    /** Emoji whose name or keywords (English, plus the keyboard language's own) start with [query]. */
    fun search(context: Context, query: String, language: String, limit: Int = 60): List<Emoji> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val local = localKeywords(context, language)
        return categories(context).values.flatten().asSequence().filter { e ->
            e.keywords.split(' ').any { it.startsWith(q) } || (local[e.value]?.split(' ')?.any { it.startsWith(q) } == true)
        }.take(limit).toList()
    }

    private fun localKeywords(context: Context, language: String): Map<String, String> {
        if (language == "en") return emptyMap()
        keywords[language]?.let { return it }
        val map = runCatching {
            context.assets.open("EmojiKeywords-$language.txt").bufferedReader().useLines { lines ->
                lines.mapNotNull { line -> line.split('\t').takeIf { it.size >= 2 }?.let { it[0] to it[1].lowercase() } }.toMap()
            }
        }.getOrDefault(emptyMap())
        keywords = keywords + (language to map)
        return map
    }
}

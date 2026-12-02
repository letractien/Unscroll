package com.oryvii.unscroll.data.learning

import java.text.Normalizer

internal object PinyinAnswer {
    private val toneMarks = mapOf('\u0304' to 1, '\u0301' to 2, '\u030C' to 3, '\u0300' to 4)
    private val separators = Regex("[\\s'’\\p{P}&&[^:]]+")

    private data class Syllable(val letters: String, val tone: Int)

    fun matches(input: String, readings: List<String>): Boolean {
        val text = normalize(input)
        if (text.isEmpty()) return false
        val chunks = text.split(separators).filter { it.isNotEmpty() }
        return readings.any { reading ->
            val expected = normalize(reading).split(separators).filter { it.isNotEmpty() }
                .map { syllable(it) ?: return@any false }
            var index = 0
            expected.isNotEmpty() && chunks.all { chunk ->
                var offset = 0
                while (offset < chunk.length) {
                    val target = expected.getOrNull(index++) ?: return@all false
                    val start = offset
                    for (letter in target.letters) {
                        if (chunk.getOrNull(offset++) != letter) return@all false
                        if (chunk.getOrNull(offset) in toneMarks) offset++
                    }
                    if (chunk.getOrNull(offset)?.let { it in '0'..'5' } == true) offset++
                    if (syllable(chunk.substring(start, offset)) != target) return@all false
                }
                true
            } && index == expected.size
        }
    }

    private fun normalize(value: String) = Normalizer.normalize(
        Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(), Normalizer.Form.NFD
    ).replace("u\u0308", "v").replace("u:", "v")

    private fun syllable(value: String): Syllable? {
        val letters = value.filter { it in 'a'..'z' }
        val marked = value.mapNotNull(toneMarks::get)
        val numbered = value.lastOrNull()?.digitToIntOrNull()?.let { if (it == 0) 5 else it }
        if (letters.isEmpty() || marked.size > 1 || (numbered != null && marked.isNotEmpty())) return null
        if (value.length != letters.length + marked.size + (if (numbered == null) 0 else 1)) return null
        return Syllable(letters, numbered ?: marked.firstOrNull() ?: 5)
    }
}

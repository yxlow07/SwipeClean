package app.swipeclean.core.search

import java.text.Normalizer

private const val LENGTH = 77
private const val END_OF_WORD = "</w>"

/**
 * CLIP's way of cutting text into numbers. The whole vocabulary follows from the list of
 * merges, so only that is shipped.
 */
class Tokenizer(merges: List<String>) {
    /** The character each byte is written as. Printable ones stand for themselves. */
    private val byteChars: CharArray
    private val ranks = HashMap<String, Int>(merges.size * 2)
    private val ids = HashMap<String, Int>(merges.size * 2)
    private val start: Int
    private val end: Int

    init {
        val printable = (33..126) + (161..172) + (174..255)
        val others = (0..255) - printable.toSet()
        byteChars = CharArray(256)
        printable.forEach { byteChars[it] = it.toChar() }
        others.forEachIndexed { n, byte -> byteChars[byte] = (256 + n).toChar() }
        // The vocabulary lists the printable ones first.
        val order = (printable + others).map { byteChars[it].toString() }
        val words = order + order.map { it + END_OF_WORD } + merges.map { it.replace(" ", "") }
        words.forEachIndexed { id, word -> ids[word] = id }
        merges.forEachIndexed { rank, pair -> ranks[pair] = rank }
        start = words.size
        end = words.size + 1
    }

    /** Start, the pieces of [text], end, then zeros up to the model's length. */
    fun encode(text: String): LongArray {
        val clean = Normalizer.normalize(text, Normalizer.Form.NFC).replace(SPACES, " ").lowercase()
        val pieces = PARTS.findAll(clean).flatMap { pieces(it.value) }.take(LENGTH - 2).toList()
        val out = LongArray(LENGTH)
        out[0] = start.toLong()
        pieces.forEachIndexed { i, id -> out[i + 1] = id.toLong() }
        out[pieces.size + 1] = end.toLong()
        return out
    }

    /** Joins the commonest pairs first until none is left to join. */
    private fun pieces(word: String): List<Int> {
        val parts = word.toByteArray().mapTo(ArrayList()) { byteChars[it.toInt() and 0xFF].toString() }
        parts[parts.lastIndex] = parts.last() + END_OF_WORD
        while (parts.size > 1) {
            var best = -1
            var rank = Int.MAX_VALUE
            for (i in 0 until parts.lastIndex) {
                val found = ranks["${parts[i]} ${parts[i + 1]}"] ?: continue
                if (found < rank) {
                    best = i
                    rank = found
                }
            }
            if (best < 0) break
            parts[best] = parts[best] + parts.removeAt(best + 1)
        }
        return parts.mapNotNull(ids::get)
    }

    private companion object {
        val SPACES = Regex("\\s+")
        val PARTS = Regex("'s|'t|'re|'ve|'m|'ll|'d|\\p{L}+|\\p{N}|[^\\s\\p{L}\\p{N}]+")
    }
}

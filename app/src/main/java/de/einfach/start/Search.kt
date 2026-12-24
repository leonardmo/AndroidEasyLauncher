package de.einfach.start

import java.text.Normalizer

/** Finds names despite capitals, umlauts, word order, half-typed words and one wrong letter per word. */
object Search {
    /** Said to a person rather than to a search field: "Bitte rufe Anna an". */
    private val chatter = setOf(
        "bitte", "ruf", "rufe", "an", "anrufen", "offne", "offnen", "suche", "such", "suchen", "zeig", "zeige", "mir", "ich",
        "mochte", "will", "mit", "sehen", "schauen", "spiel", "spiele", "nach", "starte",
    )

    private fun plain(s: String) = Normalizer.normalize(s.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")
    private fun words(s: String) = plain(s).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Without the chatter, unless nothing would be left. Keeps the spelling, for the film index. */
    fun essence(spoken: String): String {
        val all = spoken.trim().split(Regex("\\s+"))
        return all.filter { w -> words(w).any { it !in chatter } }.ifEmpty { all }.joinToString(" ").trim(' ', '.', '?', '!', ',')
    }

    fun matches(query: String, name: String): Boolean {
        val wanted = words(essence(query))
        // Also written as one word: "Rosenheimcops".
        val there = words(name).let { w -> w + w.indices.map { w.drop(it).joinToString("") } }
        return wanted.isNotEmpty() && wanted.all { w -> there.any { it.startsWith(w) || (w.length >= 4 && close(w, it)) } }
    }

    /** 0: that is its name (or the beginning of it), 1: the name contains it, 2: neither. An article does not count. */
    fun rank(query: String, name: String): Int {
        fun size(s: String) = words(s).count { it !in articles }
        return if (!matches(query, name)) 2 else if (size(essence(query)) == size(name)) 0 else 1
    }

    private val articles = setOf("der", "die", "das", "ein", "eine")

    /**
     * For an index that knows no wrong letters, only beginnings of words: what else to ask it, best guess first.
     * The answers are far too many and have to go through [matches].
     */
    fun guesses(query: String): List<String> {
        val all = query.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        fun stem(w: String, length: Int = 3) = if (w.length < 4) w else w.take(length)
        // The wrong letter may be among the first three: in one word at a time, the others stay.
        val early = all.indices.filter { all[it].length > 3 }.flatMap { i ->
            beginnings(all[i]).map { other -> all.mapIndexed { j, w -> if (i == j) other else stem(w) }.joinToString(" ") }
        }
        return (listOf(all.joinToString(" ") { stem(it, maxOf(3, it.length / 2)) }, all.joinToString(" ") { stem(it) }) + early).distinct().take(8)
    }

    /** "Kuchenschlacht" for "Küchenschlacht", "Strum" for "Sturm", "Ttaort" for "Tatort". */
    private fun beginnings(w: String): List<String> {
        val vowel = w.take(3).indexOfFirst { it in umlauts }
        return listOfNotNull(
            if (vowel < 0) null else w.take(3).replaceRange(vowel, vowel + 1, umlauts.getValue(w[vowel])),
            "${w[0]}${w[1]}${w[3]}", "${w[0]}${w[2]}${w[1]}",
        )
    }

    private val umlauts = mapOf('a' to "ä", 'o' to "ö", 'u' to "ü")

    /** At most one letter wrong, missing or too many, or two swapped; the end of [name] may still be untyped. */
    private fun close(typed: String, name: String) =
        listOf(-1, 0, 1).any { d -> (typed.length + d).let { it in 1..name.length && oneOff(typed, name.take(it)) } }

    private fun oneOff(a: String, b: String): Boolean {
        val same = a.commonPrefixWith(b).length
        val (x, y) = a.drop(same) to b.drop(same)
        return x == y || x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1) ||
            (x.length > 1 && y.length > 1 && x[0] == y[1] && x[1] == y[0] && x.drop(2) == y.drop(2))
    }
}

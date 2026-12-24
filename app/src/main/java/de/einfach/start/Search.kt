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
        val there = words(name)
        return wanted.isNotEmpty() && wanted.all { w -> there.any { it.startsWith(w) || (w.length >= 4 && close(w, it)) } }
    }

    /** At most one letter wrong, missing or too many; the end of [name] may still be untyped. */
    private fun close(typed: String, name: String) =
        listOf(-1, 0, 1).any { d -> (typed.length + d).let { it in 1..name.length && oneOff(typed, name.take(it)) } }

    private fun oneOff(a: String, b: String): Boolean {
        val same = a.commonPrefixWith(b).length
        val (x, y) = a.drop(same) to b.drop(same)
        return x == y || x.drop(1) == y.drop(1) || x.drop(1) == y || x == y.drop(1)
    }
}

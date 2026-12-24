package de.einfach.start

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.Normalizer

/**
 * What the keyboard suggests: the rest of the word being typed, the right spelling of a wrong one, or what usually
 * comes next. Everything happens on the device. [said] are her own words and pairs of words, learned from her typing.
 */
class Words(list: Sequence<Pair<String, Int>>, private val said: Said = Said()) {
    private class Entry(val word: String, val plain: String, val weight: Int)

    private val all = list.map { (w, n) -> Entry(w, plain(w), n) }.sortedBy { it.plain }.toList()
    private val known = all.mapTo(HashSet()) { it.word }

    fun knows(word: String) = word in known || word.replaceFirstChar(Char::lowercase) in known

    /** [before]: the text up to the cursor. The best first, at most [count]. */
    fun suggest(before: String, count: Int = 3): List<String> {
        val typed = typedWord(before)
        val rest = before.dropLast(typed.length)
        val begins = beginsSentence(rest)
        val last = if (begins) "" else typedWord(rest.trimEnd())
        if (typed.isEmpty()) {
            // Only after a space: a comma or bracket is not the end of what she wants to say.
            if (rest.isNotEmpty() && !rest.last().isWhitespace()) return emptyList()
            return (said.after(last) + next[last.lowercase()].orEmpty() + common).distinct().filter { !it.equals(last, ignoreCase = true) }.take(count).map { if (begins) it.replaceFirstChar(Char::uppercase) else it }
        }
        val p = plain(typed)
        val found = HashMap<String, Int>()
        fun offer(word: String, score: Int) { if (score > (found[word] ?: Int.MIN_VALUE)) found[word] = score }
        val follow = said.after(last) + next[last.lowercase()].orEmpty()
        // A capital in the middle of a sentence begins a noun or a name.
        val noun = typed[0].isUpperCase() && !begins
        fun bonus(word: String) = said.often(word) + (if (word in follow) 60 else 0) + (if (noun && word[0].isUpperCase()) 50 else 0)
        var i = all.binarySearch { it.plain.compareTo(p) }.let { if (it < 0) -it - 1 else it }
        while (i > 0 && all[i - 1].plain == p) i--
        while (i < all.size && all[i].plain.startsWith(p)) {
            val e = all[i++]
            if (fits(typed, e.word)) offer(e.word, e.weight - 2 * (e.plain.length - p.length).coerceAtMost(12) + bonus(e.word))
        }
        // Also those the list lacks, or only has as another word: "vielen Dank".
        follow.filter { plain(it).startsWith(p) && fits(typed, it) }.forEach { offer(it, 190 + bonus(it)) }
        said.words().filter { plain(it).startsWith(p) }.forEach { offer(it, 90 + bonus(it)) }
        // Too short to know what was meant; the right word, though badly known, is better than a wrong one.
        if ((p.length >= 4 || p.length == 3 && found.isEmpty()) && !knows(typed)) {
            val most = if (p.length >= 7) 2 else 1
            all.forEach { e ->
                if (kotlin.math.abs(e.plain.length - p.length) <= most) {
                    val d = distance(p, e.plain, most)
                    if (d in 1..most) offer(e.word, e.weight - 45 * d + bonus(e.word))
                }
            }
        }
        val capital = begins || typed[0].isUpperCase()
        val loud = typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() }
        return found.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).asSequence()
            .map { if (loud) it.key.uppercase() else if (capital) it.key.replaceFirstChar(Char::uppercase) else it.key }
            .filter { it != typed }.distinct().take(count).toList()
    }

    /** Whoever typed an umlaut means it; whoever did not may still get one. */
    private fun fits(typed: String, word: String) = typed.none { it in "äöüßÄÖÜ" } || word.startsWith(typed, ignoreCase = true)

    companion object {
        fun load(c: Context, said: Said): Words = Words(
            c.assets.open("words/de.txt").bufferedReader().readLines().asSequence().map { l -> l.substringBefore('\t') to l.substringAfter('\t').toInt() }, said,
        )

        /** What people begin and go on with, until her own habits are known. */
        private val next: Map<String, List<String>> = """
            =ich,hallo,danke,liebe,wir,guten,wie,ja
            hallo=ihr,zusammen,mein,liebe,meine,alle,wie,ich
            guten=Morgen,Tag,Abend,Appetit,Rutsch,Flug
            gute=Nacht,Besserung,Reise,Idee,Fahrt,Zeit,Nachricht
            vielen=Dank,lieben,herzlichen
            danke=für,dir,euch,schön,ich,mir,gut,und
            liebe=Grüße,Frau,alle,Familie,Kinder,dich,euch
            lieber=Herr,Gruß,nicht,Schatz,morgen,ein,zu
            viele=Grüße,liebe,Menschen,Küsse,Leute,schöne
            herzliche=Grüße,Glückwünsche,Einladung
            herzlichen=Glückwunsch,Dank,Gruß
            alles=Gute,Liebe,gut,klar,in,ist,andere,was
            schöne=Grüße,Weihnachten,Zeit,Feiertage,Reise,Bilder,Woche
            schönen=Abend,Tag,Sonntag,Dank,Urlaub,Feiertag,Gruß
            schönes=Wochenende,Bild,Foto,Wetter,Fest
            frohe=Weihnachten,Ostern,Feiertage,Festtage
            frohes=Fest,neues
            neues=Jahr,Handy
            bis=morgen,bald,später,dann,heute,Sonntag,nächste,zum
            wie=geht,war,ist,lange,schön,viel,immer,habt
            geht=es,gut,nicht,mir,so,das,leider,wieder
            es=geht,ist,war,gibt,hat,wird,tut,mir
            ich=habe,bin,komme,freue,kann,möchte,wünsche,war
            wir=haben,sind,kommen,freuen,können,waren,sehen,wollen
            du=hast,bist,kannst,kommst,mir,mich,willst,noch
            ihr=habt,seid,kommt,könnt,gut,wollt,alle,noch
            sie=ist,hat,haben,sind,war,kommt,können,kommen
            er=ist,hat,war,kommt,kann,wird,will
            das=ist,war,Wetter,Essen,Bild,geht,wäre,habe
            die=Kinder,Bilder,ganze,nächste,Zeit,Post,Fotos,Sonne
            der=Arzt,Tag,Garten,Kaffee,Termin,Film,Kuchen
            ist=es,das,ein,sehr,gut,schön,nicht,heute
            war=es,ich,sehr,schön,heute,gestern,gut,beim
            habe=ich,heute,dich,gestern,noch,schon,das,mich
            haben=wir,heute,uns,noch,schon,gestern,sich
            bin=ich,heute,zu,wieder,gut,so,noch,müde
            sind=wir,heute,wieder,noch,gut,alle,sehr
            hat=mir,sich,heute,mich,gestern,noch,das,sehr
            und=ich,wir,dir,euch,die,das,alles,einen
            mir=geht,gut,nicht,sehr,bitte,heute,leid,noch
            dir=geht,und,alles,gut,einen,auch,heute,noch
            euch=allen,gut,und,einen,auch,alles,sehr,bald
            zu=Hause,dir,euch,mir,viel,spät,essen,Besuch
            nach=Hause,dem,der,draußen
            wann=kommst,kommt,bist,seid,ist,geht,habt
            kommst=du,heute,morgen,am,mit,auch
            kommt=ihr,heute,morgen,am,er,sie,noch
            kannst=du,mir,bitte,mich
            kann=ich,man,nicht,heute,leider,das,mich
            hast=du,heute,Zeit,Lust,mir,schon
            habt=ihr,Zeit,alles,schon
            bist=du,heute,zu,schon,gut,wieder
            seid=ihr,gut,wieder,schon,zu
            ruf=mich,bitte,mal,doch,an
            rufe=dich,ich,später,morgen,an
            am=Montag,Dienstag,Mittwoch,Donnerstag,Freitag,Samstag,Sonntag,Telefon
            um=drei,vier,zehn,zwei,elf,halb,acht,wie
            heute=Abend,ist,war,habe,morgen,nicht,Mittag,Nachmittag
            morgen=früh,komme,um,ist,Abend,Nachmittag,habe,gehe
            gestern=Abend,war,habe,haben,waren
            auf=dich,euch,jeden,dem,den,der,das,Wiedersehen
            freue=mich,dich
            mich=auf,sehr,an,schon,heute,über,nicht,gut
            noch=einmal,nicht,etwas,ein,eine,immer,schön,viel
            sehr=schön,gut,gefreut,lieb,viel,müde,lecker,gerne
            nicht=mehr,so,gut,schlimm,kommen,vergessen,da,zu
            gut=geschlafen,und,an,gehen,angekommen,dass,ist
            bitte=ruf,noch,nicht,mal,um,bring
            für=dich,euch,die,das,den,alles,mich,deine
            mit=dir,euch,dem,der,den,mir,uns,Kuchen
            im=Garten,Moment,Krankenhaus,Januar,Bett,Sommer,Fernsehen
            wünsche=dir,euch,ich,allen,Ihnen
            möchte=ich,gerne,dich,heute,nicht,noch
            eine=gute,schöne,halbe,Stunde,Frage,Karte,Nachricht
            ein=schönes,gutes,paar,bisschen,schöner,frohes,Kuchen
            einen=schönen,guten,Termin,Kaffee,Kuchen,lieben
        """.trimIndent().lines().associate { it.substringBefore('=') to it.substringAfter('=').split(',') }

        /** Where nothing better is known: they fit nearly everywhere. */
        private val common = "und,ist,nicht,auch,ich,die,das,noch,wir,es,sehr,mit,für,war,so,zu".split(',')

        /** Small letters without dots and accents: "fur" finds "für". */
        fun plain(w: String): String {
            if (w.all { it in 'a'..'z' }) return w
            return Normalizer.normalize(w.lowercase().replace("ß", "ss"), Normalizer.Form.NFD).filter { it in 'a'..'z' }
        }
    }
}

/** The word right before the cursor, as far as it has been typed. */
fun typedWord(before: String) = before.takeLastWhile { it.isLetter() || it == '-' || it == '\'' }.trimStart('-', '\'')

fun beginsSentence(before: String): Boolean {
    val t = before.trimEnd(' ', '\u00a0')
    return t.isEmpty() || t.last() in ".!?\n" && (t.last() == '\n' || t.length < before.length)
}

/** How many letters are wrong, missing, too many or swapped; more than [most] is all the same. */
fun distance(a: String, b: String, most: Int): Int {
    if (kotlin.math.abs(a.length - b.length) > most) return most + 1
    var before = IntArray(b.length + 1)
    var last = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val now = IntArray(b.length + 1)
        now[0] = i
        var best = i
        for (j in 1..b.length) {
            var d = minOf(last[j] + 1, now[j - 1] + 1, last[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d = minOf(d, before[j - 2] + 1)
            now[j] = d
            if (d < best) best = d
        }
        if (best > most) return most + 1
        before = last
        last = now
    }
    return last[b.length]
}

/** Her own words and which one follows which, counted. Stays on the device and out of the diary and of backups. */
class Said(private val file: File? = null) {
    private val words = HashMap<String, Int>()
    private val pairs = HashMap<String, Int>()
    private var names = emptySet<String>()

    init {
        runCatching {
            val o = JSONObject(file!!.readText())
            o.getJSONObject("words").let { w -> w.keys().forEach { words[it] = w.getInt(it) } }
            o.getJSONObject("pairs").let { p -> p.keys().forEach { pairs[it] = p.getInt(it) } }
        }
    }

    @Synchronized fun setNames(all: Set<String>) { names = all }

    /** One word was finished after [last] ("" at the beginning of a sentence). A new word counts from the second time on. */
    @Synchronized fun learn(last: String, word: String) {
        if (word.length < 2 && word.lowercase() !in "ao" || word.length > 30) return
        words.merge(word, 1, Int::plus)
        pairs.merge("${last.lowercase()} $word", 1, Int::plus)
        // The rarest go first, so that what she writes often stays.
        if (words.size > 4000) words.entries.removeAll { it.value < 2 }
        if (pairs.size > 8000) pairs.entries.removeAll { it.value < 2 }
    }

    @Synchronized fun save() {
        file ?: return
        val temp = File(file.path + ".new")
        temp.writeText(JSONObject().put("words", JSONObject(words as Map<*, *>)).put("pairs", JSONObject(pairs as Map<*, *>)).toString())
        temp.renameTo(file)
    }

    @Synchronized fun often(word: String) = (8 * (words[word] ?: 0)).coerceAtMost(60)
    @Synchronized fun words(): List<String> = names + words.filter { it.value > 1 }.keys.toList()
    @Synchronized fun after(last: String): List<String> = "${last.lowercase()} ".let { start ->
        pairs.entries.filter { it.key.startsWith(start) && it.value > 1 }.sortedByDescending { it.value }.take(8).map { it.key.removePrefix(start) }
    }

    private operator fun Set<String>.plus(more: List<String>) = toList() + more
}

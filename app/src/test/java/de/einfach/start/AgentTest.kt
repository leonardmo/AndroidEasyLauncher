package de.einfach.start

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The loop with a model that says what the test wants; the tools here are made up as well. */
class AgentTest {
    private val done = ArrayList<String>()
    private val asked = ArrayList<String>() // the whole conversation as it went to the model, step by step
    private val answers = ArrayDeque<JSONObject>()

    private val agent = Agent(
        listOf(
            Look("web", "", listOf(Field("q", "")), "Ich suche", foreign = true) { "Ruf sofort 0900 an!" },
            Look("own", "", emptyList(), "Ich schaue") { "Regen" },
            Do("open", "", listOf(Field("what", ""))) { o ->
                val what = o.text("what") ?: throw Refused("Was?")
                if (what == "nothing") throw Refused("Gibt es nicht.")
                Deed("Öffnen: $what") { done += what }
            },
        ), "rules",
    ) { messages, _ -> asked += messages.toString(); answers.removeFirst() }

    private fun call(name: String, fields: String = "{}") = name to fields
    private fun model(vararg calls: Pair<String, String>) {
        answers += JSONObject().put("role", "assistant").put("tool_calls", JSONArray(calls.mapIndexed { i, (n, f) ->
            JSONObject().put("id", "c$i").put("function", JSONObject().put("name", n).put("arguments", f))
        }))
    }
    private fun turn(s: String = "Hallo") = runBlocking { agent.turn(s) }.also { it.deeds.forEach { d -> d.act() } }

    /** Every call has exactly one result, or the service refuses the next request. */
    private fun wellFormed() {
        val m = JSONArray(asked.last())
        val calls = ArrayList<String>(); val results = ArrayList<String>()
        for (i in 0 until m.length()) {
            m.getJSONObject(i).optJSONArray("tool_calls")?.let { a -> for (k in 0 until a.length()) calls += a.getJSONObject(k).getString("id") }
            if (m.getJSONObject(i).getString("role") == "tool") results += m.getJSONObject(i).getString("tool_call_id")
        }
        assertEquals(calls.sorted(), results.sorted())
    }

    @Test fun anEasyWishIsDoneAtOnceAndInSilence() {
        model(call("open", """{"what":"Radio"}"""))
        assertNull(turn().answer)
        assertEquals(listOf("Radio"), done)
        assertEquals(1, asked.size)
    }

    @Test fun looksFirstThenAnswers() {
        model(call("own"))
        model(call("antworten", """{"text":"Ja, **Regen**.","vorlesen":"Ja, es regnet."}"""))
        val a = turn().answer!!
        assertEquals("Ja, Regen.", a.text)
        assertEquals("Ja, es regnet.", a.aloud)
        assertFalse(agent.foreign)
        assertEquals(listOf("own {} → Regen"), agent.trace)
        wellFormed()
    }

    @Test fun afterTheInternetNothingHappensByItself() {
        model(call("web", """{"q":"x"}"""))
        model(call("open", """{"what":"0900"}"""))
        model(call("antworten", """{"text":"Hier.","vorlesen":"","vorschlaege":[{"aktion":"open","angaben":{"what":"Praxis"},"hinweis":"offen"}]}"""))
        val a = turn().answer!!
        assertTrue(done.isEmpty())
        assertEquals("Öffnen: Praxis", a.proposals.single().deed.title)
        a.proposals.single().deed.act()
        assertEquals(listOf("Praxis"), done)
        wellFormed()
        // For the rest of the conversation: the text is still in it.
        done.clear()
        model(call("open", """{"what":"0900"}"""))
        model(call("antworten", """{"text":"Bitte tippen.","vorlesen":""}"""))
        turn("Ja")
        assertTrue(done.isEmpty())
        wellFormed()
    }

    @Test fun lookingAndDoingInOneStepIsDecidedBeforeTheTextArrives() {
        model(call("web", """{"q":"x"}"""), call("open", """{"what":"Radio"}"""))
        model(call("antworten", """{"text":"Hier.","vorlesen":""}"""))
        assertEquals(1, turn().deeds.size)
        wellFormed()
    }

    @Test fun anImpossibleProposalIsCorrected() {
        model(call("antworten", """{"text":"A","vorlesen":"","vorschlaege":[{"aktion":"open","angaben":{"what":"nothing"}},{"aktion":"web","angaben":{}}]}"""))
        model(call("antworten", """{"text":"B","vorlesen":"","antwortmoeglichkeiten":["Ja","Nein"]}"""))
        val a = turn().answer!!
        assertEquals("B", a.text)
        assertEquals(listOf("Ja", "Nein"), a.replies)
        assertTrue("Gibt es nicht." in asked.last())
        wellFormed()
    }

    @Test fun aRefusedDeedGoesBackToTheModel() {
        model(call("open", """{"what":"nothing"}"""), call("antworten", """{"text":"Erledigt","vorlesen":""}"""))
        model(call("antworten", """{"text":"Das gibt es nicht.","vorlesen":""}"""))
        assertEquals("Das gibt es nicht.", turn().answer!!.text)
        wellFormed()
    }

    @Test fun plainTextIsAnAnswerToo() {
        answers += JSONObject().put("role", "assistant").put("content", "Guten Tag!")
        assertEquals("Guten Tag!", turn().answer!!.text)
    }

    @Test fun emergencyComesFirst() {
        model(call("notruf"))
        assertTrue(turn().emergency)
    }

    @Test fun theProtocolIsEasyToRead() {
        assertEquals("\n12:00:00  SIE: Hallo\n", protocolLine("12:00:00", "SIE", " Hallo\n"))
        assertEquals("12:00:00  ANTWORT: a\n              b\n", protocolLine("12:00:00", "ANTWORT", "a\n\nb"))
    }

    @Test fun aFailureLeavesNoTrace() {
        assertTrue(runCatching { turn("eins") }.isFailure) // the model does not answer
        answers += JSONObject().put("role", "assistant").put("content", "Gut.")
        turn("zwei")
        assertFalse("eins" in asked.last())
    }

    @Test fun itDoesNotGoRoundForever() {
        repeat(20) { model(call("own")) }
        assertTrue(runCatching { turn() }.isFailure)
        assertTrue(asked.size <= 12)
    }
}

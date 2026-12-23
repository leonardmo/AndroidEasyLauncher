package de.einfach.start

import android.provider.CallLog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "+", "0", "⌫")

@Composable
fun DialScreen() {
    val context = LocalContext.current
    var number by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
            if (number.isEmpty()) FitText("Nummer?", 34, FontWeight.Normal, color = Soft) else FitText(Phone.pretty(number), 42)
        }
        keys.chunked(3).forEach { row ->
            Row(Modifier.widthIn(max = 700.dp).weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { key ->
                    Card(Modifier.weight(1f).fillMaxHeight(), onClick = {
                        if (key == "⌫") number = number.dropLast(1) else if (number.length < 20) number += key
                    }) { if (key == "⌫") Icon(painterResource(R.drawable.ic_erase), "Löschen", Modifier.size(44.dp), tint = Ink) else FitText(key, 46) }
                }
            }
        }
        BigButton(
            "Anrufen", Modifier.widthIn(max = 700.dp).fillMaxWidth().weight(1f), R.drawable.ic_call, Green, number.length > 1, size = 34,
        ) { Phone.call(context, number) }
    }
}

@Composable
fun RecentScreen() {
    val context = LocalContext.current
    val calls by produceState<List<RecentCall>?>(null, Device.visits, Phone.inCall) {
        value = withContext(Dispatchers.IO) { Phone.recent(context) }
    }
    Column {
        Title("Zuletzt")
        val list = calls ?: return@Column
        if (list.isEmpty()) return@Column Info("Noch keine Anrufe.")
        PagedGrid(list, 2, 4, 1, 4) { call, m ->
            val missed = call.type == CallLog.Calls.MISSED_TYPE
            Card(m, if (missed) Red else null, onClick = { Nav.go(Screen.OnePerson(call.person)) }) {
                Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    FitText(call.person.name, 26)
                    // The arrows of every old mobile phone: out, in, missed.
                    val (arrow, what) = when (call.type) {
                        CallLog.Calls.OUTGOING_TYPE -> R.drawable.ic_out to "von Ihnen angerufen"
                        CallLog.Calls.MISSED_TYPE -> R.drawable.ic_missed to "verpasst"
                        CallLog.Calls.REJECTED_TYPE -> R.drawable.ic_missed to "abgelehnt"
                        else -> R.drawable.ic_in to "hat angerufen"
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(arrow), what, Modifier.size(30.dp), tint = if (missed) Red else Green)
                        Text(ago(call.time), color = if (missed) deep(Red) else Soft, fontSize = 20.sp)
                    }
                }
            }
        }
    }
}

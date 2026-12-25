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
    val names = Config.now.callPeople
    val people by produceState<Contacts?>(null, Device.visits, names) { value = withContext(Dispatchers.IO) { People.callable(context, names) } }
    val call = @Composable { m: Modifier -> BigButton("Anrufen", m, R.drawable.ic_call, Green, number.length > 1, size = 34) { Phone.call(context, number) } }
    val keypad = @Composable { Column(Modifier.fillMaxSize(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
            if (number.isEmpty()) FitText("Nummer?", 34, FontWeight.Normal, color = Soft) else FitText(Phone.pretty(number), 42)
        }
        // Who that is, as soon as it can be told. The room is always kept, so that no key moves under her finger.
        Row(Modifier.widthIn(max = 1000.dp).fillMaxWidth().height(60.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            val found = people?.let { p -> (p.favourites + p.all).distinct() }.orEmpty().mapNotNull { p -> p.dialled(number)?.let { p.copy(number = it) } }
            found.take(if (narrow()) 2 else 3).forEach { p ->
                Card(Modifier.weight(1f, fill = false).widthIn(min = 160.dp).fillMaxHeight(), onClick = { Nav.go(Screen.OnePerson(p)) }) {
                    FitText(p.name, if (narrow()) 22 else 28, modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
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
        if (!beside()) call(Modifier.widthIn(max = 700.dp).fillMaxWidth().weight(1f))
    } }
    if (beside()) Sided(listOf(call), content = keypad) else keypad()
}

package de.einfach.start

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.AccessNetworkConstants
import android.telephony.ServiceState
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Why nobody can be called and nobody gets through, in her words, and the page of Android's settings that helps. */
enum class NoCalls(val text: String, val settings: String) {
    Airplane("Flugmodus ist an", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
    NoSim("Keine SIM-Karte", Settings.ACTION_WIRELESS_SETTINGS),
    Locked("SIM-Karte gesperrt", Settings.ACTION_WIRELESS_SETTINGS),
    BrokenSim("SIM-Karte geht nicht", Settings.ACTION_WIRELESS_SETTINGS),
    NoNetwork("Kein Telefonnetz", Settings.ACTION_WIRELESS_SETTINGS),
}

/** [sims]: one state for every slot. [service]: state of the network, null while unknown. [wifi]: calls go over Wi-Fi. */
fun noCalls(airplane: Boolean, sims: List<Int>, service: Int?, wifi: Boolean): NoCalls? = when {
    wifi -> null
    airplane -> NoCalls.Airplane
    TelephonyManager.SIM_STATE_READY in sims -> if (service == null || service == ServiceState.STATE_IN_SERVICE) null else NoCalls.NoNetwork
    sims.any { it == TelephonyManager.SIM_STATE_PIN_REQUIRED || it == TelephonyManager.SIM_STATE_PUK_REQUIRED || it == TelephonyManager.SIM_STATE_NETWORK_LOCKED } -> NoCalls.Locked
    sims.any { it == TelephonyManager.SIM_STATE_CARD_IO_ERROR || it == TelephonyManager.SIM_STATE_PERM_DISABLED || it == TelephonyManager.SIM_STATE_CARD_RESTRICTED } -> NoCalls.BrokenSim
    sims.isNotEmpty() && sims.all { it == TelephonyManager.SIM_STATE_ABSENT } -> NoCalls.NoSim
    else -> null // still starting
}

/** Whether the phone can telephone at all. "Kein Internet" says nothing about that. */
@SuppressLint("StaticFieldLeak") // only ever holds the application context
object Signal {
    var problem by mutableStateOf<NoCalls?>(null); private set

    private val main = Handler(Looper.getMainLooper())
    private lateinit var app: Context
    private var service: Int? = null
    private var wifi = false
    private var coming: NoCalls? = null
    private val show = Runnable { problem = coming }

    private class Listener : TelephonyCallback(), TelephonyCallback.ServiceStateListener {
        override fun onServiceStateChanged(s: ServiceState) {
            service = s.state
            wifi = s.networkRegistrationInfoList.any {
                it.transportType == AccessNetworkConstants.TRANSPORT_TYPE_WLAN && it.accessNetworkTechnology == TelephonyManager.NETWORK_TYPE_IWLAN
            }
            look()
        }
    }
    private var listener: Listener? = null

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // only needed from targetSdk 34 on
    fun init(c: Context) {
        app = c.applicationContext
        if (!Phone.cellular(app)) return
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                // The listener belongs to the SIM card that was there when it began.
                if (i.action == "android.intent.action.SIM_STATE_CHANGED") listen()
                look()
            }
        }, IntentFilter(Intent.ACTION_AIRPLANE_MODE_CHANGED).apply { addAction("android.intent.action.SIM_STATE_CHANGED") })
        listen()
        look()
    }

    private fun listen() {
        val t = app.getSystemService(TelephonyManager::class.java)
        listener?.let { old -> runCatching { t.unregisterTelephonyCallback(old) } }
        listener = Listener().also { new ->
            runCatching { t.registerTelephonyCallback(app.mainExecutor, new) }.onFailure { Diary.note("Telefonnetz", "NICHT LESBAR", it) }
        }
    }

    private fun look() {
        val t = app.getSystemService(TelephonyManager::class.java)
        val now = noCalls(
            Settings.Global.getInt(app.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0,
            (0 until t.activeModemCount).map(t::getSimState), service, wifi,
        )
        if (now == coming) return
        coming = now
        main.removeCallbacks(show)
        // A lift or changing from one mast to the next is no news.
        if (now == null || now == NoCalls.Airplane) show.run() else main.postDelayed(show, 15_000)
    }
}

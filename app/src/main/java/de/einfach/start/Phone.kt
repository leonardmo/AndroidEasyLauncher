package de.einfach.start

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract.PhoneLookup
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap

data class RecentCall(val person: Person, val type: Int, val time: Long)

/** Everybody once, with their latest call, newest first: whoever has two numbers or also calls over WhatsApp is still one person. */
fun oncePerPerson(calls: List<RecentCall>) = calls.sortedByDescending { it.time }.distinctBy { it.person.name }

/** Who is meant by the phone app's message about a missed call, [text]. Null if that is not clear, as when several people called. */
fun whoCalled(calls: List<RecentCall>, text: String): Person? {
    val missed = calls.filter { it.type == CallLog.Calls.MISSED_TYPE }
    val digits = text.filter { it.isDigit() }
    val named = missed.filter { c -> text.contains(c.person.name) || sameNumber(c.person.number.orEmpty()).trimStart('0').let { it.length > 4 && it in digits } }
    return named.ifEmpty { missed }.singleOrNull()?.person
}

/**
 * Ordinary telephone calls. The device's own phone app stays the default one and keeps doing the hard
 * parts (emergency calls, Bluetooth, two calls at once); this only dials, answers and hangs up.
 * A device without a SIM card calls over the landline instead, see [Landline]. Nobody else needs to know which it is.
 */
@SuppressLint("MissingPermission") // every use is checked with ready() or caught
object Phone {
    private const val KEY = "phone"
    val permissions = arrayOf(
        Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG,
        Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.CALL_PHONE,
    )

    private var busy by mutableStateOf(false)
    val inCall get() = busy || Landline.inCall || Video.inCall || Notices.talk != null

    private fun telecom(c: Context) = c.getSystemService(TelecomManager::class.java)

    fun init(context: Context) {
        busy = ready(context) && runCatching { telecom(context).isInCall }.getOrDefault(false)
    }

    /** Can telephone by itself, with a SIM card. */
    fun cellular(c: Context) = Config.now.telephone && c.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    /** Telephones over the landline instead. */
    fun landline(c: Context) = !cellular(c) && Landline.on()

    fun possible(c: Context) = cellular(c) || Landline.on()

    fun ready(c: Context) = cellular(c) &&
        permissions.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** Its incoming calls reach us directly, so its notification must not announce them a second time. */
    fun handles(c: Context, pkg: String) = ready(c) &&
        (pkg == telecom(c).defaultDialerPackage || pkg == "com.samsung.android.incallui" || pkg == "com.android.server.telecom")

    fun onState(context: Context, state: String?, number: String?) {
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                // Android reports each call twice, once without the number.
                if (number == null && Calls.phoneRinging) return
                Sound.loudRinger()
                val (name, photo) = who(context, number)
                Calls.phone(
                    context,
                    Ringing(KEY, name, "Telefon", photo, { answer(it) }, { decline(it) }),
                )
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                busy = true
                Calls.phone(context, null)
            }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                busy = false
                Calls.phone(context, null)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun answer(c: Context) = runCatching {
        telecom(c).acceptRingingCall()
        telecom(c).showInCallScreen(false)
    }.isSuccess

    /** Only the ringing call. During another one Android's "endCall" would end that instead, so then the phone app has to do it. */
    @Suppress("DEPRECATION")
    private fun decline(c: Context) = Notices.send(c, Notices.service?.declineCall()) ||
        !inCall && runCatching { telecom(c).endCall() }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun rings(c: Context) = runCatching { c.getSystemService(TelephonyManager::class.java).callState == TelephonyManager.CALL_STATE_RINGING }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun hangUp(c: Context) = if (Landline.inCall) Landline.hangUp() else if (Video.inCall) Video.hangUp() else if (!busy && Notices.talk != null) Notices.send(c, Notices.talk?.hangUp) else runCatching { telecom(c).endCall() }.getOrDefault(false)

    fun showCall(c: Context) { if (Calls.ours) Calls.show(c) else if (!busy && Notices.talk != null) Notices.send(c, Notices.talk?.show) else runCatching { telecom(c).showInCallScreen(false) } }

    fun call(c: Context, number: String): Boolean {
        val uri = Uri.fromParts("tel", number, null)
        val emergency = runCatching {
            c.getSystemService(TelephonyManager::class.java).isEmergencyNumber(number)
        }.getOrDefault(false) || number in setOf("110", "112")
        if (landline(c)) return if (emergency) Landline.emergency(number) else Landline.dial(number)
        // Android only lets the phone app itself call these, so hand over with the number filled in.
        if (emergency) return Apps.start(c, Intent(Intent.ACTION_DIAL, uri))
        return runCatching {
            telecom(c).placeCall(uri, Bundle().apply {
                if (Config.now.callsOnSpeaker) putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true)
            })
        }.isSuccess || Apps.start(c, Intent(Intent.ACTION_DIAL, uri))
    }

    fun pretty(number: String): String = PhoneNumberUtils.formatNumber(number, "DE") ?: number

    fun who(c: Context, number: String?) = runCatching {
        if (number.isNullOrBlank()) return@runCatching null
        c.contentResolver.query(
            Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
            arrayOf(PhoneLookup.DISPLAY_NAME, PhoneLookup.PHOTO_URI), null, null, null,
        )?.use { q ->
            if (!q.moveToFirst()) return@use null
            val photo = q.getString(1)?.let { uri ->
                c.contentResolver.openInputStream(Uri.parse(uri)).use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
            }
            q.getString(0) to photo
        }
    }.getOrNull() ?: ((if (number.isNullOrBlank()) "Unbekannte Nummer" else pretty(number)) to null)

    /** The people of the last calls, newest first. */
    fun recent(c: Context): List<RecentCall> = if (!cellular(c)) {
        val landline = Landline.recent().distinctBy { PhoneNumberUtils.normalizeNumber(it.first).takeLast(9) }.take(24)
            .map { (number, type, time) -> RecentCall(Person(-1, who(c, number).first, null, null, null, null, number), type, time) }
        oncePerPerson(landline + WhatsAppCalls.recent(c)).take(24)
    }
    else runCatching {
        c.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE),
            null, null, "${CallLog.Calls.DATE} DESC",
        )?.use { q ->
            val found = LinkedHashMap<String, RecentCall>()
            while (q.moveToNext() && found.size < 24) {
                val number = q.getString(0).orEmpty()
                if (number.isBlank()) continue
                found.getOrPut(PhoneNumberUtils.normalizeNumber(number).takeLast(9)) {
                    val name = who(c, number).first
                    RecentCall(Person(-1, name, null, null, null, null, number), q.getInt(2), q.getLong(3))
                }
            }
            oncePerPerson(found.values.toList())
        }
    }.getOrNull().orEmpty()
}

class PhoneReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        App.ready(context)
        // In an emergency Android's own phone app rings and shows the call.
        if (Safe.on || !Phone.ready(context)) return
        Phone.onState(
            context, intent.getStringExtra(TelephonyManager.EXTRA_STATE),
            intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER),
        )
    }
}

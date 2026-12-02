package com.dataagent

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** One "room": a permanent code shared by exactly two phones. You can have many rooms. */
class BridgeCfg {
    var id = UUID.randomUUID().toString()
    var label = "Room"
    var enabled = false
    var room = ""
    var role = 0            // 0 provider (places the call), 1 receiver (auto-answers)
    var peer = ""
    var method = 2          // 0 phone video, 1 phone voice, 2 app video call (skill)
    var src = 0; var period = 0; var resetDay = 1
    var limitMb = 1024L
    var announcePct = 80
    var offsetMin = 2
    var autoAnswer = true
    var callAt = 0L
    var announcedFor = 0L
    var acked = false
    var lastSend = 0L
    var paired = false
    var skillId = ""

    fun json(): JSONObject = JSONObject().put("id", id).put("label", label).put("enabled", enabled).put("room", room).put("role", role)
        .put("peer", peer).put("method", method).put("src", src).put("period", period).put("resetDay", resetDay)
        .put("limitMb", limitMb).put("announcePct", announcePct).put("offsetMin", offsetMin).put("autoAnswer", autoAnswer)
        .put("callAt", callAt).put("announcedFor", announcedFor).put("acked", acked).put("lastSend", lastSend)
        .put("paired", paired).put("skillId", skillId)

    companion object {
        fun from(o: JSONObject) = BridgeCfg().apply {
            if (o.optString("id").isNotEmpty()) id = o.optString("id")
            label = o.optString("label", "Room").ifBlank { "Room" }
            enabled = o.optBoolean("enabled"); room = o.optString("room"); role = o.optInt("role"); peer = o.optString("peer")
            method = o.optInt("method", 2); src = o.optInt("src"); period = o.optInt("period"); resetDay = o.optInt("resetDay", 1)
            limitMb = o.optLong("limitMb", 1024); announcePct = o.optInt("announcePct", 80); offsetMin = o.optInt("offsetMin", 2)
            autoAnswer = o.optBoolean("autoAnswer", true); callAt = o.optLong("callAt"); announcedFor = o.optLong("announcedFor")
            acked = o.optBoolean("acked"); lastSend = o.optLong("lastSend"); paired = o.optBoolean("paired"); skillId = o.optString("skillId")
        }
    }
}

class ChatMsg(val out: Boolean, val code: String, val ts: Long)

/**
 * Social Bridge. Phones talk with short alphanumeric codes over SMS (no internet):
 *      ACTION-TIME-SIGNATURE     e.g.  PL-N3K2F-8A41C0
 * ACTION: HI hello · HR hello-reply · PL plan-call · AK acknowledged · CX cancel
 * TIME  : minutes since 1970 in base-36 (the call time for PL/AK)
 * SIG   : 6 hex chars derived from the secret room code, so strangers can't fake it.
 */
object Bridge {
    private const val WINDOW_BEFORE = 2 * 60_000L
    private const val WINDOW_AFTER = 20 * 60_000L
    private val rx = Regex("^([A-Z]{2})-([0-9A-Z]{3,9})-([0-9A-F]{6})$")

    private fun p(c: Context) = c.applicationContext.getSharedPreferences("agent", Context.MODE_PRIVATE)

    // ---------------- storage ----------------
    @Synchronized fun rooms(c: Context): MutableList<BridgeCfg> {
        val out = mutableListOf<BridgeCfg>()
        try {
            val pr = p(c)
            if (!pr.contains("rooms") && pr.contains("bridge")) {         // migrate the old single room
                val o = JSONObject(pr.getString("bridge", "{}"))
                if (o.optString("room").isNotEmpty()) { val b = BridgeCfg.from(o); b.label = "Room 1"; out.add(b); saveRooms(c, out) }
                pr.edit().remove("bridge").apply(); return out
            }
            val a = JSONArray(pr.getString("rooms", "[]"))
            for (i in 0 until a.length()) out.add(BridgeCfg.from(a.getJSONObject(i)))
        } catch (e: Exception) { }
        return out
    }
    @Synchronized private fun saveRooms(c: Context, l: List<BridgeCfg>) {
        val a = JSONArray(); l.forEach { a.put(it.json()) }; p(c).edit().putString("rooms", a.toString()).apply()
    }
    fun get(c: Context, id: String?): BridgeCfg? = if (id == null) null else rooms(c).find { it.id == id }
    @Synchronized fun update(c: Context, id: String, create: Boolean = false, f: (BridgeCfg) -> Unit) {
        val l = rooms(c); var b = l.find { it.id == id }
        if (b == null) { if (!create) return; b = BridgeCfg(); b.id = id; l.add(b) }
        f(b); saveRooms(c, l)
    }
    @Synchronized fun delete(c: Context, id: String) { saveRooms(c, rooms(c).filter { it.id != id }); p(c).edit().remove("chat_$id").apply() }
    fun anyPeer(c: Context): String = rooms(c).firstOrNull { it.peer.isNotBlank() }?.peer ?: ""

    // ---------------- chat log ----------------
    @Synchronized fun chat(c: Context, id: String): List<ChatMsg> = try {
        val a = JSONArray(p(c).getString("chat_$id", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); ChatMsg(o.optBoolean("o"), o.optString("c"), o.optLong("t")) }
    } catch (e: Exception) { emptyList() }

    @Synchronized private fun addChat(c: Context, id: String, out: Boolean, code: String) {
        try {
            val a = JSONArray(p(c).getString("chat_$id", "[]"))
            a.put(JSONObject().put("o", out).put("c", code).put("t", System.currentTimeMillis()))
            val n = JSONArray(); for (i in maxOf(0, a.length() - 100) until a.length()) n.put(a.get(i))
            p(c).edit().putString("chat_$id", n.toString()).apply()
        } catch (e: Exception) { }
    }

    // ---------------- codes ----------------
    fun newCode(): String {
        val a = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"; val r = SecureRandom()
        return (1..8).map { a[r.nextInt(a.length)] }.joinToString("")
    }
    private fun b36(n: Long) = java.lang.Long.toString(n, 36).uppercase()
    private fun sig(room: String, act: String, t: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest("$room|$act|$t".toByteArray())
        return d.take(3).joinToString("") { "%02X".format(it) }
    }
    fun makeCode(room: String, act: String, timeMs: Long): String { val t = b36(timeMs / 60000); return "$act-$t-${sig(room, act, t)}" }

    fun describe(code: String): String {
        val m = rx.matchEntire(code) ?: return "Unknown message"
        val t = try { m.groupValues[2].toLong(36) * 60000 } catch (e: Exception) { 0L }
        return when (m.groupValues[1]) {
            "HI" -> "Hello – pairing request"
            "HR" -> "Hello back – connected"
            "PL" -> "Call planned for ${fmt(t)}"
            "AK" -> "Plan confirmed for ${fmt(t)}"
            "CX" -> "Plan cancelled"
            else -> "Message"
        }
    }

    fun fmt(t: Long): String = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(t))
    private fun digits(s: String) = s.filter { it.isDigit() }
    private fun same(a: String, b: String): Boolean { val x = digits(a); val y = digits(b); return x.length >= 6 && y.length >= 6 && x.takeLast(9) == y.takeLast(9) }

    // ---------------- messaging ----------------
    @Suppress("DEPRECATION")
    fun send(c: Context, roomId: String, act: String, timeMs: Long = System.currentTimeMillis()) {
        val b = get(c, roomId) ?: return
        if (b.peer.isBlank() || b.room.isBlank()) return
        if (c.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) { Store.log(c, "Bridge: SMS permission missing"); return }
        try {
            val code = makeCode(b.room, act, timeMs)
            val sm = if (Build.VERSION.SDK_INT >= 31) c.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
            sm.sendTextMessage(b.peer, null, code, null, null)
            addChat(c, roomId, true, code)
            update(c, roomId) { it.lastSend = System.currentTimeMillis() }
        } catch (e: Exception) { Store.log(c, "Bridge: SMS failed (${e.message})") }
    }

    fun onSms(c: Context, from: String, body: String) {
        val m = rx.matchEntire(body.trim().uppercase()) ?: return
        val act = m.groupValues[1]; val t = m.groupValues[2]; val sg = m.groupValues[3]
        val now = System.currentTimeMillis()
        val tMs = try { t.toLong(36) * 60000 } catch (e: Exception) { return }
        for (b in rooms(c)) {
            if (!b.enabled || b.room.isBlank() || !same(from, b.peer) || sig(b.room, act, t) != sg) continue
            addChat(c, b.id, false, m.value)
            when (act) {
                "HI" -> { update(c, b.id) { it.paired = true }; Store.log(c, "Bridge[${b.label}]: peer connected"); send(c, b.id, "HR") }
                "HR" -> { update(c, b.id) { it.paired = true }; Store.log(c, "Bridge[${b.label}]: peer connected") }
                "PL" -> if (b.role == 1 && tMs > now - WINDOW_AFTER) {
                    update(c, b.id) { it.callAt = tMs; it.acked = true; it.paired = true }
                    send(c, b.id, "AK", tMs)
                    Store.log(c, "Bridge[${b.label}]: call expected at ${fmt(tMs)}")
                    Notif.post(c, "${b.label}: call expected at ${fmt(tMs)} — auto-answer armed")
                }
                "AK" -> if (b.role == 0) { update(c, b.id) { it.acked = true; it.paired = true }; Store.log(c, "Bridge[${b.label}]: plan confirmed") }
                "CX" -> { update(c, b.id) { it.callAt = 0L }; Store.log(c, "Bridge[${b.label}]: plan cancelled by peer") }
            }
            return
        }
    }

    // ---------------- provider logic (called from Engine.check) ----------------
    fun tick(c: Context): Double {
        var pressure = 0.0
        val now = System.currentTimeMillis()
        for (r in rooms(c)) {
            if (!r.enabled || r.room.isBlank()) continue
            if (r.role == 1) { if (r.callAt > 0 && now > r.callAt + WINDOW_AFTER) update(c, r.id) { it.callAt = 0L }; continue }

            val start = Sensors.periodStart(r.period, r.resetDay)
            val used = Sensors.usedBytes(c, r.src, start)
            val ratio = used.toDouble() / (r.limitMb * 1048576L)
            pressure = maxOf(pressure, ratio)

            if (r.announcedFor != start && r.callAt == 0L && ratio >= r.announcePct / 100.0) {
                val at = Sensors.nextReset(r.period, r.resetDay) + r.offsetMin * 60_000L
                update(c, r.id) { it.callAt = at; it.announcedFor = start; it.acked = false }
                send(c, r.id, "PL", at)
                Store.log(c, "Bridge[${r.label}]: usage ${(ratio * 100).toInt()}% -> call planned ${fmt(at)}")
            }
            val cur = get(c, r.id) ?: continue
            if (cur.callAt > now && !cur.acked && now - cur.lastSend > 30 * 60_000L) send(c, cur.id, "PL", cur.callAt)
            if (cur.callAt in 1..now) {
                update(c, r.id) { it.callAt = 0L }
                if (now - cur.callAt < WINDOW_AFTER) startCall(c, cur)
            }
        }
        scheduleNext(c)
        return pressure
    }

    /** One precise alarm for the earliest upcoming planned call. Re-armed on every tick (so it survives reboot). */
    fun scheduleNext(c: Context) {
        val now = System.currentTimeMillis()
        val at = rooms(c).filter { it.enabled && it.role == 0 && it.callAt > now }.minOfOrNull { it.callAt } ?: return
        val pi = PendingIntent.getBroadcast(c, 8, Intent(c, BridgeAlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    fun startCall(c: Context, b: BridgeCfg) {
        Store.log(c, "Bridge[${b.label}]: calling peer")
        when (b.method) {
            0, 1 -> {
                if (c.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) { Store.log(c, "Bridge: CALL_PHONE permission missing"); return }
                try {
                    val ex = Bundle()
                    if (b.method == 0) ex.putInt(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, VideoProfile.STATE_BIDIRECTIONAL)
                    (c.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).placeCall(Uri.fromParts("tel", b.peer, null), ex)
                } catch (e: Exception) { Store.log(c, "Bridge: call failed (${e.message})") }
            }
            else -> if (b.skillId.isNotBlank()) Runner.run(c, "Bridge app call", listOf(Step("CALL_SKILL", b.skillId + "|" + b.id)))
                    else Store.log(c, "Bridge[${b.label}]: choose an app skill for this room")
        }
    }

    // ---------------- receiver logic ----------------
    fun armedRoom(c: Context): BridgeCfg? {
        val now = System.currentTimeMillis()
        return rooms(c).firstOrNull { it.enabled && it.role == 1 && it.autoAnswer && it.callAt > 0 && now >= it.callAt - WINDOW_BEFORE && now <= it.callAt + WINDOW_AFTER }
    }
    fun answered(c: Context, id: String) { update(c, id) { it.callAt = 0L }; Store.log(c, "Bridge: call auto-answered") }

    fun listenerOn(c: Context): Boolean =
        (android.provider.Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: "").contains(c.packageName)
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(i) ?: return
        val from = msgs.firstOrNull()?.originatingAddress ?: return
        Bridge.onSms(c.applicationContext, from, msgs.joinToString("") { it.messageBody ?: "" })
    }
}

class BridgeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val ctx = c.applicationContext; val pending = goAsync()
        Thread { try { if (Store.master(ctx)) Bridge.tick(ctx) } finally { pending.finish() } }.start()
    }
}

/** Cellular incoming call: auto-answer only inside the armed window of a room that uses phone calls. */
class PhoneStateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.getStringExtra(TelephonyManager.EXTRA_STATE) != TelephonyManager.EXTRA_STATE_RINGING) return
        val ctx = c.applicationContext
        val room = Bridge.armedRoom(ctx) ?: return
        if (room.skillId.isNotBlank() || Build.VERSION.SDK_INT < 26) return          // app-call rooms are handled by the notification listener
        if (ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) return
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            try { (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).acceptRingingCall(); Bridge.answered(ctx, room.id) } catch (e: Exception) { }
            pending.finish()
        }, 1500)
    }
}

/** App calls (WhatsApp, Instagram…): presses the notification's "Answer" button after checking app, caller name and photo. */
class CallNotifListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            if (sbn.packageName == packageName) return
            val room = Bridge.armedRoom(this) ?: return
            val n = sbn.notification
            if (n.category != Notification.CATEGORY_CALL) return
            if (!callerLooksRight(sbn, room.skillId)) return
            for (a in n.actions ?: return) {
                val t = a.title?.toString()?.lowercase() ?: continue
                if (t.contains("answer") || t.contains("accept") || t.contains("pick up")) {
                    a.actionIntent.send(); Bridge.answered(this, room.id); return
                }
            }
        } catch (e: Exception) { }
    }

    private fun callerLooksRight(sbn: StatusBarNotification, skillId: String): Boolean {
        val sk = if (skillId.isNotBlank()) SkillStore.get(this, skillId) else null
        if (sk == null) return true
        if (sbn.packageName != sk.pkg) return false
        val n = sbn.notification
        if (sk.contact.isNotBlank()) {
            val txt = ((n.extras.getCharSequence(Notification.EXTRA_TITLE) ?: "").toString() + " " +
                (n.extras.getCharSequence(Notification.EXTRA_TEXT) ?: "")).lowercase()
            if (!txt.contains(sk.contact.lowercase())) return false
        }
        val refs = sk.tpl["CONTACT"]
        if (!refs.isNullOrEmpty()) {
            val d = try { n.getLargeIcon()?.loadDrawable(this) } catch (e: Exception) { null }
            if (d != null) {
                val w = maxOf(d.intrinsicWidth, 48); val h = maxOf(d.intrinsicHeight, 48)
                val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, w, h); d.draw(android.graphics.Canvas(bmp))
                if (!refs.any { t -> SkillStore.load(this, sk, t)?.let { Vision.similar(bmp, it) >= 0.5f } == true }) return false
            }
        }
        return true
    }
}

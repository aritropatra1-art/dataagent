package com.dataagent

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView

/** Edit ONE room. */
class BridgeActivity : Activity() {
    private lateinit var cfg: BridgeCfg
    private lateinit var col: LinearLayout
    private lateinit var on: Switch
    private lateinit var label: EditText
    private lateinit var room: EditText
    private lateinit var peer: EditText
    private lateinit var limit: EditText
    private lateinit var resetDay: EditText
    private lateinit var ann: EditText
    private lateinit var offset: EditText
    private lateinit var auto: CheckBox
    private lateinit var provBox: LinearLayout
    private lateinit var recvBox: LinearLayout
    private lateinit var methodBox: LinearLayout
    private lateinit var permBox: LinearLayout
    private lateinit var skillBox: LinearLayout
    private lateinit var status: TextView
    private var skillId = ""
    private var role = 0; private var method = 2; private var src = 0; private var period = 0; private var gb = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.apply(this)
        cfg = Bridge.get(this, intent.getStringExtra("room")) ?: BridgeCfg().also { it.label = "Room ${Bridge.rooms(this).size + 1}" }
        skillId = cfg.skillId; role = cfg.role; method = cfg.method; src = cfg.src; period = cfg.period
        gb = cfg.limitMb >= 1024 && cfg.limitMb % 1024 == 0L
        build()
    }

    override fun onResume() { super.onResume(); if (::permBox.isInitialized) { renderPerms(); renderStatus(); renderSkills() } }

    override fun onConfigurationChanged(n: Configuration) {
        super.onConfigurationChanged(n)
        col.layoutParams.width = minOf(resources.displayMetrics.widthPixels, dp(640)); col.requestLayout()
    }

    private fun num(t: String, dec: Boolean = false) = EditText(this).apply {
        setText(t); setSingleLine(); setTextColor(C.TXT)
        inputType = InputType.TYPE_CLASS_NUMBER or (if (dec) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
    }

    private fun spin(items: List<String>, sel: Int, f: (Int) -> Unit) = Spinner(this).apply {
        adapter = ArrayAdapter(this@BridgeActivity, android.R.layout.simple_spinner_dropdown_item, items)
        setSelection(sel)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { f(pos) }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun lab(p: LinearLayout, t: String) = p.addView(tv(t, 12f, C.SUB))

    private fun build() {
        val s = ScrollView(this); s.setBackgroundColor(C.BG)
        col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL; col.setPadding(dp(14), dp(18), dp(14), dp(40))
        val fr = FrameLayout(this)
        fr.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), -2, Gravity.CENTER_HORIZONTAL))
        s.addView(fr); setContentView(s)

        col.addView(tv("Room", 22f, C.TXT, true))
        col.addView(tv("Two phones, one permanent room code. They exchange short coded messages (ACTION-TIME-SIGNATURE) by SMS — no internet.", 12f, C.SUB))
        col.addView(space(10))

        val c1 = card()
        val hr = row(); hr.addView(tv("Enable this room", 15f, C.TXT, true), w1())
        on = Switch(this); on.isChecked = cfg.enabled; hr.addView(on); c1.addView(hr)
        lab(c1, "Room name (just for you)")
        label = EditText(this).apply { setText(cfg.label); setSingleLine(); setTextColor(C.TXT) }; c1.addView(label)
        lab(c1, "Room code (same on both phones, keep it secret)")
        room = EditText(this).apply { setText(cfg.room); setSingleLine(); setTextColor(C.TXT); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS }
        c1.addView(room)
        val rr = row()
        rr.addView(btn("New code", C.GREY) { room.setText(Bridge.newCode()) }, gap())
        rr.addView(btn("Share code", C.GREY) {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "Data Agent room code: ${room.text}"), "Share room code"))
        })
        c1.addView(rr); c1.addView(space(6))
        lab(c1, "This phone is the")
        c1.addView(spin(listOf("Provider (places the call)", "Receiver (auto-answers)"), role) { role = it; vis() })
        lab(c1, "Other phone's number (with country code, e.g. +91…)")
        peer = EditText(this).apply { setText(cfg.peer); setSingleLine(); setTextColor(C.TXT); inputType = InputType.TYPE_CLASS_PHONE }
        c1.addView(peer)
        methodBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        lab(methodBox, "How to call")
        methodBox.addView(spin(listOf("Phone video call (carrier)", "Phone voice call", "App video call (WhatsApp / Instagram / Facebook / any)"), method) { method = it; vis() })
        c1.addView(methodBox)
        skillBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c1.addView(skillBox)
        col.addView(c1)

        provBox = card()
        provBox.addView(tv("Provider data window", 15f, C.TXT, true))
        lab(provBox, "Count which data"); provBox.addView(spin(Rule.srcN, src) { src = it })
        lab(provBox, "Per period"); provBox.addView(spin(Rule.periodN, period) { period = it })
        lab(provBox, "Monthly plan resets on day (1-28)"); resetDay = num(cfg.resetDay.toString()); provBox.addView(resetDay)
        lab(provBox, "Data limit")
        val lr = row()
        limit = num((if (gb) cfg.limitMb / 1024.0 else cfg.limitMb.toDouble()).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }, true)
        lr.addView(limit, w1()); lr.addView(spin(listOf("MB", "GB"), if (gb) 1 else 0) { gb = it == 1 }); provBox.addView(lr)
        lab(provBox, "Tell the receiver when usage reaches (%)"); ann = num(cfg.announcePct.toString()); provBox.addView(ann)
        lab(provBox, "Call this many minutes after the reset"); offset = num(cfg.offsetMin.toString()); provBox.addView(offset)
        col.addView(provBox)

        recvBox = card()
        recvBox.addView(tv("Receiver", 15f, C.TXT, true))
        auto = CheckBox(this).apply { text = "Auto-answer the call (only around the planned time)"; setTextColor(C.TXT); textSize = 13f; isChecked = cfg.autoAnswer }
        recvBox.addView(auto)
        recvBox.addView(tv("Needs Notification access (app calls) and Phone permission (normal calls).", 11f, C.SUB))
        col.addView(recvBox)

        permBox = card(); col.addView(permBox)
        status = tv("", 12f, C.SUB); val sc = card(); sc.addView(status); col.addView(sc)

        val br = row()
        br.addView(btn("Save & connect") { save() }, gap())
        br.addView(btn("Chat", C.GREY) { startActivity(Intent(this, ChatActivity::class.java).putExtra("room", cfg.id)) }, gap())
        br.addView(btn("Cancel plan", C.GREY) {
            Bridge.update(this, cfg.id) { it.callAt = 0L }; Bridge.send(this, cfg.id, "CX"); renderStatus(); toast("Plan cancelled")
        })
        col.addView(br)
        col.addView(space(8))
        col.addView(tv("SMS may cost per your plan. The agent's coded messages also appear in your SMS app. The code is signed with your room code, so strangers can't fake them. Keep the main Agent switch ON.", 11f, C.SUB))

        renderSkills(); vis(); renderPerms(); renderStatus()
    }

    private fun vis() {
        provBox.visibility = if (role == 0) View.VISIBLE else View.GONE
        methodBox.visibility = if (role == 0) View.VISIBLE else View.GONE
        recvBox.visibility = if (role == 1) View.VISIBLE else View.GONE
        skillBox.visibility = if ((role == 0 && method == 2) || role == 1) View.VISIBLE else View.GONE
    }

    private fun renderSkills() {
        skillBox.removeAllViews()
        val all = SkillStore.all(this)
        lab(skillBox, if (role == 0) "Call using this app" else "Expect the call from this app (checks app, caller name & photo)")
        val names = listOf("(none)") + all.map { it.name + if (it.contact.isNotBlank()) " – ${it.contact}" else "" }
        val sel = (all.indexOfFirst { it.id == skillId } + 1).coerceAtLeast(0)
        skillBox.addView(spin(names, sel) { skillId = if (it == 0) "" else all[it - 1].id })
        skillBox.addView(space(4))
        skillBox.addView(btn("Manage app skills / teach", C.GREY) { startActivity(Intent(this, SkillsActivity::class.java)) })
    }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun renderPerms() {
        permBox.removeAllViews()
        permBox.addView(tv("Permissions", 15f, C.TXT, true))
        fun pr(t: String, ok: Boolean, act: () -> Unit) {
            val r = row(); r.setPadding(0, dp(5), 0, dp(5)); r.addView(tv(t, 13f), w1())
            r.addView(if (ok) tv("✓", 20f, C.OK, true) else btn("Grant", C.ACC, act)); permBox.addView(r)
        }
        val sms = arrayOf(Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS)
        pr("SMS (talk to the other phone)", sms.all { has(it) }) { requestPermissions(sms, 11) }
        val ph = if (Build.VERSION.SDK_INT >= 26)
            arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE)
            else arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
        pr("Phone (place / answer calls)", ph.all { has(it) }) { requestPermissions(ph, 12) }
        pr("Notification access (answer app calls)", Bridge.listenerOn(this)) { go(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
    }

    private fun renderStatus() {
        val b = Bridge.get(this, cfg.id) ?: cfg
        val sb = StringBuilder()
        sb.append(if (!b.enabled) "Room is OFF" else "${b.label} • ${if (b.role == 0) "Provider" else "Receiver"} • " +
            if (b.paired) "peer connected ✓" else "waiting for peer…")
        if (b.callAt > 0) sb.append("\nNext call: ${Bridge.fmt(b.callAt)}${if (b.acked) " (confirmed)" else " (not confirmed yet)"}")
        else if (b.enabled) sb.append("\nNo call planned yet" + if (b.role == 0) " — announces at ${b.announcePct}% of the limit." else ".")
        status.text = sb.toString()
    }

    private fun save() {
        val code = room.text.toString().trim().uppercase().replace("|", "").replace("-", "")
        if (code.length < 4) { toast("Enter or generate a room code"); return }
        if (peer.text.toString().filter { it.isDigit() }.length < 6) { toast("Enter the other phone's number"); return }
        val v = limit.text.toString().toDoubleOrNull() ?: 1.0
        Bridge.update(this, cfg.id, true) {
            val changed = it.room != code || it.role != role
            it.label = label.text.toString().ifBlank { "Room" }
            it.enabled = on.isChecked; it.room = code; it.role = role; it.peer = peer.text.toString().trim(); it.method = method
            it.src = src; it.period = period; it.resetDay = (resetDay.text.toString().toIntOrNull() ?: 1).coerceIn(1, 28)
            it.limitMb = (v * (if (gb) 1024 else 1)).toLong().coerceAtLeast(1)
            it.announcePct = (ann.text.toString().toIntOrNull() ?: 80).coerceIn(1, 100)
            it.offsetMin = (offset.text.toString().toIntOrNull() ?: 2).coerceIn(0, 120)
            it.autoAnswer = auto.isChecked; it.skillId = skillId
            if (changed) { it.callAt = 0L; it.announcedFor = 0L; it.paired = false; it.acked = false }
        }
        cfg = Bridge.get(this, cfg.id) ?: cfg
        if (!Store.master(this)) toast("Turn the main Agent switch ON on the home screen")
        Scheduler.apply(this)
        if (on.isChecked) Bridge.send(this, cfg.id, "HI")
        renderStatus(); toast("Saved")
    }
}

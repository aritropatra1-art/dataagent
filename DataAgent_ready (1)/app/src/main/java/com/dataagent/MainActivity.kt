package com.dataagent

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private val ex = Executors.newSingleThreadExecutor()
    private var live: TextView? = null
    private var sv: ScrollView? = null
    private val tick = object : Runnable { override fun run() { refreshLive(); h.postDelayed(this, 3000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.apply(this)
        Scheduler.apply(this)
    }

    override fun onResume() { super.onResume(); build(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }

    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun build() {
        val keepY = sv?.scrollY ?: 0
        val s = ScrollView(this); s.setBackgroundColor(C.BG); sv = s
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(18), dp(14), dp(40))
        val fr = FrameLayout(this)
        // Phones: full width. Tablets/foldables: centred column, max 640dp.
        fr.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), -2, Gravity.CENTER_HORIZONTAL))
        s.addView(fr); setContentView(s); s.post { s.scrollTo(0, keepY) }

        // ---- header
        val head = row()
        head.addView(tv("Data Agent", 24f, C.TXT, true), w1())
        val m = Switch(this); m.isChecked = Store.master(this)
        m.setOnCheckedChangeListener { _, v ->
            Store.setMaster(this, v); Scheduler.apply(this)
            if (v && !Sensors.usageAccess(this)) toast("Grant Usage access below first")
        }
        head.addView(m); col.addView(head)
        col.addView(tv("Offline • local • no internet permission", 12f, C.SUB))
        col.addView(space(12))

        // ---- live
        val lc = card(); live = tv("Loading…", 13f, C.TXT); lc.addView(live); col.addView(lc)

        // ---- permissions
        val pc = card(); pc.addView(tv("Setup (one time)", 16f, C.TXT, true))
        perm(pc, "Usage access", "Reads data usage", Sensors.usageAccess(this)) { go(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        perm(pc, "Accessibility", "Tap, swipe, open apps, end calls", Sensors.accessibilityOn(this)) { go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        val phone = if (Build.VERSION.SDK_INT >= 26) arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE)
                    else arrayOf(Manifest.permission.READ_PHONE_STATE)
        perm(pc, "Phone", "Detect & end calls", phone.all { has(it) }) { requestPermissions(phone, 1) }
        if (Build.VERSION.SDK_INT >= 33)
            perm(pc, "Notifications", "Status + alerts", has(Manifest.permission.POST_NOTIFICATIONS)) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2) }
        perm(pc, "Display over apps", "Lets rules open apps from background", Settings.canDrawOverlays(this)) {
            go(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        perm(pc, "Unrestricted battery", "Stops the OS killing the agent", Sensors.batteryUnrestricted(this)) {
            go(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        col.addView(pc)

        // ---- engine
        val ec = card(); ec.addView(tv("Engine", 16f, C.TXT, true)); ec.addView(space(6))
        val mode = Store.mode(this)
        val mr = row()
        mr.addView(btn("Wake • check • sleep", if (mode == 0) C.ACC else C.GREY) { Store.setMode(this, 0); Scheduler.apply(this); build() }, gap())
        mr.addView(btn("Constant", if (mode == 1) C.ACC else C.GREY) { Store.setMode(this, 1); Scheduler.apply(this); build() })
        ec.addView(mr); ec.addView(space(6))
        ec.addView(tv(if (mode == 0) "CPU sleeps between checks (best for battery & heat). Adapts: checks faster as you near a limit."
                      else "Always-on watcher with adaptive speed. Battery rules react instantly.", 12f, C.SUB))
        ec.addView(space(8))
        ec.addView(btn(if (mode == 0) "Check every ${Store.wakeMin(this)} min  (edit)" else "Check every ${Store.liveSec(this)} sec  (edit)", C.GREY) {
            ask("Check interval", listOf(if (mode == 0) "Minutes (1-720)" else "Seconds (5-600)"),
                listOf((if (mode == 0) Store.wakeMin(this) else Store.liveSec(this)).toString()), listOf(true)) { v ->
                val n = v[0].toDoubleOrNull()?.toInt() ?: return@ask
                if (mode == 0) Store.setWakeMin(this, n.coerceIn(1, 720)) else Store.setLiveSec(this, n.coerceIn(5, 600))
                Scheduler.apply(this); build()
            }
        })
        col.addView(ec)

        // ---- bridge
        val rooms = Bridge.rooms(this)
        val bcard = card(); bcard.addView(tv("Social Bridge", 16f, C.TXT, true))
        val next = rooms.filter { it.callAt > 0 }.minOfOrNull { it.callAt }
        bcard.addView(tv(if (rooms.isEmpty()) "Pair two phones with a room code so one auto-calls the other after the data reset."
            else "${rooms.size} room(s) • ${rooms.count { it.paired }} connected" + (if (next != null) "\nNext call: ${Bridge.fmt(next)}" else ""), 12f, C.SUB))
        bcard.addView(space(8))
        val bb = row()
        bb.addView(btn("Rooms") { startActivity(Intent(this, RoomsActivity::class.java)) }, gap())
        bb.addView(btn("App call skills", C.GREY) { startActivity(Intent(this, SkillsActivity::class.java)) })
        bcard.addView(bb)
        col.addView(bcard)

        // ---- history + appearance
        val hc = card(); hc.addView(tv("Usage history", 16f, C.TXT, true))
        hc.addView(tv("Daily graph of mobile / Wi-Fi data for the last 7 or 30 days.", 12f, C.SUB)); hc.addView(space(8))
        hc.addView(btn("Open graph") { startActivity(Intent(this, HistoryActivity::class.java)) })
        col.addView(hc)

        val ac = card(); ac.addView(tv("Appearance", 16f, C.TXT, true)); ac.addView(space(6))
        val tm = Theme.mode(this); val ta = Theme.accent(this)
        val tr = row()
        listOf("Auto", "Dark", "Light").forEachIndexed { i, n ->
            tr.addView(btn(n, if (tm == i) C.ACC else C.GREY) { Theme.set(this, i, ta); recreate() }, gap())
        }
        ac.addView(tr); ac.addView(space(8))
        val cr = row()
        Theme.ACCENTS.forEachIndexed { i, (n, colr) ->
            cr.addView(btn(if (ta == i) "✓" else "  ", colr) { Theme.set(this, tm, i); recreate() }, gap())
        }
        ac.addView(cr); col.addView(ac)

        // ---- rules
        val rh = row(); rh.addView(tv("Rules", 18f, C.TXT, true), w1())
        rh.addView(btn("+ Rule") { startActivity(Intent(this, RuleActivity::class.java)) }); col.addView(rh)
        col.addView(space(8))
        val rules = Store.rules(this)
        if (rules.isEmpty()) col.addView(tv("No rules yet. Tap “+ Rule”. Example: Mobile data ≥ 2 GB daily → End call, Home.", 13f, C.SUB))
        for (r in rules) {
            val c = card()
            val top = row(); top.addView(tv(r.name, 16f, C.TXT, true), w1())
            val sw = Switch(this); sw.isChecked = r.on
            sw.setOnCheckedChangeListener { _, v -> Store.setOn(this, r.id, v) }
            top.addView(sw); c.addView(top)
            c.addView(tv(r.summary(packageManager), 12f, C.SUB)); c.addView(space(8))
            val br = row()
            br.addView(btn("Edit", C.GREY) { startActivity(Intent(this, RuleActivity::class.java).putExtra("id", r.id)) }, gap())
            br.addView(btn("Test now", C.GREY) { toast(if (Runner.run(this, "Test: ${r.name}", r.steps.toList())) "Running…" else "Busy") }, gap())
            br.addView(btn("Delete", C.BAD) {
                AlertDialog.Builder(this).setTitle("Delete “${r.name}”?")
                    .setPositiveButton("Delete") { _, _ -> Store.delete(this, r.id); build() }
                    .setNegativeButton("Cancel", null).show()
            })
            c.addView(br); col.addView(c)
        }

        // ---- log
        col.addView(space(6))
        val lh = row(); lh.addView(tv("Activity log", 16f, C.TXT, true), w1())
        lh.addView(btn("Clear", C.GREY) { Store.clearLog(this); build() }); col.addView(lh); col.addView(space(6))
        val lg = card()
        val logs = Store.logs(this).take(15)
        lg.addView(tv(if (logs.isEmpty()) "Nothing yet." else logs.joinToString("\n"), 11f, C.SUB))
        col.addView(lg)
        col.addView(tv("Tip: if rules don't fire after a while, set Battery to “Unrestricted” and lock the app in Recents.", 11f, C.SUB))
    }

    private fun perm(parent: LinearLayout, title: String, sub: String, ok: Boolean, act: () -> Unit) {
        val r = row(); r.setPadding(0, dp(6), 0, dp(6))
        val t = LinearLayout(this); t.orientation = LinearLayout.VERTICAL
        t.addView(tv(title, 14f)); t.addView(tv(sub, 11f, C.SUB))
        r.addView(t, w1())
        r.addView(if (ok) tv("✓", 20f, C.OK, true) else btn("Grant", C.ACC, act))
        parent.addView(r)
    }

    private fun refreshLive() {
        ex.execute {
            val c = this
            val sb = StringBuilder()
            try {
                val d = Sensors.usedBytes(c, 0, Sensors.periodStart(0, 1))
                val m = Sensors.usedBytes(c, 0, Sensors.periodStart(2, 1))
                val (lvl, chg) = Sensors.battery(c)
                sb.append("Mobile data   today ${Sensors.fmt(d)}  •  month ${Sensors.fmt(m)}\n")
                sb.append("Battery ${lvl}%${if (chg) " (charging)" else ""}   •   In call: ${if (Sensors.inCall(c)) "yes" else "no"}\n")
                sb.append("Front app: ${AgentAccessibility.fgPkg.ifEmpty { "—" }}   •   Agent: ${if (Store.master(c)) "ON" else "OFF"}")
            } catch (e: Exception) { sb.append("Waiting for permissions…") }
            runOnUiThread { live?.text = sb.toString() }
        }
    }
}

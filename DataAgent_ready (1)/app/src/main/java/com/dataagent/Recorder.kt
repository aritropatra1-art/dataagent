package com.dataagent

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray

/** "Record my taps": watch what the user does once, then turn it into rule steps. Labels are kept, passwords never. */
object Recorder {
    class Ev(val t: Long, val kind: String, val s: String, val x: Float, val y: Float, val pkg: String)

    @Volatile var on = false
    private val raw = mutableListOf<Ev>()
    private val h = Handler(Looper.getMainLooper())
    private var autoStop: Runnable? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("agent", Context.MODE_PRIVATE)

    fun start(c: Context, ruleId: String): Boolean {
        val acc = AgentAccessibility.inst ?: return false
        synchronized(raw) { raw.clear() }
        prefs(c).edit().putString("rec_rule", ruleId).apply()
        on = true; acc.setRecording(true)
        showRecording(c)
        autoStop = Runnable { stop(c.applicationContext) }; h.postDelayed(autoStop!!, 90_000)
        return true
    }

    fun add(e: Ev) { synchronized(raw) { raw.add(e) } }

    private fun launcherPkg(c: Context): String {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return c.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName ?: ""
    }

    fun stop(c: Context): Int {
        if (!on) return 0
        on = false; autoStop?.let { h.removeCallbacks(it) }
        AgentAccessibility.inst?.setRecording(false)
        val ctx = c.applicationContext
        val home = launcherPkg(ctx)
        val evs = synchronized(raw) { raw.toList() }
        val steps = mutableListOf<Step>()
        var lastT = 0L; var curPkg = ""; var lastScroll = 0L
        fun gap(t: Long) { if (lastT > 0 && t - lastT > 1200) steps.add(Step("WAIT", ms = (minOf(t - lastT, 6000L) / 500) * 500)); lastT = t }
        for (e in evs) {
            if (e.pkg == ctx.packageName || e.pkg == "com.android.systemui" || e.pkg == home) { if (e.kind == "WIN") curPkg = e.pkg; continue }
            when (e.kind) {
                "WIN" -> if (e.pkg != curPkg) { curPkg = e.pkg; gap(e.t); steps.add(Step("OPEN_APP", e.pkg)) }
                "CLICK" -> { gap(e.t)
                    if (e.s.isNotEmpty()) steps.add(Step("TAP_TEXT", if (e.s.length <= 40) "=" + e.s else e.s.take(30)))
                    else steps.add(Step("TAP", a = e.x.coerceIn(0f, 100f), b = e.y.coerceIn(0f, 100f))) }
                "SCROLL_UP", "SCROLL_DOWN" -> if (e.t - lastScroll > 700) { lastScroll = e.t; gap(e.t)
                    steps.add(if (e.kind == "SCROLL_UP") Step("SWIPE", a = 50f, b = 75f, c = 50f, d = 30f) else Step("SWIPE", a = 50f, b = 30f, c = 50f, d = 75f)) }
            }
        }
        val arr = JSONArray(); steps.forEach { arr.put(it.json()) }
        prefs(ctx).edit().putString("rec_steps", arr.toString()).apply()
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).cancel(4)
        val ruleId = prefs(ctx).getString("rec_rule", "") ?: ""
        Notif.postIntent(ctx, "Recorded ${steps.size} step(s). Tap to add them to your rule.",
            Intent(ctx, RuleActivity::class.java).putExtra("id", ruleId).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        return steps.size
    }

    /** Steps waiting to be added to a rule (consumed once). */
    fun takePending(c: Context): List<Step> {
        val p = prefs(c); val s = p.getString("rec_steps", null) ?: return emptyList()
        p.edit().remove("rec_steps").apply()
        return try { val a = JSONArray(s); (0 until a.length()).map { Step.from(a.getJSONObject(it)) } } catch (e: Exception) { emptyList() }
    }

    @Suppress("DEPRECATION")
    private fun showRecording(c: Context) {
        val ctx = c.applicationContext
        val pi = PendingIntent.getBroadcast(ctx, 5, Intent(ctx, RecordReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(ctx, "agent") else Notification.Builder(ctx)
        Notif.build(ctx, "x", false)   // makes sure the channel exists
        val n = b.setSmallIcon(R.drawable.ic_stat).setContentTitle("Recording your taps…")
            .setContentText("Do the steps now. Stops by itself after 90 s.").setOngoing(true)
            .addAction(R.drawable.ic_stat, "STOP", pi).build()
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).notify(4, n)
    }
}

class RecordReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Recorder.stop(c) }
}

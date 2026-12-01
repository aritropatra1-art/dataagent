package com.dataagent

import android.content.Context
import android.content.pm.PackageManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/** One action in a rule. Coordinates are PERCENT of screen so any screen size works. */
class Step(
    var type: String, var s: String = "",
    var a: Float = 0f, var b: Float = 0f, var c: Float = 0f, var d: Float = 0f,
    var ms: Long = 0L
) {
    fun json(): JSONObject = JSONObject().put("t", type).put("s", s)
        .put("a", a.toDouble()).put("b", b.toDouble()).put("c", c.toDouble()).put("d", d.toDouble()).put("ms", ms)

    fun label(pm: PackageManager?): String = when (type) {
        "END_CALL" -> "End call"
        "OPEN_APP" -> "Open " + appName(pm, s)
        "TAP" -> "Tap at (${a.toInt()}%, ${b.toInt()}%)"
        "TAP_TEXT" -> "Tap \"$s\""
        "SWIPE" -> "Swipe (${a.toInt()},${b.toInt()}) to (${c.toInt()},${d.toInt()})"
        "BACK" -> "Back button"
        "HOME" -> "Home button"
        "RECENTS" -> "Recent apps"
        "LOCK" -> "Lock screen"
        "SHADE" -> "Pull down notifications"
        "SETTINGS" -> "Open network settings"
        "WAIT" -> "Wait ${ms / 1000.0}s"
        "NOTIFY" -> "Notify: $s"
        else -> type
    }

    companion object {
        fun from(o: JSONObject) = Step(
            o.optString("t"), o.optString("s"),
            o.optDouble("a", 0.0).toFloat(), o.optDouble("b", 0.0).toFloat(),
            o.optDouble("c", 0.0).toFloat(), o.optDouble("d", 0.0).toFloat(), o.optLong("ms", 0L)
        )

        fun appName(pm: PackageManager?, pkg: String): String = try {
            pm!!.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
        } catch (e: Exception) { pkg }
    }
}

class Rule(
    var id: String = UUID.randomUUID().toString(),
    var name: String = "New rule",
    var on: Boolean = true,
    var mode: Int = 0,        // 0 data only, 1 battery only, 2 data OR battery, 3 data AND battery
    var src: Int = 0,         // 0 mobile, 1 wifi, 2 both
    var period: Int = 0,      // 0 daily, 1 weekly, 2 monthly
    var resetDay: Int = 1,    // billing day for monthly
    var limitMb: Long = 1024,
    var batt: Int = 20,       // trigger when battery <= this and not charging
    var cond: Int = 0,        // see condN
    var condPkg: String = "",
    var repeat: Boolean = false,
    var fired: Boolean = false,
    var lastRun: Long = 0L,
    val steps: MutableList<Step> = mutableListOf()
) {
    fun json(): JSONObject {
        val arr = JSONArray(); steps.forEach { arr.put(it.json()) }
        return JSONObject().put("id", id).put("name", name).put("on", on).put("mode", mode).put("src", src)
            .put("period", period).put("resetDay", resetDay).put("limitMb", limitMb).put("batt", batt)
            .put("cond", cond).put("condPkg", condPkg).put("repeat", repeat).put("fired", fired)
            .put("lastRun", lastRun).put("steps", arr)
    }

    fun summary(pm: PackageManager?): String {
        val d = "${srcN[src]} ≥ ${fmtMb(limitMb)} ${periodN[period].lowercase()}"
        val b = "battery ≤ $batt%"
        val t = when (mode) { 0 -> d; 1 -> b; 2 -> "$d OR $b"; else -> "$d AND $b" }
        val c = when (cond) {
            0 -> ""
            5 -> " • while ${Step.appName(pm, condPkg)} is open"
            else -> " • " + condN[cond].replaceFirst("Only ", "")
        }
        return "$t$c → ${steps.size} step(s)" + if (repeat) " • repeats" else ""
    }

    companion object {
        val modeN = listOf("Data usage only", "Battery only", "Data OR battery", "Data AND battery")
        val srcN = listOf("Mobile data", "Wi-Fi data", "Mobile + Wi-Fi")
        val periodN = listOf("Daily", "Weekly", "Monthly")
        val condN = listOf(
            "Always", "Only while in a call", "Only while NOT in a call",
            "Only when screen is off", "Only when screen is on", "Only while an app is in front"
        )

        fun fmtMb(mb: Long) = if (mb >= 1024) "%.1f GB".format(mb / 1024.0) else "$mb MB"

        fun from(o: JSONObject): Rule {
            val r = Rule(
                o.optString("id"), o.optString("name"), o.optBoolean("on", true), o.optInt("mode"),
                o.optInt("src"), o.optInt("period"), o.optInt("resetDay", 1), o.optLong("limitMb", 1024),
                o.optInt("batt", 20), o.optInt("cond"), o.optString("condPkg"), o.optBoolean("repeat"),
                o.optBoolean("fired"), o.optLong("lastRun")
            )
            val arr = o.optJSONArray("steps") ?: JSONArray()
            for (i in 0 until arr.length()) r.steps.add(Step.from(arr.getJSONObject(i)))
            return r
        }
    }
}

/** Tiny local storage. Everything stays on the phone. */
object Store {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("agent", Context.MODE_PRIVATE)

    @Synchronized fun rules(c: Context): MutableList<Rule> {
        val out = mutableListOf<Rule>()
        try {
            val arr = JSONArray(p(c).getString("rules", "[]"))
            for (i in 0 until arr.length()) out.add(Rule.from(arr.getJSONObject(i)))
        } catch (e: Exception) { }
        return out
    }

    @Synchronized fun save(c: Context, l: List<Rule>) {
        val arr = JSONArray(); l.forEach { arr.put(it.json()) }
        p(c).edit().putString("rules", arr.toString()).apply()
    }

    @Synchronized fun upsert(c: Context, r: Rule) {
        val l = rules(c); val i = l.indexOfFirst { it.id == r.id }
        if (i >= 0) l[i] = r else l.add(r)
        save(c, l)
    }

    @Synchronized fun delete(c: Context, id: String) = save(c, rules(c).filter { it.id != id })

    @Synchronized fun setOn(c: Context, id: String, on: Boolean) {
        val l = rules(c); l.find { it.id == id }?.let { it.on = on; it.fired = false; save(c, l) }
    }

    @Synchronized fun setState(c: Context, id: String, fired: Boolean, last: Long) {
        val l = rules(c); l.find { it.id == id }?.let { it.fired = fired; it.lastRun = last; save(c, l) }
    }

    fun master(c: Context) = p(c).getBoolean("master", false)
    fun setMaster(c: Context, v: Boolean) = p(c).edit().putBoolean("master", v).apply()
    fun mode(c: Context) = p(c).getInt("mode", 0)               // 0 wake-check-sleep, 1 constant
    fun setMode(c: Context, v: Int) = p(c).edit().putInt("mode", v).apply()
    fun wakeMin(c: Context) = p(c).getInt("wakeMin", 5)
    fun setWakeMin(c: Context, v: Int) = p(c).edit().putInt("wakeMin", v).apply()
    fun liveSec(c: Context) = p(c).getInt("liveSec", 15)
    fun setLiveSec(c: Context, v: Int) = p(c).edit().putInt("liveSec", v).apply()

    @Synchronized fun log(c: Context, msg: String) {
        try {
            val old = JSONArray(p(c).getString("log", "[]"))
            val n = JSONArray()
            n.put(SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault()).format(Date()) + "  " + msg)
            for (i in 0 until minOf(old.length(), 39)) n.put(old.getString(i))
            p(c).edit().putString("log", n.toString()).apply()
        } catch (e: Exception) { }
    }

    @Synchronized fun logs(c: Context): List<String> = try {
        val a = JSONArray(p(c).getString("log", "[]")); (0 until a.length()).map { a.getString(it) }
    } catch (e: Exception) { emptyList() }

    @Synchronized fun clearLog(c: Context) = p(c).edit().remove("log").apply()
}

package com.dataagent

import android.content.Context

/**
 * The brain. One call = one quick look at the sensors, evaluate every rule, run steps if needed.
 * Returns "pressure" 0..1+ (how close we are to any limit) so callers can sleep longer when far away.
 */
object Engine {

    fun check(c: Context): Double {
        val ctx = c.applicationContext
        if (!Store.master(ctx)) return 0.0
        var pressure = try { Bridge.tick(ctx) } catch (e: Exception) { 0.0 }
        val rules = Store.rules(ctx).filter { it.on }
        if (rules.isEmpty()) return pressure

        val (lvl, chg) = Sensors.battery(ctx)
        val cache = HashMap<String, Long>()

        for (r in rules) {
            var dataHit = false
            var batHit = false
            if (r.mode != 1) {
                val since = Sensors.periodStart(r.period, r.resetDay)
                val used = cache.getOrPut("${r.src}-$since") { Sensors.usedBytes(ctx, r.src, since) }
                val lim = r.limitMb * 1048576L
                dataHit = used >= lim
                pressure = maxOf(pressure, used.toDouble() / lim)
            }
            if (r.mode != 0) {
                batHit = lvl <= r.batt && !chg
                if (!chg && lvl <= r.batt + 5) pressure = maxOf(pressure, 0.9)
            }
            val trig = when (r.mode) { 0 -> dataHit; 1 -> batHit; 2 -> dataHit || batHit; else -> dataHit && batHit }

            if (!trig) { if (r.fired) Store.setState(ctx, r.id, false, r.lastRun); continue }

            val now = System.currentTimeMillis()
            val due = if (r.repeat) now - r.lastRun > 20_000 else !r.fired
            if (due && condOk(ctx, r)) {
                if (Runner.run(ctx, r.name, r.steps.toList())) {
                    Store.setState(ctx, r.id, true, now)
                }
            }
        }
        return pressure
    }

    private fun condOk(c: Context, r: Rule): Boolean = when (r.cond) {
        1 -> Sensors.inCall(c)
        2 -> !Sensors.inCall(c)
        3 -> !Sensors.screenOn(c)
        4 -> Sensors.screenOn(c)
        5 -> AgentAccessibility.fgPkg == r.condPkg
        else -> true
    }
}

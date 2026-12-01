package com.dataagent

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock

/**
 * Two engines:
 *  MODE 0  wake -> check -> sleep : one inexact alarm, CPU is asleep in between (best battery/heat).
 *  MODE 1  constant               : foreground service, adaptive polling + instant battery events.
 */
object Scheduler {
    private fun pi(c: Context) = PendingIntent.getBroadcast(
        c, 7, Intent(c, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun cancel(c: Context) = (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pi(c))

    fun apply(c: Context) {
        val ctx = c.applicationContext
        val svc = Intent(ctx, WatchService::class.java)
        if (!Store.master(ctx)) { cancel(ctx); ctx.stopService(svc); return }
        if (Store.mode(ctx) == 1) {
            cancel(ctx)
            try { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(svc) else ctx.startService(svc) } catch (e: Exception) { }
        } else {
            ctx.stopService(svc)
            Thread { val p = Engine.check(ctx); scheduleWake(ctx, p) }.start()
        }
    }

    fun scheduleWake(c: Context, pressure: Double) {
        val m = Store.wakeMin(c)
        val min = when { pressure >= 0.9 -> minOf(m, 2); pressure >= 0.6 -> maxOf(1, m / 2); else -> m }
        (c.getSystemService(Context.ALARM_SERVICE) as AlarmManager).setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + min * 60_000L, pi(c))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val ctx = c.applicationContext
        if (Store.mode(ctx) != 0 || !Store.master(ctx)) return
        val pending = goAsync()
        Thread {
            try { Scheduler.scheduleWake(ctx, Engine.check(ctx)) } finally { pending.finish() }
        }.start()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) Scheduler.apply(c)
    }
}

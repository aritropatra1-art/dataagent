package com.dataagent

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Process

/** Constant-check engine. Runs on its own background thread so the UI never lags. */
class WatchService : Service() {
    private lateinit var ht: HandlerThread
    private lateinit var h: Handler
    private var lastLevel = -1
    private var lastChg = false

    private val loop = object : Runnable {
        override fun run() {
            val p = Engine.check(this@WatchService)
            val base = Store.liveSec(this@WatchService) * 1000L
            var d = when { p < 0.5 -> base * 4; p < 0.8 -> base * 2; else -> base }   // far from limit = sleep longer
            if (!Sensors.screenOn(this@WatchService)) d *= 2                         // screen off = relax more
            h.postDelayed(this, d)
        }
    }

    // Battery changes are pushed by the system: zero polling needed for battery rules.
    private val batt = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val (l, chg) = Sensors.battery(c)
            if (l != lastLevel || chg != lastChg) {
                lastLevel = l; lastChg = chg
                h.removeCallbacks(loop); h.post(loop)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        ht = HandlerThread("agent-watch", Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }
        h = Handler(ht.looper)
        val n = Notif.build(this, "Watching usage & battery (offline)", true)
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, 0x40000000) else startForeground(1, n)
        val f = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(batt, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(batt, f)
        h.post(loop)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int) = START_STICKY
    override fun onBind(i: Intent?): IBinder? = null

    override fun onDestroy() {
        try { unregisterReceiver(batt) } catch (e: Exception) { }
        h.removeCallbacksAndMessages(null); ht.quitSafely()
        super.onDestroy()
    }
}

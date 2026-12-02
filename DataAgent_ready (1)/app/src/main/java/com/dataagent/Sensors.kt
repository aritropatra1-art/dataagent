package com.dataagent

import android.app.AppOpsManager
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import java.util.Calendar

/** Cheap, permission-light readers. Nothing here touches the network. */
object Sensors {

    fun periodStart(p: Int, resetDay: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        when (p) {
            1 -> c.set(Calendar.DAY_OF_WEEK, c.firstDayOfWeek)
            2 -> {
                c.set(Calendar.DAY_OF_MONTH, resetDay.coerceIn(1, 28))
                if (c.timeInMillis > System.currentTimeMillis()) c.add(Calendar.MONTH, -1)
            }
        }
        return c.timeInMillis
    }

    fun nextReset(p: Int, resetDay: Int): Long {
        val c = Calendar.getInstance(); c.timeInMillis = periodStart(p, resetDay)
        when (p) { 0 -> c.add(Calendar.DAY_OF_MONTH, 1); 1 -> c.add(Calendar.DAY_OF_MONTH, 7); else -> c.add(Calendar.MONTH, 1) }
        return c.timeInMillis
    }

    /** Bytes used since [since]. src: 0 mobile, 1 wifi, 2 both. */
    fun usedBytes(c: Context, src: Int, since: Long): Long {
        val ns = c.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        val now = System.currentTimeMillis()
        fun q(type: Int): Long = try {
            val b = ns.querySummaryForDevice(type, null, since, now); b.rxBytes + b.txBytes
        } catch (e: Exception) { -1L }
        var tot = 0L
        if (src == 0 || src == 2) {
            val m = q(ConnectivityManager.TYPE_MOBILE)
            tot += if (m >= 0) m else (TrafficStats.getMobileRxBytes() + TrafficStats.getMobileTxBytes()).coerceAtLeast(0)
        }
        if (src == 1 || src == 2) { val w = q(ConnectivityManager.TYPE_WIFI); if (w > 0) tot += w }
        return tot
    }

    /** Bytes in a fixed time window (used by the history graph). 0 if usage access is missing. */
    fun usedBetween(c: Context, src: Int, from: Long, to: Long): Long {
        val ns = c.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager
        fun q(type: Int): Long = try { val b = ns.querySummaryForDevice(type, null, from, to); b.rxBytes + b.txBytes } catch (e: Exception) { 0L }
        var t = 0L
        if (src == 0 || src == 2) t += q(ConnectivityManager.TYPE_MOBILE)
        if (src == 1 || src == 2) t += q(ConnectivityManager.TYPE_WIFI)
        return t
    }

    /** level %, charging */
    fun battery(c: Context): Pair<Int, Boolean> {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return 100 to false
        val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        return (if (lvl < 0) 100 else lvl * 100 / sc) to chg
    }

    @Suppress("DEPRECATION")
    fun inCall(c: Context): Boolean {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (am.mode == AudioManager.MODE_IN_CALL || am.mode == AudioManager.MODE_IN_COMMUNICATION) return true
        try {
            if (c.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                val tm = c.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
                if (tm.callState != TelephonyManager.CALL_STATE_IDLE) return true
            }
        } catch (e: Exception) { }
        return false
    }

    fun screenOn(c: Context) = (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive

    @Suppress("DEPRECATION")
    fun usageAccess(c: Context): Boolean = try {
        val ao = c.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        ao.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) { false }

    fun accessibilityOn(c: Context): Boolean {
        val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(c.packageName + "/")
    }

    fun batteryUnrestricted(c: Context) =
        (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(c.packageName)

    fun fmt(b: Long): String = when {
        b >= (1L shl 30) -> "%.2f GB".format(b / 1073741824.0)
        b >= (1L shl 20) -> "%.1f MB".format(b / 1048576.0)
        else -> "${b / 1024} KB"
    }
}

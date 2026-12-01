package com.dataagent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

object Notif {
    private const val CH = "agent"

    private fun channel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .createNotificationChannel(NotificationChannel(CH, "Data Agent", NotificationManager.IMPORTANCE_LOW))
        }
    }

    fun build(c: Context, text: String, ongoing: Boolean): Notification {
        channel(c)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, CH) else Notification.Builder(c)
        return b.setSmallIcon(R.drawable.ic_stat).setContentTitle("Data Agent").setContentText(text)
            .setOngoing(ongoing)
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    fun post(c: Context, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(2, build(c, text, false))
    }
}

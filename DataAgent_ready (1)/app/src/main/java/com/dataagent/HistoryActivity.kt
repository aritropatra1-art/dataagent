package com.dataagent

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Calendar
import java.util.concurrent.Executors

class BarView(c: Context) : View(c) {
    var vals = LongArray(0)
    var days = listOf<String>()
    var limit = 0L
    var sel = -1
    var onSel: (Int) -> Unit = {}
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * c.resources.displayMetrics.density }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2f * c.resources.displayMetrics.density; style = Paint.Style.STROKE }
    private var slot = 1f; private var left = 0f

    override fun onDraw(c: Canvas) {
        if (vals.isEmpty()) return
        val pad = 6f * resources.displayMetrics.density
        val top = 18f * resources.displayMetrics.density; val bottom = height - 20f * resources.displayMetrics.density
        val mx = maxOf(vals.max(), limit, 1L).toFloat() * 1.1f
        left = pad; slot = (width - 2 * pad) / vals.size
        txt.color = C.SUB; txt.textAlign = Paint.Align.LEFT
        c.drawText(Sensors.fmt(mx.toLong()), pad, top - 4f, txt)
        for (i in vals.indices) {
            val h = (bottom - top) * vals[i] / mx
            bar.color = if (i == sel) C.TXT else if (limit > 0 && vals[i] >= limit) C.BAD else C.ACC
            val x = left + i * slot
            c.drawRoundRect(RectF(x + slot * 0.15f, bottom - h, x + slot * 0.85f, bottom), 4f, 4f, bar)
            if (vals.size <= 10 || i % 5 == 0 || i == vals.size - 1) { txt.textAlign = Paint.Align.CENTER; c.drawText(days[i], x + slot / 2, height - 4f, txt) }
        }
        if (limit > 0) {
            val y = bottom - (bottom - top) * limit / mx
            line.color = C.BAD; line.pathEffect = DashPathEffect(floatArrayOf(14f, 10f), 0f); c.drawLine(pad, y, width - pad, y, line)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (vals.isEmpty()) return false
        val i = ((e.x - left) / slot).toInt().coerceIn(0, vals.size - 1)
        sel = i; onSel(i); invalidate(); return true
    }
}

class HistoryActivity : Activity() {
    private val ex = Executors.newSingleThreadExecutor()
    private lateinit var graph: BarView
    private lateinit var info: TextView
    private var range = 30; private var src = 0

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Theme.apply(this)
        val s = ScrollView(this); s.setBackgroundColor(C.BG)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL; col.setPadding(dp(14), dp(18), dp(14), dp(40))
        val fr = FrameLayout(this)
        fr.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), -2, Gravity.CENTER_HORIZONTAL))
        s.addView(fr); setContentView(s)

        col.addView(tv("Usage history", 22f, C.TXT, true))
        col.addView(tv("Daily data used, read from Android's own counters. Tap a bar for details. Red dashed line = your daily limit rule.", 12f, C.SUB))
        col.addView(space(8))
        val r1 = row()
        r1.addView(btn("7 days", C.GREY) { range = 7; load() }, gap())
        r1.addView(btn("30 days", C.GREY) { range = 30; load() }, gap())
        r1.addView(btn("Mobile", C.GREY) { src = 0; load() }, gap())
        r1.addView(btn("Wi-Fi", C.GREY) { src = 1; load() }, gap())
        r1.addView(btn("Both", C.GREY) { src = 2; load() })
        col.addView(r1); col.addView(space(8))

        val c = card()
        graph = BarView(this); graph.layoutParams = LinearLayout.LayoutParams(-1, dp(220)); c.addView(graph)
        info = tv("Loading…", 13f, C.TXT); c.addView(space(6)); c.addView(info)
        col.addView(c)
        load()
    }

    private fun load() {
        if (!Sensors.usageAccess(this)) { info.text = "Grant Usage access on the home screen first."; return }
        info.text = "Loading…"
        ex.execute {
            val vals = LongArray(range); val labels = mutableListOf<String>(); val dates = mutableListOf<String>()
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
            cal.add(Calendar.DAY_OF_MONTH, -(range - 1))
            for (i in 0 until range) {
                val st = cal.timeInMillis
                labels.add(cal.get(Calendar.DAY_OF_MONTH).toString()); dates.add("${cal.get(Calendar.DAY_OF_MONTH)}/${cal.get(Calendar.MONTH) + 1}")
                cal.add(Calendar.DAY_OF_MONTH, 1)
                vals[i] = Sensors.usedBetween(this, src, st, minOf(cal.timeInMillis, System.currentTimeMillis()))
            }
            val lim = Store.rules(this).filter { it.on && it.mode != 1 && it.period == 0 && (it.src == src || it.src == 2) }
                .minOfOrNull { it.limitMb }?.let { it * 1048576L } ?: 0L
            val total = vals.sum(); val peak = vals.indices.maxByOrNull { vals[it] } ?: 0
            val summary = "Total ${Sensors.fmt(total)} • average ${Sensors.fmt(total / range)}/day\nBusiest day: ${dates[peak]} (${Sensors.fmt(vals[peak])})"
            runOnUiThread {
                graph.vals = vals; graph.days = labels; graph.limit = lim; graph.sel = vals.size - 1
                graph.onSel = { i -> info.text = "${dates[i]}: ${Sensors.fmt(vals[i])}\n$summary" }
                info.text = "${dates.last()} (today): ${Sensors.fmt(vals.last())}\n$summary"
                graph.invalidate()
            }
        }
    }
}

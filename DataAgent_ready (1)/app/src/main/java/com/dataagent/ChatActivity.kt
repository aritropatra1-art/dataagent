package com.dataagent

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The automated chat: shows the coded messages the two agents exchange, with a plain-language meaning under each. */
class ChatActivity : Activity() {
    private var roomId = ""
    private lateinit var list: LinearLayout
    private lateinit var sv: ScrollView
    private val h = Handler(Looper.getMainLooper())
    private var shown = -1
    private val tick = object : Runnable { override fun run() { render(); h.postDelayed(this, 3000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); Theme.apply(this)
        roomId = intent.getStringExtra("room") ?: ""
        val room = Bridge.get(this, roomId)
        if (room == null) { finish(); return }

        val root = LinearLayout(this); root.orientation = LinearLayout.VERTICAL; root.setBackgroundColor(C.BG)
        val top = LinearLayout(this); top.orientation = LinearLayout.VERTICAL; top.setPadding(dp(16), dp(16), dp(16), dp(8))
        top.addView(tv(room.label, 20f, C.TXT, true))
        top.addView(tv("Automated chat • messages are sent by the agents as codes: ACTION-TIME-SIGNATURE", 11f, C.SUB))
        root.addView(top)

        sv = ScrollView(this)
        list = LinearLayout(this); list.orientation = LinearLayout.VERTICAL; list.setPadding(dp(12), dp(6), dp(12), dp(6))
        sv.addView(list)
        root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = row(); bar.setPadding(dp(12), dp(8), dp(12), dp(12))
        bar.addView(btn("Send hello") { Bridge.send(this, roomId, "HI"); render() }, gap())
        bar.addView(btn("Cancel plan", C.GREY) { Bridge.update(this, roomId) { it.callAt = 0L }; Bridge.send(this, roomId, "CX"); render() })
        root.addView(bar)
        setContentView(root)
    }

    override fun onResume() { super.onResume(); h.post(tick) }
    override fun onPause() { super.onPause(); h.removeCallbacks(tick) }

    private fun render() {
        val msgs = Bridge.chat(this, roomId)
        if (msgs.size == shown) return
        shown = msgs.size
        list.removeAllViews()
        if (msgs.isEmpty()) list.addView(tv("No messages yet. Save the room with the other phone's number to connect.", 13f, C.SUB))
        val df = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
        for (m in msgs) {
            val bubble = LinearLayout(this); bubble.orientation = LinearLayout.VERTICAL
            bubble.background = rounded(if (m.out) C.ACC else C.CARD, 16)
            bubble.setPadding(dp(12), dp(8), dp(12), dp(8))
            val fg = if (m.out) 0xFFFFFFFF.toInt() else C.TXT
            bubble.addView(tv(m.code, 14f, fg, true).apply { typeface = Typeface.MONOSPACE })
            bubble.addView(tv(Bridge.describe(m.code), 11f, if (m.out) 0xFFE6EEFF.toInt() else C.SUB))
            bubble.addView(tv(df.format(Date(m.ts)), 10f, if (m.out) 0xFFE6EEFF.toInt() else C.SUB))
            val lp = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6); gravity = if (m.out) Gravity.END else Gravity.START }
            list.addView(bubble, lp)
        }
        sv.post { sv.fullScroll(ScrollView.FOCUS_DOWN) }
    }
}

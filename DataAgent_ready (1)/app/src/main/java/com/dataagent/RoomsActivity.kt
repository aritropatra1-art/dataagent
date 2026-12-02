package com.dataagent

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

class RoomsActivity : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); Theme.apply(this) }
    override fun onResume() { super.onResume(); build() }

    private fun build() {
        val s = ScrollView(this); s.setBackgroundColor(C.BG)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL; col.setPadding(dp(14), dp(18), dp(14), dp(40))
        val fr = FrameLayout(this)
        fr.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), -2, Gravity.CENTER_HORIZONTAL))
        s.addView(fr); setContentView(s)

        val h = row(); h.addView(tv("Rooms", 22f, C.TXT, true), w1())
        h.addView(btn("+ Room") { startActivity(Intent(this, BridgeActivity::class.java)) }); col.addView(h)
        col.addView(tv("Each room links this phone with one other phone (family, a friend, work…) with its own code, app and schedule.", 12f, C.SUB))
        col.addView(space(10))

        val rooms = Bridge.rooms(this)
        if (rooms.isEmpty()) col.addView(tv("No rooms yet. Tap “+ Room”.", 13f, C.SUB))
        for (r in rooms) {
            val c = card()
            c.addView(tv(r.label, 16f, C.TXT, true))
            val sk = if (r.skillId.isNotBlank()) SkillStore.get(this, r.skillId)?.name ?: "" else ""
            c.addView(tv("Code ${r.room.ifEmpty { "—" }} • ${if (r.role == 0) "Provider" else "Receiver"} • " +
                (if (!r.enabled) "off" else if (r.paired) "connected ✓" else "waiting for peer") +
                (if (sk.isNotEmpty()) " • $sk" else ""), 12f, C.SUB))
            if (r.callAt > 0) c.addView(tv("Next call: ${Bridge.fmt(r.callAt)}", 12f, C.SUB))
            c.addView(space(8))
            val b = row()
            b.addView(btn("Edit", C.GREY) { startActivity(Intent(this, BridgeActivity::class.java).putExtra("room", r.id)) }, gap())
            b.addView(btn("Chat") { startActivity(Intent(this, ChatActivity::class.java).putExtra("room", r.id)) }, gap())
            b.addView(btn("✕", C.BAD) {
                AlertDialog.Builder(this).setTitle("Delete “${r.label}”?")
                    .setPositiveButton("Delete") { _, _ -> Bridge.delete(this, r.id); build() }.setNegativeButton("Cancel", null).show()
            })
            c.addView(b); col.addView(c)
        }
    }
}

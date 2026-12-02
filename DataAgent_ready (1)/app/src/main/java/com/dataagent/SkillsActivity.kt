package com.dataagent

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

class SkillsActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.apply(this)
    }

    override fun onResume() { super.onResume(); build() }

    private fun build() {
        val s = ScrollView(this); s.setBackgroundColor(C.BG)
        val col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL; col.setPadding(dp(14), dp(18), dp(14), dp(40))
        val fr = FrameLayout(this)
        fr.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), -2, Gravity.CENTER_HORIZONTAL))
        s.addView(fr); setContentView(s)

        val h = row(); h.addView(tv("App call skills", 22f, C.TXT, true), w1())
        h.addView(btn("+ App") {
            pickApp { pkg ->
                val sk = Skill.preset(pkg, Step.appName(packageManager, pkg))
                sk.versionCode = SkillStore.installedVer(this, pkg); sk.versionName = SkillStore.versionName(this, pkg)
                SkillStore.upsert(this, sk); edit(sk)
            }
        })
        col.addView(h)
        col.addView(tv("Pick any video-calling app (WhatsApp, Instagram, Facebook, Messenger, Telegram…). The agent finds the video button by its label first; if the app changed, it asks you to show it a picture of the button and remembers only the new one.", 12f, C.SUB))
        col.addView(space(10))

        val list = SkillStore.all(this)
        if (list.isEmpty()) col.addView(tv("No apps yet. Tap “+ App”.", 13f, C.SUB))
        for (k in list) {
            val c = card()
            val top = row()
            val ic = ImageView(this)
            try { ic.setImageDrawable(packageManager.getApplicationIcon(k.pkg)) } catch (e: Exception) { }
            top.addView(ic, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(10) })
            val t = LinearLayout(this); t.orientation = LinearLayout.VERTICAL
            t.addView(tv(k.name, 16f, C.TXT, true))
            t.addView(tv(if (k.contact.isBlank()) "Contact: by number / already open" else "Contact: ${k.contact}", 12f, C.SUB))
            top.addView(t, w1()); c.addView(top); c.addView(space(6))
            val learned = k.tpl.values.sumOf { it.size }
            val stale = SkillStore.isStale(this, k)
            c.addView(tv(
                (if (stale) "⚠ App updated — if the call fails, re-teach.  " else "") +
                    if (learned == 0) "Using built-in button labels" else "Learned pictures: $learned (v${k.versionName})",
                12f, if (stale) C.BAD else C.SUB))
            c.addView(space(8))
            val r = row()
            r.addView(btn("Edit", C.GREY) { edit(k) }, gap())
            r.addView(btn("Teach", C.ACC) { startActivity(Intent(this, TeachActivity::class.java).putExtra("skillId", k.id)) }, gap())
            r.addView(btn("Test", C.GREY) {
                if (k.deepLink.contains("{number}") && Bridge.anyPeer(this).isBlank()) toast("Set the other phone's number in Social Bridge first")
                else toast(if (Runner.run(this, "Test call: ${k.name}", listOf(Step("CALL_SKILL", k.id)))) "Opening ${k.name}…" else "Busy")
            }, gap())
            r.addView(btn("✕", C.BAD) {
                AlertDialog.Builder(this).setTitle("Delete ${k.name} skill?")
                    .setPositiveButton("Delete") { _, _ -> SkillStore.delete(this, k.id); build() }.setNegativeButton("Cancel", null).show()
            })
            c.addView(r); col.addView(c)
        }
        col.addView(tv("Screen matching needs Android 11+ and the Accessibility service. Labels-only mode works on older versions.", 11f, C.SUB))
    }

    private fun edit(k: Skill) {
        ask("${k.name} settings",
            listOf("Username / contact name to find", "Deep link ({number} or {user}) — optional",
                "Taps first (a/b = alternatives, comma = in order)", "Video button labels (comma, = for exact)", "Confirm button labels (optional)"),
            listOf(k.contact, k.deepLink, k.prep, k.videoWords, k.confirmWords), listOf(false, false, false, false, false)) { v ->
            k.contact = v[0]; k.deepLink = v[1]; k.prep = v[2]; k.videoWords = v[3]; k.confirmWords = v[4]
            SkillStore.upsert(this, k); build()
        }
    }
}

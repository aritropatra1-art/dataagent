package com.dataagent

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager

/** Executes a rule's steps one by one on the main looper with delays. No threads blocked, no wake locks. */
object Runner {
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var busy = false
    @Volatile private var since = 0L

    fun run(c: Context, name: String, steps: List<Step>): Boolean {
        val ctx = c.applicationContext
        synchronized(this) {
            if (busy && System.currentTimeMillis() - since < 60_000) return false
            busy = true; since = System.currentTimeMillis()
        }
        Store.log(ctx, "▶ $name")
        h.post { step(ctx, steps, 0) }
        return true
    }

    private fun step(ctx: Context, steps: List<Step>, i: Int) {
        if (i >= steps.size) { busy = false; Store.log(ctx, "✔ finished"); return }
        if (steps[i].type == "CALL_SKILL") {   // async: the skill tells us when it is finished
            try { Caller.run(ctx, steps[i].s) { h.postDelayed({ step(ctx, steps, i + 1) }, 400) } }
            catch (e: Exception) { Store.log(ctx, "✖ skill: ${e.message}"); h.postDelayed({ step(ctx, steps, i + 1) }, 400) }
            return
        }
        var wait = 450L
        try { wait = exec(ctx, steps[i]) } catch (e: Exception) { Store.log(ctx, "✖ ${steps[i].type}: ${e.message}") }
        h.postDelayed({ step(ctx, steps, i + 1) }, wait)
    }

    private val endWords = listOf("end call", "hang up", "end", "decline", "leave", "leave call", "disconnect", "end video call")

    @Suppress("DEPRECATION")
    private fun exec(ctx: Context, s: Step): Long {
        val a = AgentAccessibility.inst
        fun chk(ok: Boolean) { if (!ok) Store.log(ctx, "  ! ${s.type} did not work (is Accessibility on? target found?)") }
        when (s.type) {
            "END_CALL" -> {
                var ok = false
                if (Build.VERSION.SDK_INT >= 28 &&
                    ctx.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED) {
                    ok = try { (ctx.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).endCall() } catch (e: Exception) { false }
                }
                if (!ok) ok = a?.clickText(endWords, true) == true   // VoIP calls (WhatsApp etc.)
                chk(ok); return 800
            }
            "OPEN_APP" -> {
                val i = ctx.packageManager.getLaunchIntentForPackage(s.s)
                if (i == null) Store.log(ctx, "  ! app not found: ${s.s}")
                else { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); val host: Context = a ?: ctx; host.startActivity(i) }
                return 1500
            }
            "TAP" -> { chk(a?.tapPct(s.a, s.b) == true); return 350 }
            "TAP_TEXT" -> {
                val t = s.s.lowercase()   // a leading "=" means exact match
                chk(if (t.startsWith("=")) a?.clickText(listOf(t.drop(1)), true) == true else a?.clickText(listOf(t), false) == true)
                return 600
            }
            "OPEN_URL" -> {
                val parts = s.s.split("|")
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(parts.last())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (parts.size > 1) i.setPackage(parts[0])
                try { val host: Context = a ?: ctx; host.startActivity(i) } catch (e: Exception) { Store.log(ctx, "  ! cannot open link") }
                return 1500
            }
            "SWIPE" -> { chk(a?.swipePct(s.a, s.b, s.c, s.d) == true); return 600 }
            "BACK" -> { chk(a?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) == true); return 400 }
            "HOME" -> { chk(a?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) == true); return 500 }
            "RECENTS" -> { chk(a?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS) == true); return 600 }
            "SHADE" -> { chk(a?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS) == true); return 600 }
            "LOCK" -> {
                chk(Build.VERSION.SDK_INT >= 28 && a?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN) == true)
                return 400
            }
            "SETTINGS" -> {
                val host: Context = a ?: ctx
                host.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return 1500
            }
            "WAIT" -> return s.ms.coerceIn(100, 60_000)
            "NOTIFY" -> { Notif.post(ctx, s.s.ifBlank { "Rule fired" }); return 200 }
        }
        return 300
    }
}

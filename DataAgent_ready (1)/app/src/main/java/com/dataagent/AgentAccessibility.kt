package com.dataagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.TargetApi
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import java.io.File
import java.io.FileOutputStream
import android.graphics.Path
import android.graphics.Rect
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** The "hands" of the agent. Listens ONLY to window-change events (very light) to know the front app. */
class AgentAccessibility : AccessibilityService() {

    companion object {
        @Volatile var inst: AgentAccessibility? = null
        @Volatile var fgPkg: String = ""
    }

    override fun onServiceConnected() { inst = this; Store.log(this, "Accessibility connected") }
    override fun onUnbind(intent: Intent?): Boolean { inst = null; return super.onUnbind(intent) }
    override fun onDestroy() { inst = null; super.onDestroy() }
    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (e == null) return
        if (Recorder.on) record(e)
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val p = e.packageName?.toString() ?: return
        if (p == "com.android.systemui" || p.contains("inputmethod") || p.contains("keyboard")) return
        fgPkg = p
    }

    /** Only listens to clicks/scrolls while the user is recording (keeps normal use ultra-light). */
    fun setRecording(on: Boolean) {
        val i = serviceInfo ?: return
        i.eventTypes = if (on) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_VIEW_CLICKED or
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED or AccessibilityEvent.TYPE_VIEW_SCROLLED
            else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        serviceInfo = i
    }

    private fun labelOf(n: AccessibilityNodeInfo?, depth: Int = 0): String {
        if (n == null || depth > 2) return ""
        if (n.isPassword) return ""
        val t = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim()
        if (t.isNotEmpty()) return t
        for (i in 0 until minOf(n.childCount, 6)) { val r = labelOf(n.getChild(i), depth + 1); if (r.isNotEmpty()) return r }
        return ""
    }

    private fun record(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        val now = System.currentTimeMillis()
        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> Recorder.add(Recorder.Ev(now, "WIN", "", 0f, 0f, pkg))
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val n = e.source
                var label = labelOf(n)
                if (label.isEmpty()) label = labelOf(n?.parent, 1)
                val r = Rect(); n?.getBoundsInScreen(r)
                val (w, h) = size()
                Recorder.add(Recorder.Ev(now, "CLICK", label, r.centerX() * 100f / w, r.centerY() * 100f / h, pkg))
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val down = if (Build.VERSION.SDK_INT >= 28) e.scrollDeltaY < 0 else false
                Recorder.add(Recorder.Ev(now, if (down) "SCROLL_DOWN" else "SCROLL_UP", "", 0f, 0f, pkg))
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun size(): Pair<Int, Int> {
        val dm = DisplayMetrics()
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun gesture(p: Path, dur: Long): Boolean =
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, dur)).build(), null, null)

    fun tapPx(x: Float, y: Float): Boolean = gesture(Path().apply { moveTo(x, y) }, 60)

    /** Screenshot of the current screen (Android 11+). Null if not possible. */
    @TargetApi(30)
    fun shot(cb: (Bitmap?) -> Unit) {
        if (Build.VERSION.SDK_INT < 30) { cb(null); return }
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                    var out: Bitmap? = null
                    try {
                        val hb = r.hardwareBuffer
                        out = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                        hb.close()
                    } catch (e: Exception) { }
                    cb(out)
                }
                override fun onFailure(code: Int) { cb(null) }
            })
        } catch (e: Exception) { cb(null) }
    }

    /** Teach helper: after [delayMs] grab whatever is on screen and bring the Teach screen back with it. */
    fun snapshot(delayMs: Long, id: String, role: String) {
        Handler(Looper.getMainLooper()).postDelayed({
            shot { b ->
                if (b == null) { Notif.post(this, "Screenshot failed (needs Android 11+)"); return@shot }
                val f = File(cacheDir, "teach.png")
                FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                startActivity(Intent(this, TeachActivity::class.java).putExtra("skillId", id).putExtra("role", role)
                    .putExtra("img", f.path).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            }
        }, delayMs)
    }

    fun tapPct(x: Float, y: Float): Boolean {
        val (w, h) = size()
        val p = Path().apply { moveTo(w * x / 100f, h * y / 100f) }
        return gesture(p, 60)
    }

    fun swipePct(x1: Float, y1: Float, x2: Float, y2: Float): Boolean {
        val (w, h) = size()
        val p = Path().apply { moveTo(w * x1 / 100f, h * y1 / 100f); lineTo(w * x2 / 100f, h * y2 / 100f) }
        return gesture(p, 300)
    }

    /** Finds a node whose text/description matches any word and clicks it. */
    fun clickText(words: List<String>, exact: Boolean): Boolean {
        val root = rootInActiveWindow ?: return false
        for (w in words) {
            val n = find(root, w, exact, 0) ?: continue
            var x: AccessibilityNodeInfo? = n
            while (x != null) { if (x.isClickable) return x.performAction(AccessibilityNodeInfo.ACTION_CLICK); x = x.parent }
            val r = Rect(); n.getBoundsInScreen(r)
            return gesture(Path().apply { moveTo(r.centerX().toFloat(), r.centerY().toFloat()) }, 60)
        }
        return false
    }

    private fun find(n: AccessibilityNodeInfo, t: String, exact: Boolean, depth: Int): AccessibilityNodeInfo? {
        if (depth > 40) return null
        val a = n.text?.toString()?.trim()?.lowercase() ?: ""
        val b = n.contentDescription?.toString()?.trim()?.lowercase() ?: ""
        val hit = if (exact) (a == t || b == t) else (a.contains(t) || b.contains(t))
        if (hit) return n
        for (i in 0 until n.childCount) {
            val ch = n.getChild(i) ?: continue
            find(ch, t, exact, depth + 1)?.let { return it }
        }
        return null
    }
}

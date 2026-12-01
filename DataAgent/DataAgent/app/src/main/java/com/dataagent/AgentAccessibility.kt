package com.dataagent

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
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
        if (e?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val p = e.packageName?.toString() ?: return
        if (p == "com.android.systemui" || p.contains("inputmethod") || p.contains("keyboard")) return
        fgPkg = p
    }

    @Suppress("DEPRECATION")
    private fun size(): Pair<Int, Int> {
        val dm = DisplayMetrics()
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
        return dm.widthPixels to dm.heightPixels
    }

    private fun gesture(p: Path, dur: Long): Boolean =
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, dur)).build(), null, null)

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

package com.dataagent

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView

/** Shows a picture and lets the user drag a box around a button / profile photo. */
class CropView(c: Context) : View(c) {
    var bmp: Bitmap? = null
        set(v) { field = v; sel = null; invalidate() }
    private var sel: RectF? = null
    private var sx = 0f; private var sy = 0f
    private var scale = 1f; private var ox = 0f; private var oy = 0f
    private val box = Paint().apply { color = 0xFF4F8CFF.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f }
    private val shade = Paint().apply { color = 0x334F8CFF }

    private fun layoutMath() {
        val b = bmp ?: return
        scale = minOf(width.toFloat() / b.width, height.toFloat() / b.height)
        ox = (width - b.width * scale) / 2f; oy = (height - b.height * scale) / 2f
    }

    override fun onDraw(c: Canvas) {
        val b = bmp ?: run { c.drawColor(0xFF1A1D24.toInt()); return }
        layoutMath()
        c.save(); c.translate(ox, oy); c.scale(scale, scale); c.drawBitmap(b, 0f, 0f, null)
        sel?.let { c.drawRect(it, shade); c.drawRect(it, box.apply { strokeWidth = 4f / scale }) }
        c.restore()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val b = bmp ?: return false
        layoutMath()
        val x = ((e.x - ox) / scale).coerceIn(0f, b.width.toFloat()); val y = ((e.y - oy) / scale).coerceIn(0f, b.height.toFloat())
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { sx = x; sy = y; parent.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> sel = RectF(minOf(sx, x), minOf(sy, y), maxOf(sx, x), maxOf(sy, y))
        }
        invalidate(); return true
    }

    fun crop(): Bitmap? {
        val b = bmp ?: return null; val r = sel ?: return null
        val l = r.left.toInt(); val t = r.top.toInt(); val w = r.width().toInt(); val h = r.height().toInt()
        if (w < 12 || h < 12) return null
        return Bitmap.createBitmap(b, l, t, minOf(w, b.width - l), minOf(h, b.height - t))
    }
}

class TeachActivity : Activity() {
    private var skill: Skill? = null
    private var role = "VIDEO"
    private lateinit var crop: CropView
    private lateinit var info: TextView
    private lateinit var roleSpin: Spinner
    private lateinit var col: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.apply(this)
        build(); handle(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); handle(i) }

    override fun onConfigurationChanged(n: Configuration) {
        super.onConfigurationChanged(n)
        col.layoutParams.width = minOf(resources.displayMetrics.widthPixels, dp(640)); col.requestLayout()
    }

    private fun handle(i: Intent) {
        i.getStringExtra("skillId")?.let { skill = SkillStore.get(this, it) }
        if (skill == null) { toast("Skill not found"); finish(); return }
        i.getStringExtra("role")?.let { role = it; roleSpin.setSelection(Skill.ROLES.indexOf(it).coerceAtLeast(0)) }
        i.getStringExtra("img")?.let { p -> BitmapFactory.decodeFile(p)?.let { crop.bmp = it } }
        refresh()
    }

    private fun build() {
        val s = ScrollView(this); s.setBackgroundColor(C.BG)
        col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL; col.setPadding(dp(14), dp(18), dp(14), dp(40))
        val fr = FrameLayout(this)
        fr.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), -2, Gravity.CENTER_HORIZONTAL))
        s.addView(fr); setContentView(s)

        col.addView(tv("Teach the agent", 22f, C.TXT, true))
        col.addView(tv("1) Get a picture of the app screen.  2) Drag a box around the button or profile photo.  3) Save. Anything learned for an older version of the app is deleted automatically.", 12f, C.SUB))
        col.addView(space(8))

        val c0 = card()
        c0.addView(tv("What are you teaching?", 12f, C.SUB))
        roleSpin = Spinner(this).apply {
            adapter = ArrayAdapter(this@TeachActivity, android.R.layout.simple_spinner_dropdown_item, Skill.ROLE_N)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { role = Skill.ROLES[pos]; refresh() }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        c0.addView(roleSpin); c0.addView(space(6))
        val r1 = row()
        r1.addView(btn("Pick screenshot") {
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), 21)
        }, gap())
        r1.addView(btn("Capture in 8s", C.GREY) {
            val a = AgentAccessibility.inst
            if (a == null) toast("Turn Accessibility on first")
            else if (android.os.Build.VERSION.SDK_INT < 30) toast("Needs Android 11+. Use 'Pick screenshot'.")
            else { a.snapshot(8000, skill!!.id, role); toast("Open the app screen now. Capturing in 8 seconds…"); moveTaskToBack(true) }
        })
        c0.addView(r1)
        col.addView(c0)

        crop = CropView(this); crop.layoutParams = LinearLayout.LayoutParams(-1, dp(380)).apply { bottomMargin = dp(10) }
        col.addView(crop)

        val r2 = row()
        r2.addView(btn("Save what I boxed") {
            val b = crop.crop()
            if (b == null) toast("Drag a box around it first")
            else { SkillStore.addTemplate(this, skill!!.id, role, b); toast("Learned. Old data replaced."); skill = SkillStore.get(this, skill!!.id); refresh() }
        }, gap())
        r2.addView(btn("Forget this", C.BAD) { SkillStore.clearRole(this, skill!!.id, role); skill = SkillStore.get(this, skill!!.id); refresh() }, gap())
        r2.addView(btn("Done", C.GREY) { finish() })
        col.addView(r2); col.addView(space(10))
        info = tv("", 12f, C.SUB); col.addView(info)
    }

    private fun refresh() {
        val s = skill ?: return
        val sb = StringBuilder("${s.name} • installed v${SkillStore.versionName(this, s.pkg)}")
        if (SkillStore.isStale(this, s)) sb.append("\n⚠ App updated since last teach")
        for (r in Skill.ROLES) sb.append("\n${Skill.roleName(r)}: ${s.tpl[r]?.size ?: 0} picture(s)")
        info.text = sb.toString()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == 21 && res == RESULT_OK) {
            val uri = data?.data ?: return
            try { contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it)?.let { b -> crop.bmp = b } } }
            catch (e: Exception) { toast("Couldn't open that picture") }
        }
    }
}

package com.dataagent

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.text.InputType
import android.graphics.Color
import android.content.res.Configuration

class RuleActivity : Activity() {
    private lateinit var r: Rule
    private lateinit var col: LinearLayout
    private lateinit var name: EditText
    private lateinit var limit: EditText
    private lateinit var resetDay: EditText
    private lateinit var batt: EditText
    private lateinit var repeat: CheckBox
    private lateinit var dataBox: LinearLayout
    private lateinit var batBox: LinearLayout
    private lateinit var appBtn: android.widget.Button
    private lateinit var stepsBox: LinearLayout
    private var unitGb = false

    private val types = listOf(
        "End call" to "END_CALL", "Open app…" to "OPEN_APP", "Tap at position (x%, y%)" to "TAP",
        "Tap text / button label" to "TAP_TEXT", "Swipe" to "SWIPE", "Back button" to "BACK",
        "Home button" to "HOME", "Recent apps" to "RECENTS", "Lock screen" to "LOCK",
        "Pull down notifications" to "SHADE", "Open network settings" to "SETTINGS",
        "Wait…" to "WAIT", "Show notification…" to "NOTIFY"
    )

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Theme.apply(this)
        val id = intent.getStringExtra("id")
        r = Store.rules(this).find { it.id == id } ?: Rule()
        unitGb = r.limitMb >= 1024 && r.limitMb % 1024 == 0L
        build()
    }

    override fun onConfigurationChanged(n: Configuration) {
        super.onConfigurationChanged(n)
        col.layoutParams.width = minOf(resources.displayMetrics.widthPixels, dp(640)); col.requestLayout()
    }

    private fun num(t: String, decimal: Boolean = false) = EditText(this).apply {
        setText(t); setSingleLine()
        inputType = InputType.TYPE_CLASS_NUMBER or (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0)
        setTextColor(C.TXT)
    }

    private fun sp(items: List<String>, sel: Int, onSel: (Int) -> Unit) = Spinner(this).apply {
        adapter = ArrayAdapter(this@RuleActivity, android.R.layout.simple_spinner_dropdown_item, items)
        setSelection(sel)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { onSel(pos) }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun label(parent: LinearLayout, t: String) { parent.addView(tv(t, 12f, C.SUB)) }

    private fun build() {
        val s = ScrollView(this); s.setBackgroundColor(C.BG)
        col = LinearLayout(this); col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(14), dp(18), dp(14), dp(40))
        val fr = FrameLayout(this)
        fr.addView(col, FrameLayout.LayoutParams(minOf(resources.displayMetrics.widthPixels, dp(640)), -2, Gravity.CENTER_HORIZONTAL))
        s.addView(fr); setContentView(s)

        col.addView(tv(if (intent.hasExtra("id")) "Edit rule" else "New rule", 22f, C.TXT, true)); col.addView(space(10))

        val c1 = card()
        label(c1, "Name"); name = EditText(this).apply { setText(r.name); setSingleLine(); setTextColor(C.TXT) }; c1.addView(name)
        label(c1, "Trigger"); dataBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        batBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c1.addView(sp(Rule.modeN, r.mode) { r.mode = it; vis() })

        label(dataBox, "Count which data")
        dataBox.addView(sp(Rule.srcN, r.src) { r.src = it })
        label(dataBox, "Per period")
        dataBox.addView(sp(Rule.periodN, r.period) { r.period = it })
        label(dataBox, "Monthly plan resets on day (1-28)")
        resetDay = num(r.resetDay.toString()); dataBox.addView(resetDay)
        label(dataBox, "Limit")
        val lr = row()
        limit = num((if (unitGb) r.limitMb / 1024.0 else r.limitMb.toDouble()).let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }, true)
        lr.addView(limit, w1())
        lr.addView(sp(listOf("MB", "GB"), if (unitGb) 1 else 0) { unitGb = it == 1 })
        dataBox.addView(lr)
        c1.addView(dataBox)

        label(batBox, "Trigger when battery is at or below (%) and not charging")
        batt = num(r.batt.toString()); batBox.addView(batt)
        c1.addView(batBox)
        col.addView(c1)

        val c2 = card()
        label(c2, "Only run when…")
        c2.addView(sp(Rule.condN, r.cond) { r.cond = it; vis() })
        appBtn = btn("", C.GREY) { pickApp { p -> r.condPkg = p; vis() } }
        c2.addView(space(6)); c2.addView(appBtn); c2.addView(space(6))
        repeat = CheckBox(this).apply {
            text = "Repeat every time condition is met (e.g. cut every new call)"
            setTextColor(C.TXT); textSize = 13f; isChecked = r.repeat
        }
        c2.addView(repeat)
        col.addView(c2)

        val c3 = card()
        val sh = row(); sh.addView(tv("Steps (run in order)", 16f, C.TXT, true), w1()); sh.addView(btn("● Record", C.BAD) { startRecording() }, gap()); sh.addView(btn("+ Step") { addStep() })
        c3.addView(sh); c3.addView(space(6))
        stepsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c3.addView(stepsBox)
        col.addView(c3)

        val br = row()
        br.addView(btn("Save", C.ACC) { save() }, gap())
        br.addView(btn("Cancel", C.GREY) { finish() })
        col.addView(br)

        renderSteps(); vis()
    }

    private fun vis() {
        dataBox.visibility = if (r.mode != 1) View.VISIBLE else View.GONE
        batBox.visibility = if (r.mode != 0) View.VISIBLE else View.GONE
        appBtn.visibility = if (r.cond == 5) View.VISIBLE else View.GONE
        appBtn.text = if (r.condPkg.isEmpty()) "Choose app…" else "App: " + Step.appName(packageManager, r.condPkg)
    }

    private fun renderSteps() {
        stepsBox.removeAllViews()
        if (r.steps.isEmpty()) stepsBox.addView(tv("No steps yet. Add what the phone should do.", 12f, C.SUB))
        r.steps.forEachIndexed { i, st ->
            val rw = row(); rw.setPadding(0, dp(4), 0, dp(4))
            rw.addView(tv("${i + 1}. ${st.label(packageManager)}", 13f), w1())
            rw.addView(btn("↑", C.GREY) { if (i > 0) { r.steps.add(i - 1, r.steps.removeAt(i)); renderSteps() } }, gap())
            rw.addView(btn("↓", C.GREY) { if (i < r.steps.size - 1) { r.steps.add(i + 1, r.steps.removeAt(i)); renderSteps() } }, gap())
            rw.addView(btn("✕", C.BAD) { r.steps.removeAt(i); renderSteps() })
            stepsBox.addView(rw)
        }
    }

    private fun pct(t: String) = t.toFloatOrNull()?.coerceIn(0f, 100f) ?: 50f

    private fun addStep() {
        pick("Add step", types.map { it.first }) { i ->
            val t = types[i].second
            fun add(st: Step) { r.steps.add(st); renderSteps() }
            when (t) {
                "OPEN_APP" -> pickApp { add(Step(t, it)) }
                "TAP" -> ask("Tap position (% of screen)", listOf("X %  (0 left … 100 right)", "Y %  (0 top … 100 bottom)"),
                    listOf("50", "90"), listOf(true, true)) { v -> add(Step(t, a = pct(v[0]), b = pct(v[1]))) }
                "TAP_TEXT" -> ask("Text or label to tap", listOf("Text (e.g. Mobile data)"), listOf(""), listOf(false)) { v ->
                    if (v[0].isNotEmpty()) add(Step(t, v[0])) }
                "SWIPE" -> ask("Swipe (% of screen)", listOf("From X %", "From Y %", "To X %", "To Y %"),
                    listOf("50", "80", "50", "20"), listOf(true, true, true, true)) { v ->
                    add(Step(t, a = pct(v[0]), b = pct(v[1]), c = pct(v[2]), d = pct(v[3]))) }
                "WAIT" -> ask("Wait", listOf("Seconds"), listOf("2"), listOf(true)) { v ->
                    add(Step(t, ms = ((v[0].toDoubleOrNull() ?: 1.0) * 1000).toLong())) }
                "NOTIFY" -> ask("Notification text", listOf("Message"), listOf("Limit reached"), listOf(false)) { v -> add(Step(t, v[0])) }
                else -> add(Step(t))
            }
        }
    }

    private fun collect() {
        r.name = name.text.toString().ifBlank { "Rule" }
        val v = limit.text.toString().toDoubleOrNull() ?: 1.0
        r.limitMb = (v * (if (unitGb) 1024 else 1)).toLong().coerceAtLeast(1)
        r.batt = (batt.text.toString().toIntOrNull() ?: 20).coerceIn(1, 99)
        r.resetDay = (resetDay.text.toString().toIntOrNull() ?: 1).coerceIn(1, 28)
        r.repeat = repeat.isChecked
        r.fired = false
    }

    private fun startRecording() {
        if (AgentAccessibility.inst == null) { toast("Turn Accessibility on first (home screen → Setup)"); return }
        android.app.AlertDialog.Builder(this).setTitle("Record my taps")
            .setMessage("Recording starts now and lasts up to 90 seconds. Go to the app and do the steps once, then pull down the notification and tap STOP. Passwords are never recorded; button labels are.")
            .setPositiveButton("Start") { _, _ ->
                collect(); Store.upsert(this, r)          // keep the rule safe while you are away
                if (Recorder.start(this, r.id)) moveTaskToBack(true)
            }.setNegativeButton("Cancel", null).show()
    }

    override fun onResume() {
        super.onResume()
        val got = Recorder.takePending(this)
        if (got.isNotEmpty() && ::stepsBox.isInitialized) { r.steps.addAll(got); renderSteps(); toast("Added ${got.size} recorded step(s)") }
    }

    private fun save() {
        if (r.steps.isEmpty()) { toast("Add at least one step"); return }
        if (r.cond == 5 && r.condPkg.isEmpty()) { toast("Choose the app for the condition"); return }
        collect()
        Store.upsert(this, r)
        Scheduler.apply(this)
        finish()
    }
}

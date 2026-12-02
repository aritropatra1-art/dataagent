package com.dataagent

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

object C {
    var BG = 0xFF0E1014.toInt()
    var CARD = 0xFF1A1D24.toInt()
    var TXT = 0xFFE8EAED.toInt()
    var SUB = 0xFF9AA0A6.toInt()
    var ACC = 0xFF4F8CFF.toInt()
    var GREY = 0xFF3A3F4B.toInt()
    val OK = 0xFF34C759.toInt()
    val BAD = 0xFFE5484D.toInt()
}

/** Light / dark / auto + accent colour. Call Theme.apply(activity) first thing in onCreate. */
object Theme {
    val ACCENTS = listOf("Blue" to 0xFF4F8CFF.toInt(), "Green" to 0xFF2EB67D.toInt(), "Purple" to 0xFF8B5CF6.toInt(),
        "Orange" to 0xFFE8890C.toInt(), "Pink" to 0xFFEC4899.toInt())
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("agent", Context.MODE_PRIVATE)
    fun mode(c: Context) = p(c).getInt("tmode", 0)          // 0 auto, 1 dark, 2 light
    fun accent(c: Context) = p(c).getInt("taccent", 0)
    fun set(c: Context, mode: Int, accent: Int) { p(c).edit().putInt("tmode", mode).putInt("taccent", accent).apply() }

    fun isLight(c: Context) = when (mode(c)) {
        1 -> false
        2 -> true
        else -> (c.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) != android.content.res.Configuration.UI_MODE_NIGHT_YES
    }

    fun load(c: Context) {
        if (isLight(c)) { C.BG = 0xFFF2F4F7.toInt(); C.CARD = 0xFFFFFFFF.toInt(); C.TXT = 0xFF14171C.toInt(); C.SUB = 0xFF5F6673.toInt(); C.GREY = 0xFF6B7280.toInt() }
        else { C.BG = 0xFF0E1014.toInt(); C.CARD = 0xFF1A1D24.toInt(); C.TXT = 0xFFE8EAED.toInt(); C.SUB = 0xFF9AA0A6.toInt(); C.GREY = 0xFF3A3F4B.toInt() }
        C.ACC = ACCENTS[accent(c).coerceIn(0, ACCENTS.size - 1)].second
    }

    @Suppress("DEPRECATION")
    fun apply(a: Activity) {
        load(a)
        val light = isLight(a)
        a.setTheme(if (light) android.R.style.Theme_DeviceDefault_Light_NoActionBar else android.R.style.Theme_DeviceDefault_NoActionBar)
        a.window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(C.BG))
        a.window.statusBarColor = C.BG; a.window.navigationBarColor = C.BG
        var f = a.window.decorView.systemUiVisibility
        f = if (light) f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
            else f and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and (if (android.os.Build.VERSION.SDK_INT >= 26) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv() else -1)
        a.window.decorView.systemUiVisibility = f
    }
}

fun Context.dp(v: Int) = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

fun Context.rounded(color: Int, r: Int = 14) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }

fun Context.tv(t: String, sp: Float = 14f, color: Int = C.TXT, bold: Boolean = false) = TextView(this).apply {
    text = t; textSize = sp; setTextColor(color)
    if (bold) setTypeface(typeface, Typeface.BOLD)
}

fun Context.btn(t: String, color: Int = C.ACC, f: () -> Unit) = Button(this).apply {
    text = t; isAllCaps = false; setTextColor(Color.WHITE); textSize = 13f
    background = rounded(color, 10); minHeight = 0; minimumHeight = 0; minWidth = 0; minimumWidth = 0
    setPadding(dp(14), dp(9), dp(14), dp(9)); setOnClickListener { f() }
}

fun Context.card() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL; background = rounded(C.CARD)
    setPadding(dp(14), dp(12), dp(14), dp(12))
    layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
}

fun Context.row() = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
fun Context.space(h: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(h)) }
fun Context.w1() = LinearLayout.LayoutParams(0, -2, 1f)
fun Context.gap() = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) }

fun Context.go(i: Intent) { try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("Can't open this screen on your phone") } }

fun Activity.pick(title: String, items: List<String>, cb: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()) { _, i -> cb(i) }.show()
}

fun Activity.ask(title: String, labels: List<String>, defs: List<String>, numeric: List<Boolean>, cb: (List<String>) -> Unit) {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
    val ets = labels.mapIndexed { i, l ->
        col.addView(tv(l, 12f, C.SUB))
        EditText(this).apply {
            setText(defs[i]); setSingleLine()
            if (numeric[i]) inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            col.addView(this)
        }
    }
    AlertDialog.Builder(this).setTitle(title).setView(col)
        .setPositiveButton("OK") { _, _ -> cb(ets.map { it.text.toString().trim() }) }
        .setNegativeButton("Cancel", null).show()
}

fun Activity.pickApp(cb: (String) -> Unit) {
    val pm = packageManager
    val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val l = pm.queryIntentActivities(i, 0).map { it.loadLabel(pm).toString() to it.activityInfo.packageName }
        .distinctBy { it.second }.sortedBy { it.first.lowercase() }
    AlertDialog.Builder(this).setTitle("Choose app").setItems(l.map { it.first }.toTypedArray()) { _, k -> cb(l[k].second) }.show()
}

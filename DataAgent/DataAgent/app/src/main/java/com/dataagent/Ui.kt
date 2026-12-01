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
    val BG = 0xFF0E1014.toInt()
    val CARD = 0xFF1A1D24.toInt()
    val TXT = 0xFFE8EAED.toInt()
    val SUB = 0xFF9AA0A6.toInt()
    val ACC = 0xFF4F8CFF.toInt()
    val OK = 0xFF34C759.toInt()
    val BAD = 0xFFE5484D.toInt()
    val GREY = 0xFF3A3F4B.toInt()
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

package com.dataagent

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** One learned screenshot patch (button / avatar). [ver] = app version it was taught for. */
class Tpl(val file: String, var ver: Long)

/**
 * "App skill": how to video-call someone inside ONE app (WhatsApp, Instagram, Facebook, Messenger, anything).
 * Built-in label matching first; learned pictures (taught by the user) as the visual fallback.
 */
class Skill(
    var id: String = UUID.randomUUID().toString(),
    var pkg: String = "", var name: String = "",
    var contact: String = "",          // username / display name of the other person
    var deepLink: String = "",         // optional, {number} = bridge peer digits, {user} = contact
    var prep: String = "",             // taps before searching the contact: "a/b,c" (a/b = alternatives, comma = sequence)
    var videoWords: String = "video call,video chat",
    var confirmWords: String = "",     // "=call" means exact match
    var versionCode: Long = 0L, var versionName: String = "",
    val tpl: MutableMap<String, MutableList<Tpl>> = mutableMapOf()
) {
    fun json(): JSONObject {
        val t = JSONObject()
        for ((r, l) in tpl) { val a = JSONArray(); l.forEach { a.put(JSONObject().put("f", it.file).put("v", it.ver)) }; t.put(r, a) }
        return JSONObject().put("id", id).put("pkg", pkg).put("name", name).put("contact", contact).put("deepLink", deepLink)
            .put("prep", prep).put("video", videoWords).put("confirm", confirmWords)
            .put("vc", versionCode).put("vn", versionName).put("tpl", t)
    }

    companion object {
        fun from(o: JSONObject): Skill {
            val s = Skill(o.optString("id"), o.optString("pkg"), o.optString("name"), o.optString("contact"), o.optString("deepLink"),
                o.optString("prep"), o.optString("video"), o.optString("confirm"), o.optLong("vc"), o.optString("vn"))
            val t = o.optJSONObject("tpl")
            if (t != null) for (r in t.keys()) {
                val a = t.getJSONArray(r); val l = mutableListOf<Tpl>()
                for (i in 0 until a.length()) l.add(Tpl(a.getJSONObject(i).getString("f"), a.getJSONObject(i).optLong("v")))
                s.tpl[r] = l
            }
            return s
        }

        val ROLES = listOf("VIDEO", "CONTACT", "CONFIRM")
        val ROLE_N = listOf("Video call button", "Contact photo / name row", "Confirm button (dialog)")
        fun roleName(r: String) = ROLE_N.getOrElse(ROLES.indexOf(r)) { r }

        fun preset(pkg: String, name: String): Skill = when (pkg) {
            "com.whatsapp", "com.whatsapp.w4b" -> Skill(pkg = pkg, name = name, deepLink = "https://wa.me/{number}", videoWords = "video call", confirmWords = "=call")
            "com.facebook.orca" -> Skill(pkg = pkg, name = name, deepLink = "https://m.me/{user}", videoWords = "video call,start video call")
            "com.facebook.katana" -> Skill(pkg = pkg, name = name, prep = "messenger", videoWords = "video call,video chat")
            "com.instagram.android" -> Skill(pkg = pkg, name = name, prep = "messenger/direct/message", videoWords = "video chat,video call")
            else -> Skill(pkg = pkg, name = name, videoWords = "video call,video chat,video")
        }
    }
}

object SkillStore {
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("agent", Context.MODE_PRIVATE)
    fun dir(c: Context, id: String) = File(c.filesDir, "skills/$id").apply { mkdirs() }

    @Synchronized fun all(c: Context): MutableList<Skill> {
        val out = mutableListOf<Skill>()
        try { val a = JSONArray(p(c).getString("skills", "[]")); for (i in 0 until a.length()) out.add(Skill.from(a.getJSONObject(i))) } catch (e: Exception) { }
        return out
    }
    @Synchronized private fun save(c: Context, l: List<Skill>) {
        val a = JSONArray(); l.forEach { a.put(it.json()) }; p(c).edit().putString("skills", a.toString()).apply()
    }
    fun get(c: Context, id: String) = all(c).find { it.id == id }
    @Synchronized fun upsert(c: Context, s: Skill) {
        val l = all(c); val i = l.indexOfFirst { it.id == s.id }
        if (i >= 0) l[i] = s else l.add(s); save(c, l)
    }
    @Synchronized fun delete(c: Context, id: String) { save(c, all(c).filter { it.id != id }); File(c.filesDir, "skills/$id").deleteRecursively() }

    @Suppress("DEPRECATION")
    fun installedVer(c: Context, pkg: String): Long = try {
        val pi = c.packageManager.getPackageInfo(pkg, 0)
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    } catch (e: Exception) { 0L }

    fun versionName(c: Context, pkg: String): String = try { c.packageManager.getPackageInfo(pkg, 0).versionName ?: "" } catch (e: Exception) { "" }
    fun isStale(c: Context, s: Skill) = s.versionCode != 0L && installedVer(c, s.pkg) != s.versionCode

    fun load(c: Context, s: Skill, t: Tpl): Bitmap? = BitmapFactory.decodeFile(File(dir(c, s.id), t.file).path)

    /** Teaching: anything learned for an OLDER app version is deleted, only the fresh data stays. Max 3 pictures per role. */
    @Synchronized fun addTemplate(c: Context, id: String, role: String, bmp: Bitmap): Boolean {
        val l = all(c); val s = l.find { it.id == id } ?: return false
        val cur = installedVer(c, s.pkg); val d = dir(c, id)
        for ((_, list) in s.tpl) {
            val iter = list.iterator()
            while (iter.hasNext()) { val t = iter.next(); if (t.ver != cur) { File(d, t.file).delete(); iter.remove() } }
        }
        val list = s.tpl.getOrPut(role) { mutableListOf() }
        while (list.size >= 3) { File(d, list[0].file).delete(); list.removeAt(0) }
        val name = "${role}_${System.currentTimeMillis()}.png"
        FileOutputStream(File(d, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        list.add(Tpl(name, cur)); s.versionCode = cur; s.versionName = versionName(c, s.pkg)
        save(c, l); return true
    }

    @Synchronized fun clearRole(c: Context, id: String, role: String) {
        val l = all(c); val s = l.find { it.id == id } ?: return
        s.tpl[role]?.forEach { File(dir(c, id), it.file).delete() }; s.tpl.remove(role); save(c, l)
    }

    /** After a successful call: verified roles are re-tagged to the current app version, unverified stale data is dropped. */
    @Synchronized fun finishOk(c: Context, id: String, verified: Set<String>) {
        val l = all(c); val s = l.find { it.id == id } ?: return
        val cur = installedVer(c, s.pkg)
        for ((r, list) in s.tpl) {
            val iter = list.iterator()
            while (iter.hasNext()) {
                val t = iter.next()
                if (t.ver == cur) continue
                if (r in verified) t.ver = cur else { File(dir(c, id), t.file).delete(); iter.remove() }
            }
        }
        s.versionCode = cur; s.versionName = versionName(c, s.pkg); save(c, l)
    }
}

/** Tiny on-device picture matcher (zero-mean normalised cross-correlation). No ML library, no network. */
object Vision {
    class G(val w: Int, val h: Int, val p: IntArray)
    class Hit(val score: Float, val x: Int, val y: Int)

    private fun gray(b: Bitmap, sc: Int): G {
        val w = maxOf(1, b.width / sc); val h = maxOf(1, b.height / sc)
        val s = if (sc == 1) b else Bitmap.createScaledBitmap(b, w, h, true)
        val px = IntArray(s.width * s.height); s.getPixels(px, 0, s.width, 0, 0, s.width, s.height)
        for (i in px.indices) { val c = px[i]; px[i] = (((c shr 16) and 255) * 299 + ((c shr 8) and 255) * 587 + (c and 255) * 114) / 1000 }
        return G(s.width, s.height, px)
    }

    /** Finds [tpl] inside [screen]. Returns best hit (centre in screen pixels) or null. */
    fun find(screen: Bitmap, tpl: Bitmap): Hit? {
        var sc = (minOf(tpl.width, tpl.height) / 14).coerceIn(1, 6)
        while ((tpl.width / sc) * (tpl.height / sc) > 1200 && sc < 8) sc++
        val S = gray(screen, sc); val T = gray(tpl, sc)
        if (T.w < 4 || T.h < 4 || T.w > S.w || T.h > S.h) return null
        val n = T.w * T.h
        var tm = 0.0; for (v in T.p) tm += v; tm /= n
        val tz = FloatArray(n); var tv = 0.0
        for (i in 0 until n) { val d = T.p[i] - tm; tz[i] = d.toFloat(); tv += d * d }
        if (tv < n * 4.0) return null                          // flat picture, nothing to learn
        val W = S.w + 1
        val sum = LongArray(W * (S.h + 1)); val sq = LongArray(W * (S.h + 1))
        for (y in 0 until S.h) {
            var rs = 0L; var rq = 0L
            for (x in 0 until S.w) {
                val v = S.p[y * S.w + x]; rs += v; rq += v.toLong() * v
                sum[(y + 1) * W + x + 1] = sum[y * W + x + 1] + rs; sq[(y + 1) * W + x + 1] = sq[y * W + x + 1] + rq
            }
        }
        fun score(x: Int, y: Int): Float {
            val a = y * W + x; val b = y * W + x + T.w; val c = (y + T.h) * W + x; val d = (y + T.h) * W + x + T.w
            val s1 = (sum[d] - sum[b] - sum[c] + sum[a]).toDouble(); val s2 = (sq[d] - sq[b] - sq[c] + sq[a]).toDouble()
            val v = s2 - s1 * s1 / n
            if (v < n * 4.0) return -1f
            var dot = 0.0; var k = 0
            for (j in 0 until T.h) { val row = (y + j) * S.w + x; for (i in 0 until T.w) dot += S.p[row + i] * tz[k++] }
            return (dot / Math.sqrt(v * tv)).toFloat()
        }
        var best = -1f; var bx = 0; var by = 0; val st = 2
        var y = 0
        while (y <= S.h - T.h) { var x = 0; while (x <= S.w - T.w) { val s = score(x, y); if (s > best) { best = s; bx = x; by = y }; x += st }; y += st }
        for (dy in -st..st) for (dx in -st..st) {
            val x = bx + dx; val y2 = by + dy
            if (x < 0 || y2 < 0 || x > S.w - T.w || y2 > S.h - T.h) continue
            val s = score(x, y2); if (s > best) { best = s; bx = x; by = y2 }
        }
        return Hit(best, (bx + T.w / 2) * sc, (by + T.h / 2) * sc)
    }

    /** Same-size similarity of two small pictures (profile photos). 1 = identical look. */
    fun similar(a: Bitmap, b: Bitmap): Float {
        val x = gray(Bitmap.createScaledBitmap(a, 24, 24, true), 1).p; val y = gray(Bitmap.createScaledBitmap(b, 24, 24, true), 1).p
        val n = x.size; var ma = 0.0; var mb = 0.0
        for (i in 0 until n) { ma += x[i]; mb += y[i] }; ma /= n; mb /= n
        var d = 0.0; var va = 0.0; var vb = 0.0
        for (i in 0 until n) { val p = x[i] - ma; val q = y[i] - mb; d += p * q; va += p * p; vb += q * q }
        return if (va < 1 || vb < 1) 0f else (d / Math.sqrt(va * vb)).toFloat()
    }
}

/** Runs one skill: open app -> (prep taps) -> find contact -> video button -> confirm. Asks the user to teach on failure. */
object Caller {
    private val h = Handler(Looper.getMainLooper())
    private fun words(s: String) = s.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    private fun spec(acc: AgentAccessibility, w: List<String>): Boolean = w.any {
        if (it.startsWith("=")) acc.clickText(listOf(it.drop(1)), true) else acc.clickText(listOf(it), false)
    }

    fun run(ctx: Context, spec: String, done: () -> Unit) {
        val parts = spec.split("|"); val id = parts[0]
        val s = SkillStore.get(ctx, id)
        if (s == null) { Store.log(ctx, "  ! app skill missing"); done(); return }
        val acc = AgentAccessibility.inst
        if (acc == null) { Store.log(ctx, "  ! turn Accessibility on"); done(); return }
        if (SkillStore.isStale(ctx, s)) Store.log(ctx, "  ${s.name} was updated — trying, may need re-teaching")
        val number = (Bridge.get(ctx, parts.getOrNull(1))?.peer ?: Bridge.anyPeer(ctx)).filter { it.isDigit() }
        val link = s.deepLink.replace("{number}", number).replace("{user}", Uri.encode(s.contact))
        try {
            val i = if (link.isNotBlank()) Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(s.pkg) else ctx.packageManager.getLaunchIntentForPackage(s.pkg)
            if (i == null) { Store.log(ctx, "  ! ${s.name} is not installed"); done(); return }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); acc.startActivity(i)
        } catch (e: Exception) { Store.log(ctx, "  ! cannot open ${s.name}"); done(); return }
        val v = mutableSetOf<String>()
        h.postDelayed({ prep(ctx, s, acc, words(s.prep), 0, v, done) }, 3500)
    }

    private fun prep(ctx: Context, s: Skill, acc: AgentAccessibility, w: List<String>, i: Int, v: MutableSet<String>, done: () -> Unit) {
        if (i >= w.size) { contact(ctx, s, acc, v, done); return }
        acc.clickText(w[i].split("/").map { it.trim() }, false)
        h.postDelayed({ prep(ctx, s, acc, w, i + 1, v, done) }, 1800)
    }

    private fun contact(ctx: Context, s: Skill, acc: AgentAccessibility, v: MutableSet<String>, done: () -> Unit) {
        if (s.contact.isBlank() || s.deepLink.isNotBlank()) { video(ctx, s, acc, v, done); return }
        if (acc.clickText(listOf(s.contact.lowercase()), false)) { h.postDelayed({ video(ctx, s, acc, v, done) }, 2200); return }
        if (!s.tpl["CONTACT"].isNullOrEmpty()) {
            visual(ctx, s, "CONTACT") { ok ->
                if (ok) { v.add("CONTACT"); h.postDelayed({ video(ctx, s, acc, v, done) }, 2200) } else fail(ctx, s, "CONTACT", done)
            }
            return
        }
        video(ctx, s, acc, v, done)   // maybe already inside the chat
    }

    private fun video(ctx: Context, s: Skill, acc: AgentAccessibility, v: MutableSet<String>, done: () -> Unit) {
        val w = words(s.videoWords)
        if (w.isNotEmpty() && spec(acc, w)) { h.postDelayed({ confirm(ctx, s, acc, v, done) }, 1800); return }
        visual(ctx, s, "VIDEO") { ok ->
            if (ok) { v.add("VIDEO"); h.postDelayed({ confirm(ctx, s, acc, v, done) }, 1800) } else fail(ctx, s, "VIDEO", done)
        }
    }

    private fun confirm(ctx: Context, s: Skill, acc: AgentAccessibility, v: MutableSet<String>, done: () -> Unit) {
        val w = words(s.confirmWords)
        fun finish() { SkillStore.finishOk(ctx, s.id, v); Store.log(ctx, "  call started via ${s.name}"); done() }
        if (w.isEmpty() || spec(acc, w)) { finish(); return }
        if (!s.tpl["CONFIRM"].isNullOrEmpty()) visual(ctx, s, "CONFIRM") { ok -> if (ok) v.add("CONFIRM"); finish() } else finish()
    }

    private fun visual(ctx: Context, s: Skill, role: String, cb: (Boolean) -> Unit) {
        val acc = AgentAccessibility.inst; val list = s.tpl[role]
        if (acc == null || list.isNullOrEmpty() || Build.VERSION.SDK_INT < 30) { cb(false); return }
        acc.shot { shot ->
            if (shot == null) { cb(false); return@shot }
            Thread {
                var best: Vision.Hit? = null
                for (t in list) {
                    val tb = SkillStore.load(ctx, s, t) ?: continue
                    val hit = Vision.find(shot, tb)
                    if (hit != null && (best == null || hit.score > best!!.score)) best = hit
                }
                val b = best
                h.post { if (b != null && b.score >= 0.80f) { acc.tapPx(b.x.toFloat(), b.y.toFloat()); cb(true) } else cb(false) }
            }.start()
        }
    }

    private fun fail(ctx: Context, s: Skill, role: String, done: () -> Unit) {
        Store.log(ctx, "  ! can't find ${Skill.roleName(role).lowercase()} in ${s.name}")
        Notif.postIntent(ctx, "${s.name} may have updated. Tap to teach me the ${Skill.roleName(role).lowercase()}.",
            Intent(ctx, TeachActivity::class.java).putExtra("skillId", s.id).putExtra("role", role))
        done()
    }
}

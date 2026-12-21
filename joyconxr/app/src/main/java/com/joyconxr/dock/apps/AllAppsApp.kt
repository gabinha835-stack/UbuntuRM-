package com.joyconxr.dock.apps

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.provider.Settings
import com.joyconxr.dock.AppCatalog
import com.joyconxr.dock.Dock
import com.joyconxr.shizuku.ShizukuHelper

/**
 * "Todos os apps": apps do Dayly e todos os apps Android instalados.
 * Abrir um app Android o coloca na tela do celular (o Dayly sai de cena).
 * Com o Shizuku ativo: forçar parada e desinstalação silenciosa; sem ele, a desinstalação usa o diálogo do Android.
 */
class AllAppsApp(
    private val context: Context,
    private val catalog: AppCatalog,
    private val dock: () -> Dock?,
    private val openDockApp: (String) -> Unit,
    private val launcherSettings: () -> Unit
) : com.joyconxr.dock.PanelApp("allapps", "Todos", 0xFF6366F1.toInt(), "T") {

    override val renderIntervalMs: Long = 100L

    private class Item(val key: String, val label: String, val color: Int, val glyph: String,
                       val icon: Bitmap?, val pkg: String?, val system: Boolean)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var tab = 0
    private var scroll = 0f
    private var selected: String? = null
    private var hover = ""
    private var androidItems: List<Item> = emptyList()
    @Volatile private var loading = false
    private var msg = ""
    private var msgAt = 0L
    private var confirm = ""
    private var confirmAt = 0L
    private val hits = LinkedHashMap<String, RectF>()
    private var maxScroll = 0f

    private val cols = 6
    private val cellW = 164f
    private val cellH = 144f
    private val gridTop = 112f

    override fun onStart() { selected = null; scroll = 0f; if (androidItems.isEmpty()) loadAndroid() }

    private fun loadAndroid() {
        if (loading) return
        loading = true
        Thread {
            try {
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val list = pm.queryIntentActivities(intent, 0).mapNotNull { ri ->
                    val ai = ri.activityInfo ?: return@mapNotNull null
                    if (ai.packageName == context.packageName) return@mapNotNull null
                    val label = ri.loadLabel(pm).toString()
                    val bmp = try {
                        val d = ri.loadIcon(pm)
                        val b = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
                        val cv = Canvas(b); d.setBounds(0, 0, 80, 80); d.draw(cv); b
                    } catch (_: Throwable) { null }
                    val sys = (ai.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                    Item("apk:${ai.packageName}", label, 0xFF475569.toInt(), label.take(1).uppercase(), bmp, ai.packageName, sys)
                }.distinctBy { it.key }.sortedBy { it.label.lowercase() }
                androidItems = list
            } catch (_: Throwable) {}
            loading = false
        }.start()
    }

    private fun daylyItems(): List<Item> {
        val d = dock() ?: return emptyList()
        return d.installedApps().filter { it.id != "allapps" }
            .map { Item(it.id, it.name, it.iconColor, it.glyph, null, null, false) }
    }

    private fun items() = if (tab == 0) daylyItems() else androidItems

    private fun say(t: String) { msg = t; msgAt = System.currentTimeMillis() }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        hits.clear()
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 38f; p.color = Color.WHITE
        c.drawText("Todos os apps", 24f, 52f, p); p.isFakeBoldText = false
        btn(c, "tab0", 430f, 14f, 600f, 70f, if (tab == 0) 0xFF4F46E5.toInt() else 0xFF1E293B.toInt(), "DAYLY")
        btn(c, "tab1", 610f, 14f, 800f, 70f, if (tab == 1) 0xFF4F46E5.toInt() else 0xFF1E293B.toInt(), "ANDROID")
        btn(c, "home", 810f, 14f, 1004f, 70f, 0xFF0F766E.toInt(), "LAUNCHER")
        p.textSize = 20f; p.color = 0xFF94A3B8.toInt()
        val shz = when (ShizukuHelper.status()) {
            ShizukuHelper.Status.READY -> "Shizuku: ativo"
            ShizukuHelper.Status.NO_PERMISSION -> "Shizuku: falta permissão"
            else -> "Shizuku: desligado"
        }
        val sel = selected
        val list = items()
        val stripH = if (sel != null) 92f else 0f
        c.drawText(
            if (tab == 1 && loading && androidItems.isEmpty()) "Carregando apps…" else "${list.size} apps  •  $shz", 24f, 94f, p)

        val viewH = h - gridTop - stripH
        val rows = (list.size + cols - 1) / cols
        maxScroll = (rows * cellH - viewH).coerceAtLeast(0f)
        scroll = scroll.coerceIn(0f, maxScroll)
        c.save(); c.clipRect(0f, gridTop, w.toFloat(), gridTop + viewH)
        for ((i, it) in list.withIndex()) {
            val x = 16f + (i % cols) * cellW
            val y = gridTop - scroll + (i / cols) * cellH
            if (y + cellH < gridTop || y > h) continue
            r.set(x + 4f, y + 4f, x + cellW - 4f, y + cellH - 4f)
            val isSel = it.key == sel
            p.color = if (isSel) 0xFF312E81.toInt() else if (hover == "i:" + it.key) 0xFF1E293B.toInt() else 0xFF111A33.toInt()
            c.drawRoundRect(r, 16f, 16f, p)
            val cx = x + cellW / 2f
            if (it.icon != null) c.drawBitmap(it.icon, cx - 40f, y + 14f, null)
            else {
                p.color = it.color; r.set(cx - 38f, y + 16f, cx + 38f, y + 92f); c.drawRoundRect(r, 18f, 18f, p)
                p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 42f
                centerText(c, it.glyph, cx, y + 54f, p); p.isFakeBoldText = false
            }
            p.color = Color.WHITE; p.textSize = 20f
            centerText(c, ellipsize(it.label, 15), cx, y + 114f, p)
            if (catalog.isPinned(it.key)) {
                p.color = 0xFF22C55E.toInt(); c.drawCircle(x + cellW - 18f, y + 18f, 6f, p)
            }
            hits["i:" + it.key] = RectF(x, maxOf(y, gridTop), x + cellW, minOf(y + cellH, gridTop + viewH))
        }
        c.restore()
        if (maxScroll > 0f) {
            p.color = 0x55FFFFFF
            val th = viewH * viewH / (viewH + maxScroll)
            val ty = gridTop + (viewH - th) * (scroll / maxScroll)
            r.set(w - 8f, ty, w - 3f, ty + th); c.drawRoundRect(r, 3f, 3f, p)
        }

        if (sel != null) {
            val it = list.find { x -> x.key == sel }
            val top = h - stripH
            p.color = 0xFF1E1B4B.toInt(); c.drawRect(0f, top, w.toFloat(), h.toFloat(), p)
            if (it == null) { selected = null } else {
                p.color = Color.WHITE; p.textSize = 24f; p.isFakeBoldText = true
                c.drawText(ellipsize(it.label, 16), 20f, top + 40f, p); p.isFakeBoldText = false
                val pinned = catalog.isPinned(it.key)
                var x = 270f
                fun b(id: String, text: String, color: Int, wBtn: Float) {
                    btn(c, id, x, top + 14f, x + wBtn, top + 78f, color, text, small = true); x += wBtn + 10f
                }
                b("open", "ABRIR", 0xFF15803D.toInt(), 120f)
                b("pin", if (pinned) "DESAFIXAR" else "FIXAR NA BARRA", 0xFF4F46E5.toInt(), if (pinned) 150f else 190f)
                if (it.pkg != null) {
                    b("stop", "FORÇAR PARADA", 0xFFB45309.toInt(), 170f)
                    if (!it.system) b("del", if (confirm == it.key && System.currentTimeMillis() - confirmAt < 3000) "CONFIRMAR?" else "DESINSTALAR",
                        0xFFB91C1C.toInt(), 150f)
                    else b("info", "INFO", 0xFF334155.toInt(), 90f)
                }
            }
        }
        if (msg.isNotEmpty() && System.currentTimeMillis() - msgAt < 4000) {
            p.color = 0xEE000000.toInt(); r.set(24f, 100f, 1000f, 140f); c.drawRoundRect(r, 12f, 12f, p)
            p.color = Color.WHITE; p.textSize = 22f; c.drawText(ellipsize(msg, 80), 40f, 128f, p)
        }
    }

    private fun ellipsize(t: String, n: Int) = if (t.length > n) t.take(n - 1) + "…" else t

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String, small: Boolean = false) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 14f, 14f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 14f, 14f, p) }
        p.color = Color.WHITE; p.textSize = if (small) 19f else 22f; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hits[id] = rr
    }

    override fun onScroll(dy: Float) { scroll += dy * 40f }

    override fun onPointer(x: Float, y: Float, action: Int) {
        var h = ""
        // botões da faixa/topo têm prioridade sobre as células
        for ((id, rr) in hits) if (!id.startsWith("i:") && rr.contains(x, y)) { h = id; break }
        if (h.isEmpty()) for ((id, rr) in hits) if (id.startsWith("i:") && rr.contains(x, y)) { h = id; break }
        hover = h
        if (action != DOWN || h.isEmpty()) return
        when {
            h == "tab0" -> { tab = 0; scroll = 0f; selected = null }
            h == "tab1" -> { tab = 1; scroll = 0f; selected = null; if (androidItems.isEmpty()) loadAndroid() }
            h == "home" -> launcherSettings()
            h.startsWith("i:") -> selected = h.substring(2)
            else -> act(h)
        }
    }

    private fun act(id: String) {
        val key = selected ?: return
        val it = items().find { x -> x.key == key } ?: return
        when (id) {
            "open" -> if (it.pkg == null) openDockApp(it.key) else say(if (launch(it.pkg)) "Abrindo ${it.label}…" else "Não consegui abrir ${it.label}.")
            "pin" -> {
                if (it.pkg != null) {
                    if (catalog.isPinned(it.key)) catalog.unpinApk(it.pkg)
                    else catalog.pinApk(it.pkg, it.label)?.let { m -> say(m) }
                } else catalog.togglePin(it.key)?.let { m -> say(m) }
            }
            "info" -> try {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${it.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) { say("Não consegui abrir as informações do app.") }
            "stop" -> shizukuDo(it) { pkg ->
                ShizukuHelper.exec("am", "force-stop", pkg); "Parada forçada: ${it.label}"
            }
            "del" -> {
                if (confirm == it.key && System.currentTimeMillis() - confirmAt < 3000) {
                    confirm = ""
                    if (ShizukuHelper.status() == ShizukuHelper.Status.READY) {
                        shizukuDo(it) { pkg ->
                            val out = ShizukuHelper.exec("pm", "uninstall", pkg)
                            if (out.contains("Success")) { androidItems = androidItems.filter { x -> x.pkg != pkg }; "Desinstalado: ${it.label}" }
                            else "Falhou: " + out.trim().take(60)
                        }
                    } else try {
                        context.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:${it.pkg}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) { say("Não consegui abrir o diálogo de desinstalação.") }
                } else { confirm = it.key; confirmAt = System.currentTimeMillis() }
            }
        }
    }

    private fun shizukuDo(it: Item, job: (String) -> String) {
        val pkg = it.pkg ?: return
        when (ShizukuHelper.status()) {
            ShizukuHelper.Status.READY -> { say("Executando…"); Thread { val m = job(pkg); say(m) }.start() }
            ShizukuHelper.Status.NO_PERMISSION -> {
                say("Aceite a permissão do Shizuku na tela do celular.")
                ShizukuHelper.requestPermission { ok -> say(if (ok) "Permissão concedida. Toque de novo." else "Permissão negada.") }
            }
            else -> say("Shizuku desligado: abra o app Shizuku e inicie o serviço.")
        }
    }

    private fun launch(pkg: String): Boolean {
        return try {
            val i = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
            true
        } catch (_: Throwable) {
            false
        }
    }
}

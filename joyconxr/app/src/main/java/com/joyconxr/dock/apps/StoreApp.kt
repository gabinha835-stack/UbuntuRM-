package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.AppCatalog
import com.joyconxr.dock.PanelApp
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Loja: instala/remove os apps do Dayly e sites (atalhos que abrem no navegador do dock).
 * A lista de sites vem de um arquivo JSON no repositório do projeto (baixada ao abrir; se estiver sem internet
 * usa uma lista pequena embutida) e você também pode adicionar qualquer site pelo endereço.
 * "Instalar" aqui adiciona o app/site ao Dayly; não baixa programas Android.
 */
class StoreApp(
    private val catalog: AppCatalog,
    private val nameOf: (String) -> String,
    private val colorOf: (String) -> Int,
    private val onAddSite: () -> Unit
) : PanelApp("store", "Loja", 0xFF22C55E.toInt(), "L") {

    override val renderIntervalMs: Long = 100L

    private class Site(val name: String, val url: String, val color: Int, val desc: String)

    private val fallback = listOf(
        Site("Wikipédia", "https://pt.wikipedia.org", 0xFF64748B.toInt(), "Enciclopédia livre."),
        Site("OpenStreetMap", "https://www.openstreetmap.org", 0xFF16A34A.toInt(), "Mapas."),
        Site("Excalidraw", "https://excalidraw.com", 0xFF7C3AED.toInt(), "Quadro branco para diagramas.")
    )
    @Volatile private var remote: List<Site>? = null
    @Volatile private var status = "" // "", "baixando", "offline"
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var tab = 0
    private var scroll = 0f
    private var hover = ""
    private var msg = ""
    private var msgAt = 0L
    private val hits = LinkedHashMap<String, RectF>()
    private val rowH = 84f
    private val top = 120f
    private var contentH = 0f

    override fun onStart() { scroll = 0f; fetch() }

    private fun fetch() {
        if (status == "baixando") return
        status = "baixando"
        Thread {
            try {
                val c = URL(CATALOG_URL).openConnection() as HttpURLConnection
                c.connectTimeout = 6000; c.readTimeout = 6000
                val txt = c.inputStream.bufferedReader().use { it.readText() }
                val ja = JSONArray(txt)
                remote = (0 until ja.length()).map { i ->
                    val o = ja.getJSONObject(i)
                    Site(o.getString("name"), o.getString("url"),
                        try { Color.parseColor(o.optString("color", "#3B82F6")) } catch (_: Exception) { 0xFF3B82F6.toInt() },
                        o.optString("desc", ""))
                }
                status = ""
            } catch (_: Throwable) { status = "offline" }
        }.start()
    }

    private fun sites(): List<Site> = remote ?: fallback

    private fun say(t: String) { msg = t; msgAt = System.currentTimeMillis() }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        hits.clear()
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 38f; p.color = Color.WHITE
        c.drawText("Loja", 24f, 52f, p); p.isFakeBoldText = false
        btn(c, "tab0", 200f, 14f, 400f, 70f, if (tab == 0) 0xFF16A34A.toInt() else 0xFF1E293B.toInt(), "APPS")
        btn(c, "tab1", 410f, 14f, 610f, 70f, if (tab == 1) 0xFF16A34A.toInt() else 0xFF1E293B.toInt(), "SITES")
        if (tab == 1) btn(c, "add", 700f, 14f, 1004f, 70f, 0xFF2563EB.toInt(), "+ ADICIONAR SITE")
        p.textSize = 20f; p.color = 0xFF94A3B8.toInt()
        c.drawText(
            if (tab == 0) "Instalado aparece em Todos os apps. Fixe na barra por lá."
            else when (status) { "baixando" -> "Baixando a lista de sites…"; "offline" -> "Sem conexão: lista embutida."; else -> "Lista online + seus sites." },
            24f, 102f, p)

        val rows = ArrayList<Triple<String, String, String>>()  // id, nome, descrição
        val colors = HashMap<String, Int>()
        if (tab == 0) {
            for (m in catalog.metas) {
                rows.add(Triple(m.id, nameOf(m.id), m.category + " — " + m.desc)); colors[m.id] = colorOf(m.id)
            }
        } else {
            for (s in sites()) { rows.add(Triple("site:" + s.url, s.name, s.desc)); colors["site:" + s.url] = s.color }
            for (e in catalog.web) if (sites().none { it.url == e.url }) {
                rows.add(Triple(e.id, e.name, "Seu site: " + e.url.substringAfter("//").take(40))); colors[e.id] = e.color
            }
        }
        contentH = rows.size * rowH
        val viewH = h - top - 6f
        scroll = scroll.coerceIn(0f, (contentH - viewH).coerceAtLeast(0f))
        c.save(); c.clipRect(0f, top, w.toFloat(), h.toFloat())
        var y = top - scroll
        for ((id, name, desc) in rows) {
            if (y + rowH > top && y < h) drawRow(c, id, name, desc, colors[id] ?: 0xFF475569.toInt(), y)
            y += rowH
        }
        c.restore()
        if (msg.isNotEmpty() && System.currentTimeMillis() - msgAt < 3500) {
            p.color = 0xEE000000.toInt(); r.set(24f, h - 60f, 1000f, h - 14f); c.drawRoundRect(r, 12f, 12f, p)
            p.color = Color.WHITE; p.textSize = 22f; p.textAlign = Paint.Align.LEFT; c.drawText(msg.take(85), 40f, h - 29f, p)
        }
    }

    private fun drawRow(c: Canvas, id: String, name: String, desc: String, color: Int, y: Float) {
        p.color = 0xFF111A33.toInt(); r.set(16f, y + 4f, 1008f, y + rowH - 4f); c.drawRoundRect(r, 14f, 14f, p)
        p.color = color; r.set(30f, y + 14f, 86f, y + 70f); c.drawRoundRect(r, 14f, 14f, p)
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 30f
        centerText(c, name.take(1).uppercase(), 58f, y + 42f, p)
        p.textAlign = Paint.Align.LEFT; p.textSize = 26f
        c.drawText(name.take(24), 104f, y + 36f, p); p.isFakeBoldText = false
        p.textSize = 18f; p.color = 0xFFB8C4E0.toInt(); c.drawText(desc.take(64), 104f, y + 64f, p)
        val meta = catalog.metas.find { it.id == id }
        val (label, col) = when {
            meta != null && !meta.removable -> "DO SISTEMA" to 0xFF334155.toInt()
            meta != null -> if (catalog.isInstalled(id)) "REMOVER" to 0xFFB91C1C.toInt() else "INSTALAR" to 0xFF15803D.toInt()
            id.startsWith("site:") -> if (catalog.hasWeb(id.removePrefix("site:"))) "REMOVER" to 0xFFB91C1C.toInt() else "INSTALAR" to 0xFF15803D.toInt()
            else -> "REMOVER" to 0xFFB91C1C.toInt()
        }
        val rr = RectF(820f, y + 16f, 996f, y + rowH - 16f)
        p.color = col; c.drawRoundRect(rr, 12f, 12f, p)
        if (hover == id) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 12f, 12f, p) }
        p.color = Color.WHITE; p.textSize = 20f; p.isFakeBoldText = true
        centerText(c, label, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        if (label != "DO SISTEMA") hits[id] = rr
    }

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 14f, 14f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 14f, 14f, p) }
        p.color = Color.WHITE; p.textSize = 22f; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hits[id] = rr
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        var h = ""
        for ((id, rr) in hits) {
            if (!rr.contains(x, y)) continue
            val isTop = id == "tab0" || id == "tab1" || id == "add"
            if (!isTop && y < top) continue
            h = id; break
        }
        hover = h
        if (action != DOWN || h.isEmpty()) return
        when {
            h == "tab0" -> { tab = 0; scroll = 0f }
            h == "tab1" -> { tab = 1; scroll = 0f }
            h == "add" -> onAddSite()
            h.startsWith("site:") -> {
                val url = h.removePrefix("site:")
                if (catalog.hasWeb(url)) { catalog.web.find { it.url == url }?.let { catalog.removeWeb(it.id) }; say("Site removido.") }
                else { val s = sites().find { it.url == url } ?: return; catalog.addWeb(s.name, s.url, s.color); say("${s.name} instalado. Abra em Todos os apps.") }
            }
            h.startsWith("web:") -> { catalog.removeWeb(h); say("Site removido.") }
            else -> {
                if (catalog.isInstalled(h)) { catalog.uninstall(h); say("${nameOf(h)} removido do dock.") }
                else { catalog.install(h); say("${nameOf(h)} instalado. Abra em Todos os apps.") }
            }
        }
    }

    override fun onScroll(dy: Float) { scroll += dy * 40f }

    companion object {
        const val CATALOG_URL = "https://raw.githubusercontent.com/gabinha835-stack/UbuntuRM-/joyconxr/joyconxr/store/catalog.json"
    }
}

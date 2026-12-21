package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Paint
import com.joyconxr.dock.PanelApp
import com.joyconxr.dock.WebEntry

/** Atalho de site: usa o navegador do dock já aberto e carrega o endereço. */
class WebShortcutApp(private val e: WebEntry, private val browser: BrowserApp) :
    PanelApp(e.id, e.name, e.color, e.name.trim().take(1).uppercase().ifEmpty { "W" }) {
    override val renderIntervalMs: Long get() = browser.renderIntervalMs
    override fun onStart() { browser.onStart(); browser.openUrl(e.url) }
    override fun onStop() { browser.onStop() }
    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) = browser.render(c, w, h, dtMs)
    override fun onPointer(x: Float, y: Float, action: Int) = browser.onPointer(x, y, action)
    override fun onScroll(dy: Float) = browser.onScroll(dy)
}

/** Atalho de app Android na barra: ao tocar, abre o app (o Dayly sai de cena). */
class AndroidShortcutApp(
    private val pkg: String, private val label: String,
    private val launch: (String) -> Boolean
) : PanelApp("apk:$pkg", label, 0xFF475569.toInt(), label.trim().take(1).uppercase().ifEmpty { "?" }) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var msg = ""
    override fun onStart() { msg = if (launch(pkg)) "Abrindo $label…" else "Não consegui abrir $label." }
    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0F172A.toInt())
        p.color = 0xFFFFFFFF.toInt(); p.textSize = 36f
        centerText(c, msg, w / 2f, h / 2f, p)
    }
}

package com.joyconxr.dock

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.SystemClock

/**
 * Dock com barra de apps e uma janela ativa. Os apps desenham em bitmaps na thread de UI;
 * o renderer OpenGL só lê as texturas ([windowSurface], [barSurface]) e envia eventos de ponteiro.
 */
class Dock(initialApps: List<PanelApp>, private val ui: Handler) {

    /** Todos os apps conhecidos (inclui atalhos criados depois). Só os "instalados" aparecem no sistema. */
    private val apps = java.util.concurrent.CopyOnWriteArrayList(initialApps)
    @Volatile var installed: Set<String> = initialApps.map { it.id }.toSet()
    /** ids fixados na barra (no máximo [MAX_BAR]). */
    @Volatile var pinned: List<String> = emptyList()

    private fun barApps(): List<PanelApp> = pinned.mapNotNull { id -> apps.find { it.id == id && it.id in installed } }.take(MAX_BAR)

    fun appById(id: String): PanelApp? = apps.find { it.id == id }
    fun installedApps(): List<PanelApp> = apps.filter { it.id in installed }

    fun addApp(app: PanelApp) { ui.post { if (apps.none { it.id == app.id }) apps.add(app) } }
    fun removeApp(id: String) {
        ui.post {
            val i = apps.indexOfFirst { it.id == id }
            if (i < 0) return@post
            if (i == active) { apps[i].onStop(); active = -1 } else if (i < active) active--
            apps.removeAt(i)
        }
    }
    /** Abre o app com este id, sem mexer na visibilidade (chamar na thread de UI). */
    fun openId(id: String) { ui.post { val i = apps.indexOfFirst { it.id == id }; if (i >= 0) open(i) } }

    val windowSurface = PanelSurface(DockLayout.WIN_PX_W, DockLayout.WIN_PX_H)
    val barSurface = PanelSurface(DockLayout.BAR_PX_W, DockLayout.BAR_PX_H)

    @Volatile var visible = false
    @Volatile private var active = -1
    @Volatile private var hover = -1

    private var running = false
    private var lastWinMs = 0L

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val icon = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rect = RectF()

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            if (visible) {
                renderBar()
                renderWindow(SystemClock.uptimeMillis())
            }
            ui.postDelayed(this, 50)
        }
    }

    fun start() {
        if (running) return
        running = true
        ui.post(tick)
    }

    fun stop() {
        running = false
        ui.removeCallbacks(tick)
        apps.forEach { it.release() }
    }

    fun toggle() { visible = !visible }

    fun open(index: Int) {
        if (index !in apps.indices) return
        if (index == active && !apps[index].id.startsWith("apk:")) return
        apps.getOrNull(active)?.onStop()
        active = index
        lastWinMs = 0L
        apps[index].onStart()
    }

    // ---------------- entrada (chamada pelo renderer; processada na thread de UI)

    fun postPointer(target: Int, x: Float, y: Float, action: Int) {
        ui.post { pointer(target, x, y, action) }
    }

    /** Abre o app com este id e mostra o dock (chamado pelo renderer ao apertar o botão do ponteiro). */
    fun postOpenApp(id: String) {
        ui.post {
            val i = apps.indexOfFirst { it.id == id }
            if (i >= 0) open(i)
            visible = true
        }
    }

    fun postScroll(dy: Float) {
        ui.post { apps.getOrNull(active)?.onScroll(dy) }
    }

    private fun pointer(target: Int, x: Float, y: Float, action: Int) {
        when (target) {
            TARGET_BAR -> {
                val i = iconAt(x, y)
                if (action == PanelApp.HOVER || action == PanelApp.MOVE) hover = i
                if (action == PanelApp.DOWN && i >= 0) barApps().getOrNull(i)?.let { a -> open(apps.indexOf(a)) }
            }
            TARGET_WINDOW -> {
                hover = -1
                apps.getOrNull(active)?.onPointer(x, y, action)
            }
            else -> hover = -1
        }
    }

    // ---------------- layout da barra

    private fun iconRect(i: Int, out: RectF) {
        val n = barApps().size
        val total = n * ICON + (n - 1) * GAP
        val x0 = (DockLayout.BAR_PX_W - total) / 2f
        val left = x0 + i * (ICON + GAP)
        out.set(left, 16f, left + ICON, 16f + ICON)
    }

    private fun iconAt(x: Float, y: Float): Int {
        val r = RectF()
        for (i in barApps().indices) {
            iconRect(i, r)
            if (x >= r.left && x <= r.right && y >= 0f && y <= DockLayout.BAR_PX_H) return i
        }
        return -1
    }

    // ---------------- desenho

    private fun renderBar() {
        barSurface.produce { c ->
            bg.color = 0xDD111827.toInt()
            rect.set(0f, 0f, DockLayout.BAR_PX_W.toFloat(), DockLayout.BAR_PX_H.toFloat())
            c.drawRoundRect(rect, 40f, 40f, bg)

            for ((i, app) in barApps().withIndex()) {
                iconRect(i, rect)
                val lit = i == hover || apps.indexOf(app) == active
                icon.color = if (lit) brighten(app.iconColor) else app.iconColor
                c.drawRoundRect(rect, 26f, 26f, icon)

                text.textSize = 56f
                text.isFakeBoldText = true
                PanelApp.centerText(c, app.glyph, rect.centerX(), rect.centerY(), text)

                text.textSize = 22f
                text.isFakeBoldText = false
                PanelApp.centerText(c, app.name, rect.centerX(), 160f, text)

                if (apps.indexOf(app) == active) {
                    icon.color = Color.WHITE
                    c.drawCircle(rect.centerX(), 182f, 4f, icon)
                }
            }
        }
    }

    private fun renderWindow(now: Long) {
        val app = apps.getOrNull(active)
        val interval = app?.renderIntervalMs ?: 250L
        if (now - lastWinMs < interval) return
        val dt = if (lastWinMs == 0L) interval else now - lastWinMs
        lastWinMs = now
        windowSurface.produce { c ->
            if (app == null) drawWelcome(c) else app.render(c, DockLayout.WIN_PX_W, DockLayout.WIN_PX_H, dt)
        }
    }

    private fun drawWelcome(c: Canvas) {
        val w = DockLayout.WIN_PX_W.toFloat()
        val h = DockLayout.WIN_PX_H.toFloat()
        bg.shader = LinearGradient(0f, 0f, w, h, 0xFF1E1B4B.toInt(), 0xFF0F172A.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(0f, 0f, w, h), 28f, 28f, bg)
        bg.shader = null
        text.textSize = 64f
        text.isFakeBoldText = true
        PanelApp.centerText(c, "Dayly", w / 2f, h / 2f - 50f, text)
        text.isFakeBoldText = false
        text.textSize = 28f
        PanelApp.centerText(c, "Aponte para um app na barra abaixo e use o gatilho (ZR / ZL)", w / 2f, h / 2f + 20f, text)
        text.textSize = 24f
        PanelApp.centerText(c, "MINUS / PLUS ou botão DOCK esconde e mostra este painel", w / 2f, h / 2f + 64f, text)
    }

    private fun brighten(color: Int): Int {
        val r = (Color.red(color) + 50).coerceAtMost(255)
        val g = (Color.green(color) + 50).coerceAtMost(255)
        val b = (Color.blue(color) + 50).coerceAtMost(255)
        return Color.rgb(r, g, b)
    }

    companion object {
        const val TARGET_NONE = 0
        const val TARGET_WINDOW = 1
        const val TARGET_BAR = 2
        private const val ICON = 112f
        private const val GAP = 32f
        const val MAX_BAR = 7
    }
}

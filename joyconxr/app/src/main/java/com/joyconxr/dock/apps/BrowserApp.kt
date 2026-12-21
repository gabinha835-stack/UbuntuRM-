package com.joyconxr.dock.apps

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.joyconxr.dock.PanelApp

/**
 * Navegador: um WebView real (1024x512) é desenhado num bitmap e mostrado no painel 3D.
 * Cliques/arrastos do ponteiro viram toques no WebView. Há barra de ferramentas e um
 * teclado virtual desenhado aqui (campos de texto DENTRO das páginas ainda não recebem digitação).
 *
 * O WebView precisa estar anexado à janela para renderizar: fica atrás da superfície OpenGL.
 */
class BrowserApp(
    private val context: Context,
    private val host: FrameLayout
) : PanelApp("browser", "Navegador", 0xFF3B82F6.toInt(), "N") {

    override val renderIntervalMs: Long = 120L

    private var web: WebView? = null
    private var kb = false
    private val typed = StringBuilder()
    private var downTime = 0L

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    private class Key(val rect: RectF, val label: String, val value: String)
    private val keys: List<Key> by lazy { buildKeys() }

    private val startHtml = """
        <html><head><meta name="viewport" content="width=device-width, initial-scale=1">
        <style>
        body{margin:0;background:#0f172a;color:#e5e7eb;font-family:sans-serif;padding:24px}
        h1{font-size:28px;margin:0 0 16px}
        a{display:inline-block;margin:8px;padding:18px 26px;border-radius:14px;background:#1e293b;color:#93c5fd;text-decoration:none;font-size:22px}
        </style></head><body>
        <h1>Início</h1>
        <a href="https://duckduckgo.com">DuckDuckGo</a>
        <a href="https://pt.wikipedia.org">Wikipédia</a>
        <a href="https://www.google.com">Google</a>
        <a href="https://www.youtube.com">YouTube</a>
        <a href="https://github.com">GitHub</a>
        <a href="https://www.openstreetmap.org">Mapas (OSM)</a>
        <a href="https://news.ycombinator.com">Hacker News</a>
        </body></html>
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onStart() {
        val existing = web
        if (existing != null) { existing.onResume(); return }
        val w = WebView(context)
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.useWideViewPort = true
        w.settings.loadWithOverviewMode = true
        w.setBackgroundColor(Color.WHITE)
        w.webViewClient = WebViewClient()
        host.addView(w, 0, FrameLayout.LayoutParams(WV_W, WV_H))
        w.loadDataWithBaseURL("https://start.local/", startHtml, "text/html", "utf-8", null)
        web = w
    }

    override fun onStop() { web?.onPause() }

    /** Abre o endereço no WebView (atalhos de sites do dock). */
    fun openUrl(u: String) { web?.loadUrl(u) }

    override fun release() {
        web?.let { host.removeView(it); it.destroy() }
        web = null
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(Color.WHITE)
        val wv = web
        if (wv != null) {
            c.save()
            c.translate(0f, TB)
            wv.draw(c)
            c.restore()
        }

        // barra de ferramentas
        paint.color = 0xFF1F2937.toInt()
        c.drawRect(0f, 0f, w.toFloat(), TB, paint)
        paint.textSize = 28f
        paint.color = Color.WHITE
        for ((i, label) in listOf("<", ">", "R", "H").withIndex()) {
            centerIn(c, label, i * 64f + 32f, TB / 2f)
        }
        paint.color = if (kb) 0xFF3B82F6.toInt() else 0xFF374151.toInt()
        r.set(264f, 10f, 352f, TB - 10f)
        c.drawRoundRect(r, 12f, 12f, paint)
        paint.color = Color.WHITE
        paint.textSize = 24f
        centerIn(c, "ABC", 308f, TB / 2f)

        r.set(364f, 10f, w - 12f, TB - 10f)
        paint.color = 0xFF0B1220.toInt()
        c.drawRoundRect(r, 12f, 12f, paint)
        paint.color = Color.WHITE
        paint.textSize = 24f
        val shown = if (kb) typed.toString() + "|" else (wv?.url ?: "").take(70)
        c.drawText(shown, 378f, TB / 2f - (paint.ascent() + paint.descent()) / 2f, paint)

        if (kb) drawKeyboard(c, w)
    }

    private fun centerIn(c: Canvas, s: String, cx: Float, cy: Float) =
        centerText(c, s, cx, cy, paint)

    private fun drawKeyboard(c: Canvas, w: Int) {
        paint.color = 0xF0111827.toInt()
        c.drawRect(0f, KB_TOP, w.toFloat(), 576f, paint)
        paint.textSize = 28f
        for (k in keys) {
            paint.color = 0xFF374151.toInt()
            r.set(k.rect.left + 3f, k.rect.top + 3f, k.rect.right - 3f, k.rect.bottom - 3f)
            c.drawRoundRect(r, 10f, 10f, paint)
            paint.color = Color.WHITE
            centerText(c, k.label, k.rect.centerX(), k.rect.centerY(), paint)
        }
    }

    private fun buildKeys(): List<Key> {
        val out = ArrayList<Key>()
        val rows = listOf("1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm.-")
        val unit = 1024f / 10f
        for ((ri, row) in rows.withIndex()) {
            val offset = if (ri >= 2) unit / 2f else 0f
            for ((ci, ch) in row.withIndex()) {
                val left = offset + ci * unit
                val top = KB_TOP + ri * KEY_H
                out += Key(RectF(left, top, left + unit, top + KEY_H), ch.toString(), ch.toString())
            }
        }
        // linha de ações: .com(1.5) /(1) espaço(4) DEL(1.5) IR(2) = 10 unidades
        val top = KB_TOP + 4 * KEY_H
        var x = 0f
        fun add(units: Float, label: String, value: String) {
            out += Key(RectF(x, top, x + units * unit, top + KEY_H), label, value)
            x += units * unit
        }
        add(1.5f, ".com", ".com")
        add(1f, "/", "/")
        add(4f, "espaço", " ")
        add(1.5f, "DEL", "\b")
        add(2f, "IR", "\n")
        return out
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        if (action == HOVER) return

        if (kb && y >= KB_TOP) {
            if (action == DOWN) {
                keys.firstOrNull { it.rect.contains(x, y) }?.let { press(it.value) }
            }
            return
        }
        if (y < TB) {
            if (action == DOWN) toolbarTap(x)
            return
        }
        val wv = web ?: return
        val now = SystemClock.uptimeMillis()
        if (action == DOWN) downTime = now
        val act = when (action) {
            DOWN -> MotionEvent.ACTION_DOWN
            MOVE -> MotionEvent.ACTION_MOVE
            UP -> MotionEvent.ACTION_UP
            else -> return
        }
        val ev = MotionEvent.obtain(downTime, now, act, x, y - TB, 0)
        wv.dispatchTouchEvent(ev)
        ev.recycle()
    }

    override fun onScroll(dy: Float) {
        web?.scrollBy(0, dy.toInt())
    }

    private fun toolbarTap(x: Float) {
        val wv = web
        when {
            x < 64f -> if (wv?.canGoBack() == true) wv.goBack()
            x < 128f -> if (wv?.canGoForward() == true) wv.goForward()
            x < 192f -> wv?.reload()
            x < 256f -> wv?.loadDataWithBaseURL("https://start.local/", startHtml, "text/html", "utf-8", null)
            x in 264f..352f -> { kb = !kb; if (kb) typed.clear() }
        }
    }

    private fun press(value: String) {
        when (value) {
            "\b" -> if (typed.isNotEmpty()) typed.deleteCharAt(typed.length - 1)
            "\n" -> { go(typed.toString()); kb = false }
            else -> typed.append(value)
        }
    }

    private fun go(input: String) {
        val t = input.trim()
        if (t.isEmpty()) return
        val url = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            !t.contains(' ') && t.contains('.') -> "https://$t"
            else -> "https://duckduckgo.com/?q=" + Uri.encode(t)
        }
        web?.loadUrl(url)
    }

    companion object {
        private const val TB = 64f
        private const val WV_W = 1024
        private const val WV_H = 512
        private const val KEY_H = 56f
        private const val KB_TOP = 576f - 5 * KEY_H
    }
}

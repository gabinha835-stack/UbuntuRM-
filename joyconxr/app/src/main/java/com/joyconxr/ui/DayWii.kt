package com.joyconxr.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * DayWII: tela inicial na TV para jogar com o corpo. Visual próprio: "portais" em arco sobre uma aurora
 * em movimento, cursor com rastro e barra de estado de vidro. O ponteiro vem do giroscópio do celular
 * (apontar como um controle remoto) e o clique é um toque na tela escura do celular.
 * Desenhar e tratar cliques acontece na thread GL (só [draw]); o resto são campos voláteis.
 */
class DayWii {
    @Volatile var active = false
    /** 0 = menu, 1 = jogando. */
    @Volatile var screen = 0
    @Volatile var curX = 0.5f
    @Volatile var curY = 0.5f
    @Volatile var clickReq = false
    @Volatile var recenterReq = false
    @Volatile var level = 1
    @Volatile var bodyOk = false
    /** Há braço (Dayly Body) ou Joy-Con com orientação apontando. */
    @Volatile var pointerOk = false
    private val histT = LongArray(16)
    private val histI = IntArray(16) { -1 }
    private var histN = 0
    /** Chamado na thread GL: id do portal ("saber", "tennis", "shoot", "fruits", "body"). */
    @Volatile var onLaunch: ((String) -> Unit)? = null

    private class Tile(val id: String, val title: String, val cap: String, val color: Int)
    private val tiles = listOf(
        Tile("saber", "Beat Saber", "dois sabres, no ritmo", 0xFF8B5CF6.toInt()),
        Tile("tennis", "Tênis de Mesa", "raquete e reflexo", 0xFF22C55E.toInt()),
        Tile("shoot", "Tiro ao Alvo", "pistola nas duas mãos", 0xFFEF4444.toInt()),
        Tile("fruits", "Ninja de Frutas", "corte tudo", 0xFFF97316.toInt()),
        Tile("body", "Calibrar Corpo", "fique de frente", 0xFF06B6D4.toInt())
    )
    private val hover = FloatArray(tiles.size)
    private var hoverIdx = -1
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val path = Path()
    private var last = 0L
    private var tt = 0f
    private val trail = Array(10) { floatArrayOf(0.5f, 0.5f) }
    private var trailI = 0
    private var trailT = 0f
    private val levels = listOf("Fácil", "Normal", "Difícil")

    private fun tilePos(i: Int, w: Int, h: Int, out: FloatArray) {
        val par = (curX - 0.5f) * 18f * (1f + (i - 2) * 0.15f)
        out[0] = w * (0.15f + 0.175f * i) + par
        val d = (i - 2).toFloat()
        out[1] = h * 0.47f + h * 0.05f * d * d * 0.8f + sin(tt * 1.3f + i) * 4f
    }

    private fun chipRect(i: Int, w: Int, h: Int, out: RectF) {
        val x0 = w * 0.30f + i * w * 0.115f
        out.set(x0, h * 0.875f, x0 + w * 0.105f, h * 0.945f)
    }

    private fun recenterRect(w: Int, h: Int, out: RectF) = out.set(w * 0.66f, h * 0.875f, w * 0.77f, h * 0.945f)

    fun draw(c: Canvas, w: Int, h: Int) {
        val now = SystemClock.uptimeMillis()
        val dt = if (last == 0L) 0.033f else ((now - last) / 1000f).coerceIn(0f, 0.1f)
        last = now; tt += dt
        val cx = curX.coerceIn(0f, 1f) * w; val cy = curY.coerceIn(0f, 1f) * h

        // fundo + aurora
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xFF060A1C.toInt(), 0xFF1A0F3A.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        val blobs = arrayOf(floatArrayOf(0.2f, 0.25f, 0f, 0.9f), floatArrayOf(0.75f, 0.2f, 0f, 1.2f), floatArrayOf(0.55f, 0.8f, 0f, 0.7f))
        val blobCol = intArrayOf(0xFF22D3EE.toInt(), 0xFFA855F7.toInt(), 0xFFEC4899.toInt())
        for ((k, b) in blobs.withIndex()) {
            val bx = w * (b[0] + 0.08f * sin(tt * 0.35f * b[3] + k * 2f)); val by = h * (b[1] + 0.07f * cos(tt * 0.3f * b[3] + k))
            val col = blobCol[k]
            p.shader = RadialGradient(bx, by, w * 0.42f, (col and 0x00FFFFFF) or 0x55000000, 0x00000000, Shader.TileMode.CLAMP)
            c.drawCircle(bx, by, w * 0.42f, p)
        }
        p.shader = null

        // título
        p.style = Paint.Style.FILL; p.color = Color.WHITE; p.isFakeBoldText = true; p.textAlign = Paint.Align.LEFT
        p.textSize = h * 0.095f
        c.drawText("Day", w * 0.06f, h * 0.15f, p)
        val dayW = p.measureText("Day")
        p.color = 0xFF67E8F9.toInt(); c.drawText("WII", w * 0.06f + dayW, h * 0.15f, p)
        p.isFakeBoldText = false; p.textSize = h * 0.035f; p.color = 0xAAC7D2FE.toInt()
        c.drawText("mexa o corpo, jogue na TV", w * 0.065f, h * 0.20f, p)

        // portais
        val pos = FloatArray(2)
        var hi = -1
        val baseR = h * 0.125f
        for (i in tiles.indices) {
            tilePos(i, w, h, pos)
            val dx = cx - pos[0]; val dy = cy - pos[1]
            val lim = if (i == hoverIdx) 2.0f else 1.3f      // histerese: quem já está em foco é mais difícil de perder
            if (dx * dx + dy * dy < baseR * baseR * lim) hi = i
        }
        hoverIdx = hi
        // histórico do portal sob o cursor: o clique usa o de ~150 ms antes, porque apertar o gatilho balança a mão
        histT[histN % histT.size] = now; histI[histN % histT.size] = hi; histN++
        for (i in tiles.indices) {
            hover[i] += ((if (i == hi) 1f else 0f) - hover[i]) * (1f - Math.exp(-dt * 12.0).toFloat())
            tilePos(i, w, h, pos)
            drawTile(c, tiles[i], pos[0], pos[1], baseR * (1f + 0.22f * hover[i]), hover[i], i)
        }

        // barra de estado
        rect.set(w * 0.06f, h * 0.86f, w * 0.94f, h * 0.96f)
        p.color = 0x33FFFFFF; c.drawRoundRect(rect, h * 0.05f, h * 0.05f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = 0x44FFFFFF; c.drawRoundRect(rect, h * 0.05f, h * 0.05f, p)
        p.style = Paint.Style.FILL
        p.color = if (bodyOk) 0xFF4ADE80.toInt() else 0xFFFBBF24.toInt()
        c.drawCircle(w * 0.085f, h * 0.91f, h * 0.014f, p)
        p.color = Color.WHITE; p.textSize = h * 0.032f; p.textAlign = Paint.Align.LEFT
        c.drawText(if (bodyOk) "corpo conectado" else "aguardando o Dayly Body", w * 0.10f, h * 0.921f, p)
        for (i in levels.indices) {
            chipRect(i, w, h, rect)
            val on = i == level
            p.color = if (on) 0xFF67E8F9.toInt() else 0x33FFFFFF
            c.drawRoundRect(rect, h * 0.035f, h * 0.035f, p)
            p.color = if (on) 0xFF0B1020.toInt() else Color.WHITE; p.textAlign = Paint.Align.CENTER
            c.drawText(levels[i], rect.centerX(), rect.centerY() + p.textSize * 0.35f, p)
        }
        recenterRect(w, h, rect)
        p.color = 0x33FFFFFF; c.drawRoundRect(rect, h * 0.035f, h * 0.035f, p)
        p.color = Color.WHITE; c.drawText("Recentrar", rect.centerX(), rect.centerY() + p.textSize * 0.35f, p)
        val cal = java.util.Calendar.getInstance()
        p.textAlign = Paint.Align.RIGHT; p.textSize = h * 0.04f
        c.drawText("%02d:%02d".format(cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE)), w * 0.92f, h * 0.924f, p)
        p.textAlign = Paint.Align.CENTER; p.textSize = h * 0.028f
        p.color = if (pointerOk) 0x99C7D2FE.toInt() else 0xFFFBBF24.toInt()
        c.drawText(if (pointerOk) "aponte com o braço ou o Joy-Con · ZR escolhe (ou um empurrão da mão)"
            else "sem braço nem Joy-Con detectado: ligue o Dayly Body ou conecte o Joy-Con", w * 0.5f, h * 0.835f, p)

        // cursor com rastro
        trailT += dt
        if (trailT > 0.025f) { trailT = 0f; trail[trailI][0] = curX; trail[trailI][1] = curY; trailI = (trailI + 1) % trail.size }
        for (k in trail.indices) {
            val t = trail[(trailI + k) % trail.size]
            val a = (k + 1f) / trail.size
            p.color = ((a * 70f).toInt() shl 24) or 0x67E8F9
            c.drawCircle(t[0] * w, t[1] * h, h * 0.012f * a + 2f, p)
        }
        p.shader = RadialGradient(cx, cy, h * 0.06f, 0x6667E8F9, 0x0067E8F9, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, h * 0.06f, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = Color.WHITE
        c.drawCircle(cx, cy, h * 0.022f * (1f + 0.15f * sin(tt * 6f)), p)
        p.style = Paint.Style.FILL; c.drawCircle(cx, cy, h * 0.006f, p)

        // clique
        if (clickReq) {
            clickReq = false
            var target = hoverIdx
            var best = -1L
            for (k in 0 until minOf(histN, histT.size)) {
                val t0 = histT[k]
                if (t0 <= now - 150 && t0 > best && histI[k] >= 0) { best = t0; target = histI[k] }
            }
            if (target >= 0) onLaunch?.invoke(tiles[target].id)
            else {
                for (i in levels.indices) { chipRect(i, w, h, rect); if (rect.contains(cx, cy)) level = i }
                recenterRect(w, h, rect); if (rect.contains(cx, cy)) recenterReq = true
            }
        }
    }

    private fun drawTile(c: Canvas, t: Tile, x: Float, y: Float, r: Float, hv: Float, idx: Int) {
        val col = t.color
        // brilho
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(x, y, r * (1.5f + 0.3f * hv), (col and 0x00FFFFFF) or ((60 + 90 * hv).toInt() shl 24), 0x00000000, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r * (1.5f + 0.3f * hv), p); p.shader = null
        // corpo
        p.shader = RadialGradient(x - r * 0.3f, y - r * 0.35f, r * 1.3f, lighten(col), darken(col), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f + 3f * hv; p.color = 0x55FFFFFF + ((hv * 120).toInt() shl 24)
        c.drawCircle(x, y, r, p)
        // anel girando ao passar o cursor
        if (hv > 0.05f) {
            p.strokeWidth = 4f; p.color = ((hv * 230).toInt() shl 24) or 0xFFFFFF
            rect.set(x - r * 1.12f, y - r * 1.12f, x + r * 1.12f, y + r * 1.12f)
            c.drawArc(rect, tt * 120f + idx * 40f, 70f, false, p)
            c.drawArc(rect, tt * 120f + idx * 40f + 180f, 70f, false, p)
        }
        p.style = Paint.Style.FILL
        glyph(c, t.id, x, y, r)
        // nome
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textAlign = Paint.Align.CENTER
        p.textSize = r * (0.30f + 0.04f * hv)
        c.drawText(t.title, x, y + r * 1.55f, p)
        p.isFakeBoldText = false; p.textSize = r * 0.21f; p.color = ((120 + 120 * hv).toInt() shl 24) or 0xC7D2FE
        c.drawText(t.cap, x, y + r * 1.85f, p)
    }

    private fun glyph(c: Canvas, id: String, x: Float, y: Float, r: Float) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.color = Color.WHITE; p.strokeWidth = r * 0.085f
        when (id) {
            "saber" -> {
                p.color = 0xFFFCA5A5.toInt(); c.drawLine(x - r * 0.45f, y + r * 0.45f, x + r * 0.15f, y - r * 0.55f, p)
                p.color = 0xFF93C5FD.toInt(); c.drawLine(x + r * 0.45f, y + r * 0.45f, x - r * 0.15f, y - r * 0.55f, p)
            }
            "tennis" -> {
                c.drawCircle(x - r * 0.1f, y - r * 0.08f, r * 0.34f, p)
                c.drawLine(x + r * 0.14f, y + r * 0.16f, x + r * 0.42f, y + r * 0.46f, p)
                p.style = Paint.Style.FILL; c.drawCircle(x + r * 0.4f, y - r * 0.38f, r * 0.09f, p)
            }
            "shoot" -> {
                c.drawCircle(x, y, r * 0.38f, p)
                c.drawLine(x - r * 0.55f, y, x - r * 0.22f, y, p); c.drawLine(x + r * 0.22f, y, x + r * 0.55f, y, p)
                c.drawLine(x, y - r * 0.55f, x, y - r * 0.22f, p); c.drawLine(x, y + r * 0.22f, x, y + r * 0.55f, p)
                p.style = Paint.Style.FILL; c.drawCircle(x, y, r * 0.06f, p)
            }
            "fruits" -> {
                p.style = Paint.Style.FILL; p.color = 0xFFFFF7ED.toInt(); c.drawCircle(x - r * 0.05f, y + r * 0.08f, r * 0.34f, p)
                p.color = 0xFF86EFAC.toInt(); rect.set(x - r * 0.02f, y - r * 0.5f, x + r * 0.3f, y - r * 0.24f); c.drawOval(rect, p)
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = r * 0.07f
                c.drawLine(x - r * 0.5f, y + r * 0.45f, x + r * 0.45f, y - r * 0.3f, p)
            }
            else -> {
                p.style = Paint.Style.STROKE
                c.drawCircle(x, y - r * 0.38f, r * 0.13f, p)
                c.drawLine(x, y - r * 0.24f, x, y + r * 0.14f, p)
                c.drawLine(x - r * 0.34f, y - r * 0.08f, x + r * 0.34f, y - r * 0.08f, p)
                c.drawLine(x, y + r * 0.14f, x - r * 0.22f, y + r * 0.5f, p); c.drawLine(x, y + r * 0.14f, x + r * 0.22f, y + r * 0.5f, p)
            }
        }
        p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT
    }

    private fun lighten(c: Int): Int = Color.rgb(
        (Color.red(c) + (255 - Color.red(c)) * 0.35f).toInt(), (Color.green(c) + (255 - Color.green(c)) * 0.35f).toInt(), (Color.blue(c) + (255 - Color.blue(c)) * 0.35f).toInt())
    private fun darken(c: Int): Int = Color.rgb((Color.red(c) * 0.45f).toInt(), (Color.green(c) * 0.45f).toInt(), (Color.blue(c) * 0.45f).toInt())

}

/** Filtro One Euro: parado, corta a tremedeira; em movimento rápido, abre para não atrasar. */
class OneEuro(private val minCutoff: Float, private val beta: Float, private val dCutoff: Float = 1f) {
    private var x = 0f
    private var dx = 0f
    private var init = false
    fun reset() { init = false }
    private fun alpha(c: Float, dt: Float): Float { val tau = 1f / (2f * PI.toFloat() * c); return 1f / (1f + tau / dt) }
    fun filter(v: Float, dt: Float): Float {
        if (!init) { x = v; dx = 0f; init = true; return v }
        dx += ((v - x) / dt - dx) * alpha(dCutoff, dt)
        x += (v - x) * alpha(minCutoff + beta * abs(dx), dt)
        return x
    }
}

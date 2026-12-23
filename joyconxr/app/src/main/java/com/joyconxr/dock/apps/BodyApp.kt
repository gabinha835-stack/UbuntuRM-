package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.body.BodyState
import com.joyconxr.dock.PanelApp
import com.joyconxr.net.BodyFrame
import com.joyconxr.net.BodyLink

/** Receptor do rastreio de corpo inteiro: o app Dayly Body (outro celular) manda a pose pelo código abaixo. */
class BodyApp(
    private val isOn: () -> Boolean,
    private val code: () -> String,
    private val link: BodyLink,
    private val state: BodyState,
    private val frame: () -> BodyFrame?,
    private val onToggle: () -> Unit,
    private val onNewCode: () -> Unit,
    private val onCopy: () -> Unit,
    private val armsOn: () -> Boolean,
    private val onToggleArms: () -> Unit,
    private val onCalibrate: () -> Unit,
    private val smoothLevel: () -> Int,
    private val onSmooth: () -> Unit
) : PanelApp("body", "Corpo", 0xFF06B6D4.toInt(), "C") {

    override val renderIntervalMs: Long = 66L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hits = LinkedHashMap<String, RectF>()
    private var hover = ""
    private val bones = arrayOf(
        intArrayOf(11, 12), intArrayOf(11, 13), intArrayOf(13, 15), intArrayOf(12, 14), intArrayOf(14, 16),
        intArrayOf(11, 23), intArrayOf(12, 24), intArrayOf(23, 24), intArrayOf(23, 25), intArrayOf(25, 27),
        intArrayOf(24, 26), intArrayOf(26, 28), intArrayOf(27, 31), intArrayOf(28, 32), intArrayOf(0, 11), intArrayOf(0, 12)
    )

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt()); hits.clear()
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 38f; p.color = Color.WHITE
        c.drawText("Rastreio de corpo", 24f, 52f, p); p.isFakeBoldText = false
        val on = isOn()
        btn(c, "toggle", 24f, 74f, 330f, 142f, if (on) 0xFF15803D.toInt() else 0xFF334155.toInt(), if (on) "LIGADO" else "DESLIGADO", 26f)
        p.textSize = 20f; p.color = 0xFF94A3B8.toInt()
        c.drawText("Código de pareamento:", 24f, 182f, p)
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 54f
        c.drawText(code().chunked(4).joinToString(" "), 24f, 244f, p); p.isFakeBoldText = false
        btn(c, "copy", 24f, 266f, 190f, 322f, 0xFF4F46E5.toInt(), "COPIAR", 22f)
        btn(c, "new", 200f, 266f, 380f, 322f, 0xFF7C3AED.toInt(), "NOVO CÓDIGO", 20f)
        val sm = smoothLevel()
        btn(c, "smooth", 340f, 74f, 560f, 142f, if (sm > 0) 0xFF0E7490.toInt() else 0xFF334155.toInt(), "SUAVIZAR: " + arrayOf("OFF", "LEVE", "MÉDIO", "FORTE")[sm.coerceIn(0, 3)], 20f)
        val arms = armsOn()
        btn(c, "arms", 24f, 336f, 330f, 396f, if (arms) 0xFF15803D.toInt() else 0xFF334155.toInt(), if (arms) "BRAÇOS = CONTROLES" else "BRAÇOS DESLIGADOS", 19f)
        btn(c, "cal", 340f, 336f, 520f, 396f, 0xFFB45309.toInt(), "CALIBRAR", 22f)
        p.textSize = 20f; p.color = 0xFFB8C4E0.toInt()
        val age = if (state.lastMs == 0L) -1L else System.currentTimeMillis() - state.lastMs
        val rx = when {
            !on -> "Desligado."
            age < 0 -> "Aguardando o Dayly Body…"
            age > 700 -> "Sem dados há ${age / 1000} s."
            else -> "Recebendo: ${state.fps} quadros/s"
        }
        c.drawText("Rede: " + (if (link.lanActive()) "LAN direta (baixa latência) · " else "") + link.status.take(40), 24f, 428f, p)
        val seen = (if (on && arms && state.armValid(0)) " · braço E" else "") + (if (on && arms && state.armValid(1)) " · braço D" else "")
        c.drawText(rx + seen, 24f, 456f, p)
        p.textSize = 18f; p.color = 0xFF94A3B8.toInt()
        val tips = listOf(
            "Dayly Body no celular 2: código acima, INICIAR, celular parado de frente.",
            "BRAÇOS: seus pulsos movem os controles (casa e jogos), sem cor nem giro.",
            "Fique de frente para o celular 2, olhando para a frente, e toque CALIBRAR."
        )
        var y = 496f; for (t in tips) { c.drawText(t.take(64), 24f, y, p); y += 26f }

        // prévia do esqueleto recebido (visto de frente)
        val box = RectF(560f, 70f, 1000f, 560f)
        p.color = 0xFF111A33.toInt(); c.drawRoundRect(box, 18f, 18f, p)
        val f = frame()
        if (on && f != null && age in 0..700) {
            val sc = 330f; val cx = box.centerX(); val cy = box.top + 230f
            p.strokeWidth = 5f; p.color = 0xFF22D3EE.toInt()
            for (b in bones) {
                if (f.vis[b[0]] < 0.3f || f.vis[b[1]] < 0.3f) continue
                // X do avatar = direita da pessoa; visto de frente a direita da pessoa fica à esquerda da tela
                c.drawLine(cx - f.p[b[0] * 3] * sc, cy - f.p[b[0] * 3 + 1] * sc, cx - f.p[b[1] * 3] * sc, cy - f.p[b[1] * 3 + 1] * sc, p)
            }
        } else {
            p.color = 0xFF64748B.toInt(); p.textSize = 22f; p.textAlign = Paint.Align.LEFT
            centerText(c, "sem pose", box.centerX(), box.centerY(), p)
        }
    }

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String, size: Float) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 14f, 14f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 14f, 14f, p) }
        p.color = Color.WHITE; p.textSize = size; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hits[id] = rr
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hover = hits.entries.firstOrNull { it.value.contains(x, y) }?.key ?: ""
        if (action != DOWN || hover.isEmpty()) return
        when (hover) { "toggle" -> onToggle(); "new" -> onNewCode(); "copy" -> onCopy(); "arms" -> onToggleArms(); "cal" -> onCalibrate(); "smooth" -> onSmooth() }
    }
}

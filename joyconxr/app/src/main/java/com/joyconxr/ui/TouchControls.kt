package com.joyconxr.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.joyconxr.bluetooth.JoyConButtons as B

/**
 * Joy-Cons na tela: botões de verdade (multitoque) que entram no mesmo caminho dos botões físicos.
 * Esquerda: analógico, ZL, L, MINUS e direcional. Direita: A B X Y, analógico, ZR, R e PLUS.
 * Só entrega botões e analógicos; não simula giroscópio nem posição.
 */
class TouchControls(context: Context, private val onExit: () -> Unit) : View(context) {

    private class Btn(val label: String, val bit: Int, val left: Boolean, val r: RectF, val round: Boolean = false)

    private val btns = ArrayList<Btn>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val exitRect = RectF()

    // analógicos: centro, raio, ponteiro que os controla
    private val stickC = Array(2) { floatArrayOf(0f, 0f) }
    private var stickR = 0f
    private val stickPtr = intArrayOf(-1, -1)
    private val stickVal = Array(2) { floatArrayOf(0f, 0f) }

    private val ptrBtn = HashMap<Int, Btn>()

    @Volatile var maskLeft = 0; private set
    @Volatile var maskRight = 0; private set
    @Volatile var stickLeft = Pair(0f, 0f); private set
    @Volatile var stickRight = Pair(0f, 0f); private set

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val W = w.toFloat(); val H = h.toFloat()
        btns.clear()
        fun box(x: Float, y: Float, bw: Float, bh: Float) = RectF(x, y, x + bw, y + bh)
        fun circ(cx: Float, cy: Float, r: Float) = RectF(cx - r, cy - r, cx + r, cy + r)
        // esquerda
        btns += Btn("ZL", B.ZL, true, box(0.03f * W, 0.04f * H, 0.15f * W, 0.14f * H))
        btns += Btn("L", B.L, true, box(0.03f * W, 0.20f * H, 0.15f * W, 0.12f * H))
        btns += Btn("−", B.MINUS, true, circ(0.40f * W, 0.10f * H, 0.045f * H), true)
        val dc = 0.12f * H; val dx = 0.20f * W; val dy = 0.80f * H; val ds = 0.085f * H
        btns += Btn("▲", B.UP, true, circ(dx, dy - dc, ds), true)
        btns += Btn("▼", B.DOWN, true, circ(dx, dy + dc, ds), true)
        btns += Btn("◀", B.LEFT, true, circ(dx - dc, dy, ds), true)
        btns += Btn("▶", B.RIGHT, true, circ(dx + dc, dy, ds), true)
        // direita
        btns += Btn("ZR", B.ZR, false, box(0.82f * W, 0.04f * H, 0.15f * W, 0.14f * H))
        btns += Btn("R", B.R, false, box(0.82f * W, 0.20f * H, 0.15f * W, 0.12f * H))
        btns += Btn("+", B.PLUS, false, circ(0.60f * W, 0.10f * H, 0.045f * H), true)
        val ax = 0.83f * W; val ay = 0.52f * H; val ac = 0.12f * H; val ar = 0.085f * H
        btns += Btn("X", B.X, false, circ(ax, ay - ac, ar), true)
        btns += Btn("B", B.B, false, circ(ax, ay + ac, ar), true)
        btns += Btn("Y", B.Y, false, circ(ax - ac, ay, ar), true)
        btns += Btn("A", B.A, false, circ(ax + ac, ay, ar), true)
        // analógicos
        stickR = 0.17f * H
        stickC[0][0] = 0.20f * W; stickC[0][1] = 0.52f * H
        stickC[1][0] = 0.62f * W; stickC[1][1] = 0.76f * H
        val s = 0.06f * H
        exitRect.set(0.5f * W - s * 2, 0.01f * H, 0.5f * W + s * 2, 0.01f * H + s * 1.6f)
    }

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.FILL
        for (b in btns) {
            val on = ptrBtn.containsValue(b)
            p.color = if (on) 0xCCFFFFFF.toInt() else 0x55223344
            if (b.round) c.drawOval(b.r, p) else c.drawRoundRect(b.r, 22f, 22f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0x99FFFFFF.toInt()
            if (b.round) c.drawOval(b.r, p) else c.drawRoundRect(b.r, 22f, 22f, p)
            p.style = Paint.Style.FILL
            p.color = if (on) 0xFF111111.toInt() else Color.WHITE
            p.textSize = b.r.height() * 0.42f; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true
            c.drawText(b.label, b.r.centerX(), b.r.centerY() + p.textSize * 0.35f, p)
        }
        for (i in 0..1) {
            val cx = stickC[i][0]; val cy = stickC[i][1]
            p.style = Paint.Style.FILL; p.color = 0x44223344
            c.drawCircle(cx, cy, stickR, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0x88FFFFFF.toInt()
            c.drawCircle(cx, cy, stickR, p)
            p.style = Paint.Style.FILL; p.color = if (stickPtr[i] >= 0) 0xCCFFFFFF.toInt() else 0x88FFFFFF.toInt()
            c.drawCircle(cx + stickVal[i][0] * stickR * 0.7f, cy - stickVal[i][1] * stickR * 0.7f, stickR * 0.38f, p)
            p.color = Color.WHITE; p.textSize = stickR * 0.22f; p.textAlign = Paint.Align.CENTER
            c.drawText(if (i == 0) "ESQ" else "DIR", cx, cy + stickR + p.textSize * 1.3f, p)
        }
        p.style = Paint.Style.FILL; p.color = 0x66000000
        c.drawRoundRect(exitRect, 18f, 18f, p)
        p.color = Color.WHITE; p.textSize = exitRect.height() * 0.5f; p.textAlign = Paint.Align.CENTER
        c.drawText("✕ SAIR", exitRect.centerX(), exitRect.centerY() + p.textSize * 0.35f, p)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val act = e.actionMasked
        when (act) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = e.actionIndex
                up(e.getPointerId(i))
            }
            MotionEvent.ACTION_CANCEL -> { for (i in 0 until e.pointerCount) up(e.getPointerId(i)) }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) move(e.getPointerId(i), e.getX(i), e.getY(i))
            }
        }
        publish()
        invalidate()
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        if (exitRect.contains(x, y)) { post(onExit); return }
        for (s in 0..1) {
            val dx = x - stickC[s][0]; val dy = y - stickC[s][1]
            if (stickPtr[s] < 0 && dx * dx + dy * dy <= stickR * stickR * 1.5f) {
                stickPtr[s] = id; move(id, x, y); return
            }
        }
        // botão mais perto dentro do alcance
        val b = btns.firstOrNull { it.r.contains(x, y) } ?: return
        ptrBtn[id] = b
    }

    private fun move(id: Int, x: Float, y: Float) {
        for (s in 0..1) if (stickPtr[s] == id) {
            var dx = (x - stickC[s][0]) / stickR
            var dy = -(y - stickC[s][1]) / stickR
            val l = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (l > 1f) { dx /= l; dy /= l }
            stickVal[s][0] = dx; stickVal[s][1] = dy
            return
        }
        // arrastar de um botão para outro: troca
        val cur = ptrBtn[id] ?: return
        val nb = btns.firstOrNull { it.r.contains(x, y) }
        if (nb == null) ptrBtn.remove(id) else if (nb !== cur) ptrBtn[id] = nb
    }

    private fun up(id: Int) {
        ptrBtn.remove(id)
        for (s in 0..1) if (stickPtr[s] == id) { stickPtr[s] = -1; stickVal[s][0] = 0f; stickVal[s][1] = 0f }
    }

    private fun publish() {
        var l = 0; var r = 0
        for (b in ptrBtn.values) if (b.left) l = l or b.bit else r = r or b.bit
        maskLeft = l; maskRight = r
        fun dz(v: Float) = if (Math.abs(v) < 0.15f) 0f else v
        stickLeft = Pair(dz(stickVal[0][0]), dz(stickVal[0][1]))
        stickRight = Pair(dz(stickVal[1][0]), dz(stickVal[1][1]))
    }

    /** Solta tudo (ao esconder a tela de controles). */
    fun releaseAll() {
        ptrBtn.clear(); stickPtr[0] = -1; stickPtr[1] = -1
        for (s in 0..1) { stickVal[s][0] = 0f; stickVal[s][1] = 0f }
        publish(); invalidate()
    }
}

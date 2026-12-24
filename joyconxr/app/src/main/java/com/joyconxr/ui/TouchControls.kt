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
 * Esquerda: ZL, L, MINUS e direcional. Direita: A B X Y, ZR, R e PLUS (ficam sempre no mesmo lugar).
 * Em vez de analógicos, deslizar o dedo no resto da tela move o controle: metade esquerda = Joy-Con esquerdo,
 * metade direita = direito. Entrega os deslizes (em pixels) por [consumeSwipe]; não simula giroscópio.
 */
class TouchControls(context: Context, private val onExit: () -> Unit) : View(context) {

    private class Btn(val label: String, val bit: Int, val left: Boolean, val r: RectF, val round: Boolean = false)

    private val btns = ArrayList<Btn>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val exitRect = RectF()

    // deslizar o dedo: ponteiro de cada lado, última posição e deslocamento acumulado (px)
    private val swipePtr = intArrayOf(-1, -1)
    private val lastX = FloatArray(2)
    private val lastY = FloatArray(2)
    private val accX = FloatArray(2)
    private val accY = FloatArray(2)

    /** Deslocamento do dedo (px) desde a última chamada, para o lado [side] (0 esquerdo, 1 direito). */
    @Synchronized fun consumeSwipe(side: Int): Pair<Float, Float> {
        val r = Pair(accX[side], accY[side]); accX[side] = 0f; accY[side] = 0f; return r
    }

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
        // dica de onde deslizar
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = false
        p.textSize = height * 0.045f
        for (i in 0..1) {
            p.color = if (swipePtr[i] >= 0) 0xAAFFFFFF.toInt() else 0x44FFFFFF
            c.drawText(if (i == 0) "deslize aqui: controle ESQ" else "deslize aqui: controle DIR",
                width * (if (i == 0) 0.25f else 0.75f), height * 0.5f, p)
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
        val b = btns.firstOrNull { it.r.contains(x, y) }
        if (b != null) { ptrBtn[id] = b; return }
        // área livre: começa a deslizar para o controle do lado em que o dedo tocou
        val side = if (x < width / 2f) 0 else 1
        if (swipePtr[side] < 0) { swipePtr[side] = id; lastX[side] = x; lastY[side] = y }
    }

    private fun move(id: Int, x: Float, y: Float) {
        for (s in 0..1) if (swipePtr[s] == id) {
            synchronized(this) { accX[s] += x - lastX[s]; accY[s] += y - lastY[s] }
            lastX[s] = x; lastY[s] = y
            return
        }
        // arrastar de um botão para outro: troca
        val cur = ptrBtn[id] ?: return
        val nb = btns.firstOrNull { it.r.contains(x, y) }
        if (nb == null) ptrBtn.remove(id) else if (nb !== cur) ptrBtn[id] = nb
    }

    private fun up(id: Int) {
        ptrBtn.remove(id)
        for (s in 0..1) if (swipePtr[s] == id) swipePtr[s] = -1
    }

    private fun publish() {
        var l = 0; var r = 0
        for (b in ptrBtn.values) if (b.left) l = l or b.bit else r = r or b.bit
        maskLeft = l; maskRight = r
    }

    /** Solta tudo (ao esconder a tela de controles). */
    fun releaseAll() {
        ptrBtn.clear(); swipePtr[0] = -1; swipePtr[1] = -1
        publish(); invalidate()
    }
}

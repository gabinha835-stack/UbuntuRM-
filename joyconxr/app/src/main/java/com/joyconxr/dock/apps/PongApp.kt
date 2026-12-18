package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.joyconxr.dock.PanelApp
import kotlin.math.abs

/** Pong: a raquete da esquerda segue a altura do ponteiro (sem precisar clicar). */
class PongApp : PanelApp("pong", "Pong", 0xFFEC4899.toInt(), "P") {

    override val renderIntervalMs: Long = 33L

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    private var bx = 512f
    private var by = 288f
    private var vx = 340f
    private var vy = 180f
    private var py = 288f     // raquete do jogador (centro)
    private var ay = 288f     // raquete da IA
    private var scoreP = 0
    private var scoreA = 0

    override fun onStart() { scoreP = 0; scoreA = 0; reset(1) }

    private fun reset(dir: Int) {
        bx = W / 2f; by = H / 2f
        vx = 340f * dir; vy = if ((System.nanoTime() / 1000) % 2L == 0L) 180f else -180f
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        py = y.coerceIn(PAD_H / 2f, H - PAD_H / 2f)
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        // física em passos curtos para não atravessar a raquete
        var left = (dtMs.coerceAtMost(100L)) / 1000f
        while (left > 0f) {
            val dt = minOf(left, 0.008f)
            step(dt)
            left -= dt
        }

        c.drawColor(0xFF0B1220.toInt())
        p.color = 0xFF334155.toInt()
        for (i in 0 until 12) c.drawRect(W / 2f - 3f, i * 48f + 8f, W / 2f + 3f, i * 48f + 32f, p)

        p.color = Color.WHITE
        c.drawRect(PAD_X, py - PAD_H / 2f, PAD_X + PAD_W, py + PAD_H / 2f, p)
        p.color = 0xFFEC4899.toInt()
        c.drawRect(W - PAD_X - PAD_W, ay - PAD_H / 2f, W - PAD_X, ay + PAD_H / 2f, p)
        p.color = Color.WHITE
        c.drawCircle(bx, by, BALL, p)

        p.textSize = 64f
        p.isFakeBoldText = true
        centerText(c, scoreP.toString(), W / 2f - 80f, 60f, p)
        centerText(c, scoreA.toString(), W / 2f + 80f, 60f, p)
        p.isFakeBoldText = false
    }

    private fun step(dt: Float) {
        // IA segue a bola com velocidade limitada
        val target = by
        val maxMove = 260f * dt
        ay += (target - ay).coerceIn(-maxMove, maxMove)
        ay = ay.coerceIn(PAD_H / 2f, H - PAD_H / 2f)

        bx += vx * dt
        by += vy * dt
        if (by < BALL) { by = BALL; vy = abs(vy) }
        if (by > H - BALL) { by = H - BALL; vy = -abs(vy) }

        // raquete do jogador
        if (vx < 0f && bx - BALL <= PAD_X + PAD_W && bx > PAD_X && abs(by - py) <= PAD_H / 2f + BALL) {
            bx = PAD_X + PAD_W + BALL
            vx = abs(vx) * 1.05f
            vy += (by - py) * 4f
        }
        // raquete da IA
        if (vx > 0f && bx + BALL >= W - PAD_X - PAD_W && bx < W - PAD_X && abs(by - ay) <= PAD_H / 2f + BALL) {
            bx = W - PAD_X - PAD_W - BALL
            vx = -abs(vx) * 1.05f
            vy += (by - ay) * 4f
        }
        vy = vy.coerceIn(-520f, 520f)

        if (bx < -BALL) { scoreA++; reset(1) }
        if (bx > W + BALL) { scoreP++; reset(-1) }
    }

    companion object {
        private const val W = 1024f
        private const val H = 576f
        private const val PAD_X = 36f
        private const val PAD_W = 18f
        private const val PAD_H = 120f
        private const val BALL = 11f
    }
}

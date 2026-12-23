package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp
import com.joyconxr.render.ArcadeGames

/** Janela de um dos minijogos (frutas, tênis de mesa, tiro). Escolhe a dificuldade e inicia. */
class ArcadeApp(
    id: String, title: String, color: Int, glyph: String,
    private val gameMode: Int,
    private val heading: String,
    private val help: List<String>,
    private val game: ArcadeGames,
    private val onPlay: (Int) -> Unit,
    private val onStop: () -> Unit
) : PanelApp(id, title, color, glyph) {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val diffs = listOf("Fácil", "Normal", "Difícil")
    private var sel = 1
    private var hover = -1
    private val rect = RectF()

    private fun diffRect(i: Int, out: RectF) = out.set(60f + i * 300f, 330f, 330f + i * 300f, 400f)
    private fun playRect(out: RectF) = out.set(60f, 430f, 520f, 510f)
    private fun stopRect(out: RectF) = out.set(560f, 430f, 964f, 510f)

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        p.textAlign = Paint.Align.LEFT
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 50f
        c.drawText(heading, 60f, 84f, p)
        p.isFakeBoldText = false; p.textSize = 25f; p.color = 0xFFB8C4E0.toInt()
        var y = 128f
        for (l in help) { c.drawText(l, 60f, y, p); y += 34f }

        for ((i, d) in diffs.withIndex()) {
            diffRect(i, rect)
            p.color = if (i == sel) 0xFF2563EB.toInt() else if (i == hover) 0xFF334155.toInt() else 0xFF1E293B.toInt()
            c.drawRoundRect(rect, 16f, 16f, p)
            p.color = Color.WHITE; p.textSize = 32f
            centerText(c, d, rect.centerX(), rect.centerY(), p)
        }
        val mine = game.mode == gameMode
        playRect(rect)
        p.color = if (hover == 10) 0xFF16A34A.toInt() else 0xFF15803D.toInt()
        c.drawRoundRect(rect, 20f, 20f, p)
        p.color = Color.WHITE; p.textSize = 42f; p.isFakeBoldText = true
        centerText(c, if (mine && game.active) "REINICIAR" else "JOGAR", rect.centerX(), rect.centerY(), p)
        stopRect(rect)
        p.color = if (hover == 11) 0xFF475569.toInt() else 0xFF334155.toInt()
        c.drawRoundRect(rect, 20f, 20f, p)
        p.color = Color.WHITE
        centerText(c, "PARAR", rect.centerX(), rect.centerY(), p)
        p.isFakeBoldText = false

        p.textSize = 26f; p.textAlign = Paint.Align.LEFT; p.color = 0xFFB8C4E0.toInt()
        val st = when {
            mine && game.over -> game.status
            mine && game.active -> "Em jogo: ${game.score} pontos. Abra o dock para pausar."
            else -> "Pronto para jogar"
        }
        c.drawText(st.take(70), 60f, 550f, p)
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        var h = -1
        for (i in diffs.indices) { diffRect(i, rect); if (rect.contains(x, y)) h = i }
        playRect(rect); if (rect.contains(x, y)) h = 10
        stopRect(rect); if (rect.contains(x, y)) h = 11
        hover = h
        if (action != DOWN) return
        when (h) {
            0, 1, 2 -> sel = h
            10 -> onPlay(sel)
            11 -> onStop()
        }
    }
}

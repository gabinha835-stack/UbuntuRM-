package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp
import com.joyconxr.render.SaberGame

/** Beat Saber: escolhe a dificuldade e inicia. Durante o jogo, abra o dock para pausar. */
class SaberApp(
    private val game: SaberGame,
    private val onPlay: (Int) -> Unit,
    private val onStop: () -> Unit
) : PanelApp("saber", "Beat Saber", 0xFFEF4444.toInt(), "S") {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val diffs = listOf("Fácil" to 90, "Normal" to 120, "Difícil" to 150)
    private var sel = 1
    private var hover = -1
    private val rect = RectF()

    private fun diffRect(i: Int, out: RectF) = out.set(60f + i * 300f, 250f, 330f + i * 300f, 340f)
    private fun playRect(out: RectF) = out.set(60f, 380f, 520f, 480f)
    private fun stopRect(out: RectF) = out.set(560f, 380f, 964f, 480f)

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        p.textAlign = Paint.Align.LEFT
        p.color = Color.WHITE
        p.isFakeBoldText = true
        p.textSize = 54f
        c.drawText("BEAT SABER", 60f, 90f, p)
        p.isFakeBoldText = false
        p.textSize = 26f
        p.color = 0xFFB8C4E0.toInt()
        c.drawText("Os Joy-Cons viram sabres: esquerdo vermelho, direito azul.", 60f, 135f, p)
        c.drawText("Corte cada bloco com o sabre da mesma cor, balançando rápido.", 60f, 170f, p)
        c.drawText("Precisa de cor rastreada ou IMU. Abra o dock para pausar.", 60f, 205f, p)

        for ((i, d) in diffs.withIndex()) {
            diffRect(i, rect)
            p.color = if (i == sel) 0xFF2563EB.toInt() else if (i == hover) 0xFF334155.toInt() else 0xFF1E293B.toInt()
            c.drawRoundRect(rect, 16f, 16f, p)
            p.color = Color.WHITE
            p.textSize = 34f
            centerText(c, d.first, rect.centerX(), rect.centerY() - 12f, p)
            p.textSize = 22f
            p.color = 0xFFB8C4E0.toInt()
            centerText(c, "${d.second} BPM", rect.centerX(), rect.centerY() + 22f, p)
        }

        playRect(rect)
        p.color = if (hover == 10) 0xFF16A34A.toInt() else 0xFF15803D.toInt()
        c.drawRoundRect(rect, 20f, 20f, p)
        p.color = Color.WHITE
        p.textSize = 44f
        p.isFakeBoldText = true
        centerText(c, if (game.active) "REINICIAR" else "JOGAR", rect.centerX(), rect.centerY(), p)
        stopRect(rect)
        p.color = if (hover == 11) 0xFF475569.toInt() else 0xFF334155.toInt()
        c.drawRoundRect(rect, 20f, 20f, p)
        p.color = Color.WHITE
        centerText(c, "PARAR", rect.centerX(), rect.centerY(), p)
        p.isFakeBoldText = false

        p.textSize = 26f
        p.textAlign = Paint.Align.LEFT
        p.color = 0xFFB8C4E0.toInt()
        val st = when {
            game.over -> "Fim de jogo: ${game.score} pontos, combo máx ${game.maxCombo}"
            game.active -> "Em jogo: ${game.score} pontos, combo ${game.combo}"
            else -> "Pronto para jogar"
        }
        c.drawText(st, 60f, 535f, p)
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
            10 -> onPlay(diffs[sel].second)
            11 -> onStop()
        }
    }
}

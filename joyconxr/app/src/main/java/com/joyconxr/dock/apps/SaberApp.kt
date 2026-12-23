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
    private val onStop: () -> Unit,
    private val songs: () -> List<String>,
    private val selectedSong: () -> String,
    private val onSelectSong: (String) -> Unit,
    private val onAddZip: () -> Unit,
    private val onRemoveSong: (String) -> Unit,
    private val songStatus: () -> String
) : PanelApp("saber", "Beat Saber", 0xFFEF4444.toInt(), "S") {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val diffs = listOf("Fácil" to 90, "Normal" to 120, "Difícil" to 150)
    private var sel = 1
    private var hover = -1
    private val rect = RectF()

    private fun diffRect(i: Int, out: RectF) = out.set(60f + i * 300f, 190f, 330f + i * 300f, 270f)
    private fun playRect(out: RectF) = out.set(60f, 400f, 520f, 490f)
    private fun stopRect(out: RectF) = out.set(560f, 400f, 964f, 490f)
    private fun prevRect(out: RectF) = out.set(60f, 292f, 130f, 366f)
    private fun nextRect(out: RectF) = out.set(560f, 292f, 630f, 366f)
    private fun nameRect(out: RectF) = out.set(140f, 292f, 550f, 366f)
    private fun zipRect(out: RectF) = out.set(650f, 292f, 964f, 332f)
    private fun delRect(out: RectF) = out.set(650f, 340f, 964f, 380f)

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
        c.drawText("Precisa de cor rastreada ou IMU. Abra o dock para pausar.", 60f, 170f + 0f, p)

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

        // música: sintetizada ou uma das suas (adicione um ZIP com mp3)
        val list = songs(); val cur = selectedSong()
        p.textSize = 34f
        for ((id, r) in listOf(12 to ::prevRect, 13 to ::nextRect)) {
            r(rect); p.color = if (hover == id) 0xFF475569.toInt() else 0xFF334155.toInt()
            c.drawRoundRect(rect, 14f, 14f, p); p.color = Color.WHITE
            centerText(c, if (id == 12) "◀" else "▶", rect.centerX(), rect.centerY(), p)
        }
        nameRect(rect); p.color = 0xFF1E293B.toInt(); c.drawRoundRect(rect, 14f, 14f, p)
        p.color = Color.WHITE; p.textSize = 26f
        centerText(c, "♪ " + (if (cur.isEmpty()) "Música sintetizada" else cur).take(30), rect.centerX(), rect.centerY() - 10f, p)
        p.textSize = 19f; p.color = 0xFFB8C4E0.toInt()
        centerText(c, if (list.isEmpty()) "nenhuma música sua ainda" else "${list.size} música(s) sua(s)", rect.centerX(), rect.centerY() + 20f, p)
        zipRect(rect); p.color = if (hover == 14) 0xFF4338CA.toInt() else 0xFF4F46E5.toInt(); c.drawRoundRect(rect, 14f, 14f, p)
        p.color = Color.WHITE; p.textSize = 22f; p.isFakeBoldText = true; centerText(c, "+ ADICIONAR ZIP (mp3)", rect.centerX(), rect.centerY(), p)
        delRect(rect); p.color = if (cur.isEmpty()) 0xFF1E293B.toInt() else if (hover == 15) 0xFF991B1B.toInt() else 0xFF7F1D1D.toInt()
        c.drawRoundRect(rect, 14f, 14f, p); p.color = if (cur.isEmpty()) 0xFF64748B.toInt() else Color.WHITE
        centerText(c, "REMOVER MÚSICA", rect.centerX(), rect.centerY(), p); p.isFakeBoldText = false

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
        val ss = songStatus()
        c.drawText((if (ss.isNotEmpty()) ss else st).take(70), 60f, 540f, p)
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        var h = -1
        for (i in diffs.indices) { diffRect(i, rect); if (rect.contains(x, y)) h = i }
        playRect(rect); if (rect.contains(x, y)) h = 10
        stopRect(rect); if (rect.contains(x, y)) h = 11
        prevRect(rect); if (rect.contains(x, y)) h = 12
        nextRect(rect); if (rect.contains(x, y)) h = 13
        zipRect(rect); if (rect.contains(x, y)) h = 14
        delRect(rect); if (rect.contains(x, y)) h = 15
        hover = h
        if (action != DOWN) return
        when (h) {
            0, 1, 2 -> sel = h
            10 -> onPlay(diffs[sel].second)
            11 -> onStop()
            12, 13 -> {
                // ciclo: sintetizada ("") -> música 1 -> música 2 ...
                val all = listOf("") + songs()
                val i = all.indexOf(selectedSong()).coerceAtLeast(0)
                onSelectSong(all[(i + if (h == 13) 1 else all.size - 1) % all.size])
            }
            14 -> onAddZip()
            15 -> selectedSong().takeIf { it.isNotEmpty() }?.let { onRemoveSong(it) }
        }
    }
}

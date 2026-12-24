package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/** Controles da câmera do mundo (a câmera na mão/tripé que grava em pé ou deitado). */
class CameraControls(
    val on: () -> Boolean, val toggleOn: () -> Unit,
    val portrait: () -> Boolean, val togglePortrait: () -> Unit,
    val fixed: () -> Boolean, val toggleFixed: () -> Unit,
    val hand: () -> Int, val toggleHand: () -> Unit,
    val level: () -> Boolean, val toggleLevel: () -> Unit
)

/** Gravador próprio: grava o que você vê, em 16:9, como MP4 em Filmes/Dayly (sem áudio). */
class RecorderApp(
    private val isRecording: () -> Boolean,
    private val elapsedMs: () -> Long,
    private val lastMessage: () -> String,
    private val micOn: () -> Boolean,
    private val onMic: () -> Unit,
    private val onToggle: () -> Unit,
    private val cam: CameraControls
) : PanelApp("recorder", "Gravar", 0xFFEF4444.toInt(), "●") {

    override val renderIntervalMs: Long = 200L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val btn = RectF(28f, 250f, 348f, 350f)
    private val micBtn = RectF(28f, 366f, 348f, 426f)
    private val camBtns = listOf(
        RectF(400f, 250f, 720f, 310f), RectF(740f, 250f, 996f, 310f),
        RectF(400f, 324f, 720f, 384f), RectF(740f, 324f, 996f, 384f),
        RectF(400f, 398f, 720f, 458f)
    )
    private var hover = false
    private var hoverMic = false
    private var hoverCam = -1

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 40f; p.color = Color.WHITE
        c.drawText("Gravador 16:9", 28f, 56f, p); p.isFakeBoldText = false
        p.textSize = 22f; p.color = 0xFFB8C4E0.toInt()
        c.drawText("Grava a cena como você vê (dock, mãos, avatares), 16:9, 30 fps. Com a CÂMERA ligada, grava o que ela vê.", 28f, 100f, p)
        c.drawText("O vídeo vai para a galeria, pasta Filmes/Dayly. O microfone pode ser ligado e desligado, até durante a gravação.", 28f, 132f, p)
        val rec = isRecording()
        if (rec) {
            val s = elapsedMs() / 1000
            p.color = 0xFFEF4444.toInt(); p.textSize = 60f; p.isFakeBoldText = true
            centerText(c, "● %02d:%02d".format(s / 60, s % 60), 188f, 205f, p); p.isFakeBoldText = false
        }
        p.textAlign = Paint.Align.LEFT; p.textSize = 24f; p.isFakeBoldText = true; p.color = 0xFF93C5FD.toInt()
        c.drawText("CÂMERA DO MUNDO", 400f, 232f, p); p.isFakeBoldText = false
        p.color = if (rec) 0xFF334155.toInt() else 0xFFDC2626.toInt()
        c.drawRoundRect(btn, 28f, 28f, p)
        if (hover) { p.color = 0x33FFFFFF; c.drawRoundRect(btn, 28f, 28f, p) }
        p.color = Color.WHITE; p.textSize = 36f; p.isFakeBoldText = true
        centerText(c, if (rec) "■  PARAR" else "●  GRAVAR", btn.centerX(), btn.centerY(), p); p.isFakeBoldText = false
        val mic = micOn()
        p.color = if (mic) 0xFF16A34A.toInt() else 0xFF475569.toInt()
        c.drawRoundRect(micBtn, 22f, 22f, p)
        if (hoverMic) { p.color = 0x33FFFFFF; c.drawRoundRect(micBtn, 22f, 22f, p) }
        p.color = Color.WHITE; p.textSize = 30f; p.isFakeBoldText = true
        centerText(c, if (mic) "🎤  MICROFONE: LIGADO" else "🎤  MICROFONE: DESLIGADO", micBtn.centerX(), micBtn.centerY(), p); p.isFakeBoldText = false
        val camOn = cam.on()
        val labels = listOf(
            if (camOn) "CÂMERA: LIGADA" else "CÂMERA: DESLIGADA",
            if (cam.portrait()) "EM PÉ (9:16)" else "DEITADO (16:9)",
            if (cam.fixed()) "SOLTAR (NA MÃO)" else "PRENDER (TRIPÉ)",
            if (cam.hand() == 0) "MÃO: ESQUERDA" else "MÃO: DIREITA",
            if (cam.level()) "HORIZONTE: NIVELADO" else "HORIZONTE: LIVRE"
        )
        for ((i, r) in camBtns.withIndex()) {
            p.color = if (i == 0 && camOn) 0xFF2563EB.toInt() else 0xFF1E293B.toInt()
            c.drawRoundRect(r, 18f, 18f, p)
            if (hoverCam == i) { p.color = 0x33FFFFFF; c.drawRoundRect(r, 18f, 18f, p) }
            p.color = if (i > 0 && !camOn) 0xFF64748B.toInt() else Color.WHITE
            p.textSize = 24f; p.isFakeBoldText = true
            centerText(c, labels[i], r.centerX(), r.centerY(), p); p.isFakeBoldText = false
        }
        p.textAlign = Paint.Align.LEFT; p.textSize = 20f; p.color = 0xFFB8C4E0.toInt()
        c.drawText("A tela da câmera aparece sobre a mão esquerda. Mova a mão da câmera para mostrar outros ângulos.", 400f, 490f, p)
        c.drawText("Prender deixa a câmera parada no mundo. Escolha o formato antes de gravar.", 400f, 516f, p)
        val m = lastMessage()
        if (m.isNotEmpty()) { p.textSize = 22f; p.color = 0xFF86EFAC.toInt(); centerText(c, m.take(80), w / 2f, 540f, p) }
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hover = btn.contains(x, y); hoverMic = micBtn.contains(x, y)
        hoverCam = camBtns.indexOfFirst { it.contains(x, y) }
        if (action != DOWN) return
        if (hover) onToggle()
        if (hoverMic) onMic()
        when (hoverCam) {
            0 -> cam.toggleOn()
            1 -> cam.togglePortrait()
            2 -> cam.toggleFixed()
            3 -> cam.toggleHand()
            4 -> cam.toggleLevel()
        }
    }
}

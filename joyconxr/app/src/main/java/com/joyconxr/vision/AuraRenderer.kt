package com.joyconxr.vision

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.hypot

/** Último quadro da câmera já com a aura desenhada; compartilhado com o app "Mãos" do dock. */
class AuraFrame {
    val lock = Any()
    var bmp: Bitmap? = null
}

/**
 * Aura neon ciano ao redor das mãos (mesma técnica do protótipo HTML):
 * esqueleto grosso em branco, miolo apagado (sobra só o contorno), brilho ciano por fora
 * e uma linha fina na palma. As espessuras acompanham o tamanho da mão na imagem.
 */
class AuraRenderer {
    private var off: Bitmap? = null
    private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val clearP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF00E5FF.toInt() }
    private val blurP = Paint()
    private val palmP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xE6FFFFFF.toInt()
    }
    private val path = Path()
    private val palm = Path()
    private val offset = IntArray(2)

    fun draw(canvas: Canvas, w: Int, h: Int, hands: List<FloatArray>) {
        if (hands.isEmpty()) return
        var o = off
        if (o == null || o.width != w || o.height != h) {
            o?.recycle(); o = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); off = o
        }
        val oc = Canvas(o!!)
        for (lm in hands) {
            fun x(i: Int) = lm[i * 2] * w
            fun y(i: Int) = lm[i * 2 + 1] * h
            val scale = hypot((x(9) - x(0)).toDouble(), (y(9) - y(0)).toDouble()).toFloat()
            if (scale < 4f) continue

            buildSkeleton(path, ::x, ::y)
            o.eraseColor(0)
            strokeP.color = 0xFFFFFFFF.toInt(); strokeP.strokeWidth = scale * 0.35f
            oc.drawPath(path, strokeP)               // corpo cheio
            clearP.strokeWidth = scale * 0.31f
            oc.drawPath(path, clearP)                // apaga o miolo: sobra o contorno

            // brilho ciano: cópia borrada do contorno
            blurP.maskFilter = BlurMaskFilter((scale * 0.15f).coerceAtLeast(2f), BlurMaskFilter.Blur.NORMAL)
            val glow = o.extractAlpha(blurP, offset)
            canvas.drawBitmap(glow, offset[0].toFloat(), offset[1].toFloat(), glowP)
            glow.recycle()
            canvas.drawBitmap(o, 0f, 0f, null)

            // linha da palma (curva do polegar)
            palm.reset()
            palm.moveTo(x(5), y(5))
            palm.quadTo(x(2), y(2) + (y(0) - y(2)) * 0.5f, x(0), y(0))
            palmP.strokeWidth = (scale * 0.02f).coerceAtLeast(1.5f)
            palmP.setShadowLayer(scale * 0.08f, 0f, 0f, 0xFF00E5FF.toInt())
            canvas.drawPath(palm, palmP)
        }
    }

    private fun buildSkeleton(p: Path, x: (Int) -> Float, y: (Int) -> Float) {
        p.reset()
        fun chain(start: Int, vararg idx: Int) {
            p.moveTo(x(start), y(start)); for (i in idx) p.lineTo(x(i), y(i))
        }
        chain(0, 1, 2, 3, 4)          // polegar
        chain(0, 5, 6, 7, 8)          // indicador
        chain(9, 10, 11, 12)          // médio
        chain(13, 14, 15, 16)         // anelar
        chain(0, 17, 18, 19, 20)      // mínimo
        chain(5, 9, 13, 17, 0)        // fecha a palma
    }

    fun release() { off?.recycle(); off = null }
}

package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.joyconxr.dock.PanelApp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/** Relógio analógico + digital com a data. */
class ClockApp : PanelApp("clock", "Relógio", 0xFF10B981.toInt(), "R") {

    override val renderIntervalMs: Long = 100L

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR"))
    private val dateFmt = SimpleDateFormat("EEEE, d 'de' MMMM 'de' yyyy", Locale("pt", "BR"))

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0F172A.toInt())
        val now = Date()
        val cal = Calendar.getInstance()

        val cx = 280f
        val cy = h / 2f
        val rad = 220f

        p.style = Paint.Style.FILL
        p.color = 0xFF1E293B.toInt()
        c.drawCircle(cx, cy, rad, p)

        p.color = Color.WHITE
        p.strokeWidth = 6f
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0 - 90.0)
            c.drawLine(
                cx + (rad - 28f) * cos(a).toFloat(), cy + (rad - 28f) * sin(a).toFloat(),
                cx + (rad - 8f) * cos(a).toFloat(), cy + (rad - 8f) * sin(a).toFloat(), p
            )
        }

        val ms = cal.get(Calendar.MILLISECOND)
        val sec = cal.get(Calendar.SECOND) + ms / 1000f
        val min = cal.get(Calendar.MINUTE) + sec / 60f
        val hr = (cal.get(Calendar.HOUR) % 12) + min / 60f

        hand(c, cx, cy, hr / 12f, rad * 0.5f, 12f, Color.WHITE)
        hand(c, cx, cy, min / 60f, rad * 0.75f, 8f, Color.WHITE)
        hand(c, cx, cy, sec / 60f, rad * 0.85f, 3f, 0xFFEF4444.toInt())
        p.color = 0xFFEF4444.toInt()
        c.drawCircle(cx, cy, 10f, p)

        p.color = Color.WHITE
        p.textSize = 96f
        p.isFakeBoldText = true
        c.drawText(timeFmt.format(now), 560f, cy, p)
        p.isFakeBoldText = false
        p.textSize = 32f
        p.color = 0xFF94A3B8.toInt()
        c.drawText(dateFmt.format(now).replaceFirstChar { it.uppercase() }, 560f, cy + 56f, p)
    }

    private fun hand(c: Canvas, cx: Float, cy: Float, frac: Float, len: Float, width: Float, color: Int) {
        val a = Math.toRadians(frac * 360.0 - 90.0)
        p.color = color
        p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND
        c.drawLine(cx, cy, cx + len * cos(a).toFloat(), cy + len * sin(a).toFloat(), p)
    }
}

package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp
import com.joyconxr.net.OnlineConfig
import com.joyconxr.net.OnlineSession

/** Modo online: código de sala, avatar e conexão. Quem digitar o mesmo código aparece na sua frente. */
class OnlineApp(
    private val world: Boolean,
    private val session: OnlineSession,
    private val cfg: OnlineConfig,
    private val onConnect: () -> Unit,
    private val onDisconnect: () -> Unit,
    private val onChanged: () -> Unit,
    private val onRename: () -> Unit
) : PanelApp(
    if (world) "vrchat" else "online", if (world) "VR Chat" else "Online",
    if (world) 0xFF7C3AED.toInt() else 0xFF06B6D4.toInt(), if (world) "V" else "O"
) {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var hover = -1

    // ids de botão: 0-9 dígitos, 10 apagar, 11 sala nova, 20 conectar, 21 cor, 22 forma, 23 câmera, 24 nome
    private fun keyRect(i: Int, out: RectF) {
        val order = intArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 0, 11)
        val pos = order.indexOf(i)
        val col = pos % 3; val row = pos / 3
        out.set(580f + col * 130f, 110f + row * 86f, 700f + col * 130f, 186f + row * 86f)
    }
    private fun btnRect(id: Int, out: RectF) = when (id) {
        20 -> out.set(40f, 220f, 540f, 296f)
        21 -> out.set(40f, 312f, 280f, 384f)
        22 -> out.set(300f, 312f, 540f, 384f)
        23 -> out.set(40f, 400f, 280f, 472f)
        else -> out.set(300f, 400f, 540f, 472f)
    }
    private val btnIds get() = if (world) intArrayOf(20, 21, 22, 24) else intArrayOf(20, 21, 22, 23, 24)

    private fun hit(x: Float, y: Float): Int {
        for (i in 0..11) { keyRect(i, r); if (r.contains(x, y)) return i }
        for (b in btnIds) { btnRect(b, r); if (r.contains(x, y)) return b }
        return -1
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        p.textAlign = Paint.Align.LEFT
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 44f
        c.drawText(if (world) "VR CHAT" else "ONLINE (realidade mista)", 40f, 64f, p)
        p.isFakeBoldText = false; p.textSize = 22f; p.color = 0xFFB8C4E0.toInt()
        c.drawText(if (world) "Mundo virtual compartilhado: mesmo código de 6 dígitos que o amigo." else "Mesmo código de 6 dígitos: cada um vê o outro na sua própria casa.", 40f, 98f, p)

        // código
        p.color = 0xFF111A33.toInt(); r.set(40f, 120f, 540f, 200f); c.drawRoundRect(r, 14f, 14f, p)
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 56f; p.textAlign = Paint.Align.CENTER
        val code = cfg.room.padEnd(6, '·')
        c.drawText(code.substring(0, 3) + "  " + code.substring(3), 290f, 178f, p)
        p.isFakeBoldText = false

        val active = session.state != OnlineSession.State.IDLE
        val on = active && cfg.world == world
        btn(c, 20, if (on) "DESCONECTAR" else "CONECTAR", if (on) 0xFFB91C1C.toInt() else 0xFF15803D.toInt(), 40f)
        btn(c, 21, "COR", OnlineConfig.COLORS[cfg.colorIdx], 34f, dark = true)
        btn(c, 22, "AVATAR: ${OnlineConfig.SHAPES[cfg.shape]}", 0xFF1E293B.toInt(), 30f)
        if (!world) btn(c, 23, "CÂMERA: ${if (cfg.passthrough) "SIM" else "NÃO"}", 0xFF1E293B.toInt(), 30f)
        else {
            p.color = 0xFFB8C4E0.toInt(); p.textSize = 21f; p.textAlign = Paint.Align.LEFT
            c.drawText("Analógico esq.: andar", 48f, 428f, p)
            c.drawText("Analógico dir. ou L/R: girar", 48f, 458f, p)
        }
        btn(c, 24, "NOME: ${cfg.name.take(10)}", 0xFF1E293B.toInt(), 28f)

        for (i in 0..11) {
            keyRect(i, r)
            p.color = if (i == hover) 0xFF334155.toInt() else 0xFF1E293B.toInt()
            c.drawRoundRect(r, 14f, 14f, p)
            p.color = Color.WHITE; p.textSize = 38f; p.textAlign = Paint.Align.CENTER
            val t = when (i) { 10 -> "<"; 11 -> "NOVA"; else -> i.toString() }
            if (i == 11) p.textSize = 26f
            c.drawText(t, r.centerX(), r.centerY() + 13f, p)
        }

        p.textAlign = Paint.Align.LEFT; p.textSize = 24f
        p.color = when (session.state) {
            OnlineSession.State.ONLINE -> 0xFF4ADE80.toInt()
            OnlineSession.State.ERROR -> 0xFFF87171.toInt()
            else -> 0xFFB8C4E0.toInt()
        }
        c.drawText(session.status, 40f, 510f, p)
        p.color = 0xFFB8C4E0.toInt()
        val names = session.peers.values.map { it.name }
        c.drawText(when {
            active && cfg.world != world -> "Você está conectado no outro modo; conectar aqui troca de modo."
            names.isEmpty() -> "Na sala: só você"
            else -> "Na sala: " + names.joinToString(", ")
        }, 40f, 545f, p)
    }

    private fun btn(c: Canvas, id: Int, text: String, color: Int, size: Float, dark: Boolean = false) {
        btnRect(id, r)
        p.color = color
        c.drawRoundRect(r, 16f, 16f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(r, 16f, 16f, p) }
        p.color = if (dark) 0xFF0B1020.toInt() else Color.WHITE
        p.isFakeBoldText = true; p.textSize = size; p.textAlign = Paint.Align.CENTER
        c.drawText(text, r.centerX(), r.centerY() + size * 0.35f, p)
        p.isFakeBoldText = false
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        val h = hit(x, y)
        hover = h
        if (action != DOWN || h < 0) return
        when (h) {
            in 0..9 -> if (cfg.room.length < 6 && session.state == OnlineSession.State.IDLE) { cfg.room += h; onChanged() }
            10 -> if (cfg.room.isNotEmpty() && session.state == OnlineSession.State.IDLE) { cfg.room = cfg.room.dropLast(1); onChanged() }
            11 -> if (session.state == OnlineSession.State.IDLE) {
                cfg.room = (100000 + java.security.SecureRandom().nextInt(900000)).toString(); onChanged()
            }
            20 -> if (session.state != OnlineSession.State.IDLE && cfg.world == world) onDisconnect()
                else if (cfg.room.length == 6) onConnect()
            21 -> { cfg.colorIdx = (cfg.colorIdx + 1) % OnlineConfig.COLORS.size; onChanged() }
            22 -> { cfg.shape = (cfg.shape + 1) % OnlineConfig.SHAPES.size; onChanged() }
            23 -> { cfg.passthrough = !cfg.passthrough; onChanged() }
            24 -> onRename()
        }
    }
}

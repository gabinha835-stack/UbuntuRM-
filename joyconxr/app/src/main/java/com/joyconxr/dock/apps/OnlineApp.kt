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
    private val onRename: () -> Unit,
    private val onSolo: () -> Unit = {},
    private val soloActive: () -> Boolean = { false },
    private val cam: CameraControls? = null,
    private val isRecording: () -> Boolean = { false },
    private val elapsedMs: () -> Long = { 0L },
    private val onRecord: () -> Unit = {},
    private val maps: MapsApp? = null
) : PanelApp(
    if (world) "vrchat" else "online", if (world) "VR Chat" else "Online",
    if (world) 0xFF7C3AED.toInt() else 0xFF06B6D4.toInt(), if (world) "V" else "O"
) {

    init { maps?.onClose = { mapsPage = false } }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var hover = -1
    private var camPage = false
    private val camRects = listOf(
        RectF(40f, 130f, 520f, 200f), RectF(540f, 130f, 980f, 200f),
        RectF(40f, 216f, 520f, 286f), RectF(540f, 216f, 980f, 286f),
        RectF(40f, 302f, 520f, 372f), RectF(540f, 302f, 980f, 372f),
        RectF(40f, 410f, 520f, 480f)
    )
    private val camOpenRect = RectF(580f, 462f, 770f, 528f)
    private val mapsOpenRect = RectF(780f, 462f, 970f, 528f)
    private var mapsPage = false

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
    private val btnIds get() = intArrayOf(20, 21, 22, 23, 24)

    private fun hit(x: Float, y: Float): Int {
        if (mapsPage) return -1
        if (camPage) { for ((i, rr) in camRects.withIndex()) if (rr.contains(x, y)) return 30 + i; return -1 }
        if (world && cam != null && camOpenRect.contains(x, y)) return 25
        if (world && maps != null && mapsOpenRect.contains(x, y)) return 26
        for (i in 0..11) { keyRect(i, r); if (r.contains(x, y)) return i }
        for (b in btnIds) { btnRect(b, r); if (r.contains(x, y)) return b }
        return -1
    }

    private fun renderCamPage(c: Canvas) {
        val cm = cam ?: return
        c.drawColor(0xFF0B1020.toInt())
        p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 44f
        c.drawText("CÂMERA DO MUNDO", 40f, 64f, p)
        p.isFakeBoldText = false; p.textSize = 22f; p.color = 0xFFB8C4E0.toInt()
        c.drawText("A câmera fica solta: segure ZL/ZR (pinça) perto dela, leve para onde quiser e solte. A tela dela fica na mão esquerda.", 40f, 100f, p)
        val on = cm.on(); val rec = isRecording()
        val labels = listOf(
            if (on) "CÂMERA: LIGADA" else "CÂMERA: DESLIGADA",
            if (cm.portrait()) "EM PÉ (9:16)" else "DEITADO (16:9)",
            "TRAZER A CÂMERA",
            "VIRAR PRA MIM",
            if (cm.level()) "HORIZONTE: NIVELADO" else "HORIZONTE: LIVRE",
            if (rec) "■  PARAR" else "●  GRAVAR",
            "VOLTAR"
        )
        for ((i, rr) in camRects.withIndex()) {
            p.color = when {
                i == 0 && on -> 0xFF2563EB.toInt()
                i == 5 -> if (rec) 0xFF334155.toInt() else 0xFFDC2626.toInt()
                else -> 0xFF1E293B.toInt()
            }
            c.drawRoundRect(rr, 18f, 18f, p)
            if (hover == 30 + i) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 18f, 18f, p) }
            p.color = if (i in 1..4 && !on) 0xFF64748B.toInt() else Color.WHITE
            p.textSize = 28f; p.isFakeBoldText = true; p.textAlign = Paint.Align.CENTER
            c.drawText(labels[i], rr.centerX(), rr.centerY() + 10f, p)
            p.isFakeBoldText = false
        }
        p.textAlign = Paint.Align.LEFT; p.textSize = 26f
        if (rec) {
            val sec = elapsedMs() / 1000
            p.color = 0xFFEF4444.toInt(); c.drawText("● gravando %02d:%02d".format(sec / 60, sec % 60), 560f, 450f, p)
        } else { p.color = 0xFFB8C4E0.toInt(); c.drawText(if (on) "Pronto para gravar pela câmera." else "Ligue a câmera para gravar por ela.", 560f, 450f, p) }
        p.textSize = 20f; p.color = 0xFF94A3B8.toInt()
        c.drawText("Escolha o formato antes de gravar. O vídeo vai para Filmes/Dayly.", 40f, 520f, p)
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        if (mapsPage && maps != null) { maps.render(c, w, h, dtMs); return }
        if (camPage && cam != null) { renderCamPage(c); return }
        c.drawColor(0xFF0B1020.toInt())
        p.textAlign = Paint.Align.LEFT
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 44f
        c.drawText(if (world) "VR CHAT" else "ONLINE (realidade mista)", 40f, 64f, p)
        p.isFakeBoldText = false; p.textSize = 22f; p.color = 0xFFB8C4E0.toInt()
        c.drawText(if (world) "Código igual ao do amigo, ou SEM SALA para explorar. Analógico anda; dir. ou L/R giram." else "Mesmo código de 6 dígitos: cada um vê o outro na sua própria casa.", 40f, 98f, p)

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
        else btn(c, 23, if (soloActive()) "SAIR DO MUNDO" else "SEM SALA", if (soloActive()) 0xFFB91C1C.toInt() else 0xFF7C3AED.toInt(), 30f)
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

        if (world && cam != null) {
            p.color = if (cam.on()) 0xFF2563EB.toInt() else 0xFF7C3AED.toInt()
            c.drawRoundRect(camOpenRect, 16f, 16f, p)
            if (hover == 25) { p.color = 0x33FFFFFF; c.drawRoundRect(camOpenRect, 16f, 16f, p) }
            p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 28f; p.textAlign = Paint.Align.CENTER
            c.drawText("CÂMERA", camOpenRect.centerX(), camOpenRect.centerY() + 10f, p)
            p.isFakeBoldText = false
        }
        if (world && maps != null) {
            p.color = 0xFF14B8A6.toInt()
            c.drawRoundRect(mapsOpenRect, 16f, 16f, p)
            if (hover == 26) { p.color = 0x33FFFFFF; c.drawRoundRect(mapsOpenRect, 16f, 16f, p) }
            p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 28f; p.textAlign = Paint.Align.CENTER
            c.drawText("MAPAS", mapsOpenRect.centerX(), mapsOpenRect.centerY() + 10f, p)
            p.isFakeBoldText = false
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
        if (mapsPage && maps != null) { maps.onPointer(x, y, action); return }
        val h = hit(x, y)
        hover = h
        if (action != DOWN || h < 0) return
        val cm = cam
        when (h) {
            25 -> camPage = true
            26 -> mapsPage = true
            30 -> cm?.toggleOn?.invoke()
            31 -> cm?.togglePortrait?.invoke()
            32 -> cm?.bring?.invoke()
            33 -> cm?.selfie?.invoke()
            34 -> cm?.toggleLevel?.invoke()
            35 -> onRecord()
            36 -> camPage = false
        }
        if (h >= 25) return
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
            23 -> if (world) onSolo() else { cfg.passthrough = !cfg.passthrough; onChanged() }
            24 -> onRename()
        }
    }
}

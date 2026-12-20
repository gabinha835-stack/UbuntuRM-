package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp
import com.joyconxr.net.Friend
import com.joyconxr.net.FriendsManager
import com.joyconxr.net.PresenceStatus

/** Lista de amigos com status, pedidos pendentes, código de amigo e troca de status. */
class FriendsApp(
    private val fm: FriendsManager,
    private val onAdd: () -> Unit,
    private val onCopy: () -> Unit
) : PanelApp("friends", "Amigos", 0xFFEC4899.toInt(), "A") {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var scroll = 0f
    private var contentH = 0f
    private var hover = ""
    private var confirmId = ""
    private var confirmAt = 0L

    private class Row(val kind: Int, val f: Friend?, val text: String = "")   // 0 cabeçalho, 1 pedido, 2 amigo, 3 enviado
    private val rowH = 66f
    private val listTop = 190f

    private fun rows(): List<Row> {
        val out = ArrayList<Row>()
        val inc = fm.friends.filter { it.state == Friend.STATE_IN }
        val fr = fm.friends.filter { it.state == Friend.STATE_FRIEND }
            .sortedWith(compareBy({ it.effective() == PresenceStatus.OFFLINE }, { it.name.lowercase() }))
        val outg = fm.friends.filter { it.state == Friend.STATE_OUT }
        if (inc.isNotEmpty()) { out += Row(0, null, "PEDIDOS (${inc.size})"); inc.forEach { out += Row(1, it) } }
        out += Row(0, null, "AMIGOS (${fr.size}) — ${fr.count { it.effective() != PresenceStatus.OFFLINE }} online")
        if (fr.isEmpty()) out += Row(4, null, "Ninguém ainda. Toque em ADICIONAR e cole o código do amigo.")
        fr.forEach { out += Row(2, it) }
        if (outg.isNotEmpty()) { out += Row(0, null, "AGUARDANDO ACEITAR (${outg.size})"); outg.forEach { out += Row(3, it) } }
        return out
    }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt())
        hitRects.clear()
        // ---- topo: perfil
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 40f; p.color = Color.WHITE
        c.drawText("AMIGOS", 28f, 54f, p)
        p.isFakeBoldText = false; p.textSize = 22f; p.color = 0xFFB8C4E0.toInt()
        c.drawText("Seu código de amigo:", 28f, 92f, p)
        p.color = Color.WHITE; p.isFakeBoldText = true; p.textSize = 30f
        c.drawText(fm.myCode, 28f, 130f, p)
        p.isFakeBoldText = false; p.textSize = 20f
        p.color = if (fm.connected) 0xFF4ADE80.toInt() else 0xFFF87171.toInt()
        c.drawText(if (fm.connected) "conectado ao serviço de presença" else "sem conexão com o serviço", 28f, 160f, p)

        btn(c, "status", 520f, 24f, 1000f, 84f, fm.myStatus.color, "STATUS: " + fm.myStatus.label.uppercase(), true)
        btn(c, "add", 520f, 100f, 755f, 160f, 0xFF15803D.toInt(), "+ ADICIONAR")
        btn(c, "copy", 765f, 100f, 1000f, 160f, 0xFF1E293B.toInt(), "COPIAR CÓDIGO")

        // ---- lista
        val rs = rows()
        contentH = rs.size * rowH
        val viewH = h - listTop - 8f
        scroll = scroll.coerceIn(0f, (contentH - viewH).coerceAtLeast(0f))
        c.save(); c.clipRect(0f, listTop, w.toFloat(), h.toFloat())
        var y = listTop - scroll
        val now = System.currentTimeMillis()
        for (row in rs) {
            if (y + rowH > listTop && y < h) drawRow(c, row, y, now)
            y += rowH
        }
        c.restore()
        if (contentH > viewH) {   // barra de rolagem
            p.color = 0x55FFFFFF
            val th = viewH * viewH / contentH
            val ty = listTop + (viewH - th) * (scroll / (contentH - viewH))
            r.set(w - 8f, ty, w - 3f, ty + th); c.drawRoundRect(r, 3f, 3f, p)
        }
    }

    private fun drawRow(c: Canvas, row: Row, y: Float, now: Long) {
        p.textAlign = Paint.Align.LEFT
        when (row.kind) {
            0 -> { p.color = 0xFF7C89B0.toInt(); p.textSize = 20f; p.isFakeBoldText = true; c.drawText(row.text, 28f, y + 44f, p); p.isFakeBoldText = false }
            4 -> { p.color = 0xFF7C89B0.toInt(); p.textSize = 22f; c.drawText(row.text, 28f, y + 40f, p) }
            else -> {
                val f = row.f!!
                p.color = 0xFF111A33.toInt(); r.set(20f, y + 4f, 1004f, y + rowH - 4f); c.drawRoundRect(r, 14f, 14f, p)
                val st = if (row.kind == 2) f.effective(now) else PresenceStatus.OFFLINE
                // bolinha de status
                p.color = if (row.kind == 2) st.color else 0xFF64748B.toInt()
                c.drawCircle(52f, y + rowH / 2f, 11f, p)
                p.color = Color.WHITE; p.textSize = 28f; p.isFakeBoldText = true
                c.drawText(f.name, 80f, y + 32f, p); p.isFakeBoldText = false
                p.textSize = 19f; p.color = 0xFFB8C4E0.toInt()
                val sub = when (row.kind) {
                    1 -> "quer ser seu amigo"
                    3 -> "pedido enviado, esperando aceitar"
                    else -> when {
                        st != PresenceStatus.OFFLINE -> st.label + if (f.activity.isNotEmpty()) " — ${f.activity}" else ""
                        f.lastSeen > 0 -> "Offline, visto ${FriendsManager.ago(now - f.lastSeen)}"
                        else -> "Offline"
                    }
                }
                c.drawText(sub, 80f, y + 54f, p)
                when (row.kind) {
                    1 -> { rowBtn(c, "acc:${f.id}", 700f, y, 845f, 0xFF15803D.toInt(), "ACEITAR"); rowBtn(c, "dec:${f.id}", 855f, y, 995f, 0xFFB91C1C.toInt(), "RECUSAR") }
                    3 -> rowBtn(c, "rem:${f.id}", 845f, y, 995f, 0xFF334155.toInt(), "CANCELAR")
                    else -> {
                        val confirm = confirmId == f.id && now - confirmAt < 3000
                        rowBtn(c, "rem:${f.id}", 845f, y, 995f, if (confirm) 0xFFB91C1C.toInt() else 0xFF334155.toInt(), if (confirm) "CONFIRMAR?" else "REMOVER")
                    }
                }
            }
        }
    }

    // ---- botões e acerto

    private fun rowBtn(c: Canvas, id: String, x0: Float, y: Float, x1: Float, color: Int, text: String) {
        val rr = RectF(x0, y + 12f, x1, y + rowH - 12f)
        p.color = color; c.drawRoundRect(rr, 10f, 10f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 10f, 10f, p) }
        p.color = Color.WHITE; p.textSize = 18f; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hitRects[id] = rr
    }

    private val hitRects = HashMap<String, RectF>()

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String, dark: Boolean = false) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 14f, 14f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 14f, 14f, p) }
        p.color = if (dark) 0xFF0B1020.toInt() else Color.WHITE
        p.textSize = 24f; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hitRects[id] = rr
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        var h = ""
        for ((id, rr) in hitRects) {
            if (!rr.contains(x, y)) continue
            if (id.contains(':') && y < listTop) continue
            h = id; break
        }
        hover = h
        if (action != DOWN || h.isEmpty()) return
        when {
            h == "status" -> {
                val order = listOf(PresenceStatus.ONLINE, PresenceStatus.AWAY, PresenceStatus.SLEEPING, PresenceStatus.BUSY, PresenceStatus.INVISIBLE)
                fm.setStatus(order[(order.indexOf(fm.myStatus) + 1) % order.size])
            }
            h == "add" -> onAdd()
            h == "copy" -> onCopy()
            else -> {
                val id = h.substringAfter(':')
                val f = fm.friends.find { it.id == id } ?: return
                when (h.substringBefore(':')) {
                    "acc" -> fm.accept(f)
                    "dec" -> fm.decline(f)
                    "rem" -> {
                        if (f.state == Friend.STATE_FRIEND) {
                            if (confirmId == f.id && System.currentTimeMillis() - confirmAt < 3000) { fm.remove(f); confirmId = "" }
                            else { confirmId = f.id; confirmAt = System.currentTimeMillis() }
                        } else fm.remove(f)
                    }
                }
            }
        }
    }


    override fun onScroll(dy: Float) { scroll += dy * 40f }
}

package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.account.AccountManager
import com.joyconxr.dock.PanelApp

/** Conta local e perfil. Os campos de e-mail/senha abrem diálogos do Android na tela do celular. */
class AccountApp(
    private val acc: AccountManager,
    private val onLogin: () -> Unit,
    private val onCreate: () -> Unit,
    private val onSave: () -> Unit,
    private val onLogout: () -> Unit,
    private val onDelete: () -> Unit,
    private val onExport: () -> Unit,
    private val onImport: () -> Unit
) : PanelApp("account", "Conta", 0xFFF97316.toInt(), "P") {

    override val renderIntervalMs: Long = 150L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hits = LinkedHashMap<String, RectF>()
    private var hover = ""
    private var confirmAt = 0L

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt()); hits.clear()
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 40f; p.color = Color.WHITE
        c.drawText("Conta e perfil", 28f, 56f, p); p.isFakeBoldText = false
        val email = acc.email()
        p.textSize = 26f; p.color = 0xFFB8C4E0.toInt()
        c.drawText(if (email == null) "Você não está conectado." else "Conectado como $email", 28f, 110f, p)
        p.textSize = 20f; p.color = 0xFF94A3B8.toInt()
        c.drawText("A conta fica só neste aparelho (sem servidor): não sincroniza com outros celulares", 28f, 146f, p)
        c.drawText("e a senha não pode ser recuperada. Para levar o perfil a outro aparelho use o backup em arquivo.", 28f, 174f, p)
        if (email == null) {
            btn(c, "login", 28f, 230f, 508f, 320f, 0xFF2563EB.toInt(), "ENTRAR")
            btn(c, "create", 524f, 230f, 996f, 320f, 0xFF15803D.toInt(), "CRIAR CONTA")
        } else {
            btn(c, "save", 28f, 230f, 508f, 320f, 0xFF2563EB.toInt(), "SALVAR PERFIL AGORA")
            btn(c, "logout", 524f, 230f, 996f, 320f, 0xFF334155.toInt(), "SAIR DA CONTA")
            val conf = System.currentTimeMillis() - confirmAt < 3000
            btn(c, "delete", 28f, 340f, 508f, 420f, 0xFFB91C1C.toInt(), if (conf) "CONFIRMAR? APAGA A CONTA" else "APAGAR CONTA")
            p.textSize = 20f; p.color = 0xFF94A3B8.toInt(); p.textAlign = Paint.Align.LEFT
            c.drawText("O perfil é salvo sozinho ao sair da conta ou fechar o app.", 28f, 460f, p)
        }
        btn(c, "export", 28f, 480f, 508f, 556f, 0xFF7C3AED.toInt(), "EXPORTAR BACKUP")
        btn(c, "import", 524f, 480f, 996f, 556f, 0xFF0F766E.toInt(), "IMPORTAR BACKUP")
    }

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 16f, 16f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 16f, 16f, p) }
        p.color = Color.WHITE; p.textSize = 26f; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hits[id] = rr
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hover = hits.entries.firstOrNull { it.value.contains(x, y) }?.key ?: ""
        if (action != DOWN || hover.isEmpty()) return
        when (hover) {
            "login" -> onLogin(); "create" -> onCreate(); "save" -> onSave(); "logout" -> onLogout(); "export" -> onExport(); "import" -> onImport()
            "delete" -> if (System.currentTimeMillis() - confirmAt < 3000) { confirmAt = 0; onDelete() } else confirmAt = System.currentTimeMillis()
        }
    }
}

package com.joyconxr.dock.apps

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.joyconxr.dock.PanelApp

/**
 * Tutorial de primeira vez com passos de calibração. Os botões de ação chamam funções reais do app
 * ([onAction]): recentralizar, calibrar o giroscópio, abrir apps do dock.
 */
class TutorialApp(
    private val onAction: (String) -> Unit,
    private val onFinish: () -> Unit
) : PanelApp("tutorial", "Tutorial", 0xFFEAB308.toInt(), "?") {

    private class Page(val title: String, val lines: List<String>, val actions: List<Pair<String, String>> = emptyList())

    private val pages = listOf(
        Page("Bem-vindo ao Dayly", listOf(
            "O Dayly transforma o celular na VR Box (ou tela cheia) em um espaço com dock de apps,",
            "controles virtuais e mãos. Aponte a linha para um app e use o gatilho (ZL/ZR) ou a pinça.",
            "Este guia leva cerca de 2 minutos. Dá para reabrir pelo app Tutorial.")),
        Page("1. Conectar os controles", listOf(
            "Pareie os Joy-Cons no Bluetooth do Android. Eles aparecem como controles de jogo:",
            "botões e analógicos funcionam sempre.",
            "O giroscópio (IMU) dos Joy-Cons não é lido pelo Android sem root; por isso existem",
            "os modos de rastreio abaixo. Sem controles, use a TELA CHEIA com botões na tela.")),
        Page("2. Como rastrear", listOf(
            "COR: a câmera acha a cor do Joy-Con (escolha o modelo no app Cores).",
            "MÃOS: Config → Rastreio → MODO MÃOS liga/desliga o modo mãos (sem Joy-Con).",
            "GIRO DIGITAL: celulares sem giroscópio usam bússola e acelerômetro.",
            "Em Config → Rastreio você liga e desliga cada um."),
            listOf("cores" to "ABRIR CORES")),
        Page("3. Gestos (modo mãos)", listOf(
            "Ligue em Config → Rastreio → MODO MÃOS (o ✌ não liga mais).",
            "Uma linha sai de cada mão; a PINÇA (polegar + indicador) clica.",
            "👆  só o indicador pra cima: abre o menu da mão. Esquerda: − (recentralizar).",
            "Direita: + (alterna sala/realidade mista). Com o menu aberto, faça a pinça para executar.")),
        Page("4. Botões do Joy-Con", listOf(
            "+  alterna entre a sala 360° e a realidade mista (câmera).",
            "−  curto mostra/esconde o dock; segurando 0,7 s recentraliza tudo.",
            "B  fecha o jogo aberto ou esconde o dock.   ZL/ZR  clica no ponteiro.")),
        Page("5. Calibração", listOf(
            "Fique em pé olhando para a frente e segure os controles à sua frente.",
            "1) RECENTRALIZAR define a frente.  2) CALIBRAR GIRO: controles PARADOS por 2 s.",
            "3) Se usa cor, confira o modelo em CORES."),
            listOf("recenter" to "RECENTRALIZAR", "gyro" to "CALIBRAR GIRO", "cores" to "ABRIR CORES")),
        Page("6. Apps, loja e conta", listOf(
            "TODOS: apps do Dayly e do Android (abrir, fixar, parar e desinstalar com Shizuku).",
            "LOJA: instale apps e sites no dock.  CONTA: perfil local com e-mail e senha.",
            "Dá para definir o Dayly como launcher do Android pelo botão LAUNCHER em Todos."),
            listOf("apps" to "TODOS OS APPS", "store" to "LOJA", "account" to "CONTA"))
    )

    override val renderIntervalMs: Long = 100L
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hits = LinkedHashMap<String, RectF>()
    private var page = 0
    private var hover = ""
    private var note = ""

    override fun onStart() { page = 0; note = "" }

    override fun render(c: Canvas, w: Int, h: Int, dtMs: Long) {
        c.drawColor(0xFF0B1020.toInt()); hits.clear()
        val pg = pages[page]
        p.textAlign = Paint.Align.LEFT; p.isFakeBoldText = true; p.textSize = 40f; p.color = Color.WHITE
        c.drawText(pg.title, 28f, 62f, p); p.isFakeBoldText = false
        p.textSize = 25f; p.color = 0xFFD5DEF5.toInt()
        var y = 120f
        for (l in pg.lines) { c.drawText(l, 28f, y, p); y += 40f }
        var x = 28f
        val ay = maxOf(y + 20f, 330f)
        for ((id, label) in pg.actions) {
            val wBtn = 40f + label.length * 15f
            btn(c, "a:$id", x, ay, x + wBtn, ay + 76f, 0xFF4F46E5.toInt(), label); x += wBtn + 16f
        }
        if (note.isNotEmpty()) { p.color = 0xFF86EFAC.toInt(); p.textSize = 22f; c.drawText(note, 28f, ay + 112f, p) }
        // rodapé
        p.color = 0xFF64748B.toInt(); p.textSize = 20f
        c.drawText("${page + 1} / ${pages.size}", w / 2f - 24f, h - 26f, p)
        if (page > 0) btn(c, "prev", 28f, h - 84f, 218f, h - 14f, 0xFF334155.toInt(), "◀ VOLTAR")
        if (page < pages.size - 1) btn(c, "next", w - 218f, h - 84f, w - 28f, h - 14f, 0xFF15803D.toInt(), "PRÓXIMO ▶")
        else btn(c, "end", w - 258f, h - 84f, w - 28f, h - 14f, 0xFF15803D.toInt(), "CONCLUIR")
        btn(c, "skip", w / 2f + 60f, h - 84f, w / 2f + 240f, h - 14f, 0xFF1E293B.toInt(), "PULAR")
    }

    private fun btn(c: Canvas, id: String, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, text: String) {
        val rr = RectF(x0, y0, x1, y1)
        p.color = color; c.drawRoundRect(rr, 16f, 16f, p)
        if (id == hover) { p.color = 0x33FFFFFF; c.drawRoundRect(rr, 16f, 16f, p) }
        p.color = Color.WHITE; p.textSize = 22f; p.isFakeBoldText = true
        centerText(c, text, rr.centerX(), rr.centerY(), p); p.isFakeBoldText = false
        hits[id] = rr
    }

    override fun onPointer(x: Float, y: Float, action: Int) {
        hover = hits.entries.firstOrNull { it.value.contains(x, y) }?.key ?: ""
        if (action != DOWN || hover.isEmpty()) return
        when {
            hover == "prev" -> { page = (page - 1).coerceAtLeast(0); note = "" }
            hover == "next" -> { page = (page + 1).coerceAtMost(pages.size - 1); note = "" }
            hover == "end" || hover == "skip" -> onFinish()
            hover.startsWith("a:") -> {
                val a = hover.substring(2)
                onAction(a)
                note = when (a) { "recenter" -> "Recentralizado."; "gyro" -> "Calibrando: mantenha os controles parados 2 s."; else -> "" }
            }
        }
    }
}

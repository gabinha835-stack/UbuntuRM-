package com.joyconxr.emrd

import android.content.Context
import com.joyconxr.render.VRRenderer

/** Liga a lista de jogos instalados, o jogo em execução e o renderer. */
class EmrdController(
    private val ctx: Context,
    val store: EmrdStore,
    private val renderer: VRRenderer,
    val pickFile: () -> Unit,
    private val toast: (String) -> Unit
) {
    @Volatile var current: EmrdRuntime? = null; private set
    @Volatile var message = ""
    @Volatile var version = 0; private set

    fun games() = store.list()

    fun play(m: EmrdManifest) {
        stop()
        val rt = EmrdRuntime(ctx, m, store.dirOf(m.id))
        current = rt; renderer.emrd = rt
        rt.start()
        toast("\"${m.name}\" iniciado. Feche o dock para jogar.")
    }

    fun stop() {
        current?.stop()
        current = null; renderer.emrd = null
    }

    fun remove(id: String) {
        if (current?.man?.id == id) stop()
        store.remove(id); version++
        message = "Jogo removido."
    }

    fun installFrom(open: () -> java.io.InputStream?) {
        Thread({
            try {
                val input = open() ?: throw EmrdException("Não consegui abrir o arquivo.")
                val m = input.use { store.install(it) }
                message = "Instalado: ${m.name} ${m.version}"; version++
                toast(message)
            } catch (e: EmrdException) { message = "Não instalei: ${e.message}"; toast(message)
            } catch (e: Exception) { message = "Não instalei: arquivo inválido (${e.javaClass.simpleName})."; toast(message) }
        }, "emrd-install").start()
    }
}

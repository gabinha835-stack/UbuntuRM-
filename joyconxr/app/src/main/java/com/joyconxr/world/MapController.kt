package com.joyconxr.world

import com.joyconxr.net.OnlineSession
import com.joyconxr.render.VRRenderer

/** Liga painel, renderer e rede: mapa ativo, editor e compartilhamento com a sala. */
class MapController(
    val store: MapStore,
    private val renderer: VRRenderer,
    private val session: OnlineSession,
    private val toast: (String) -> Unit,
    private val askName: (String, (String) -> Unit) -> Unit
) {
    val editor = MapEditor()
    @Volatile var activeId: String? = null; private set
    @Volatile var fromHost = false; private set
    val active: MapData? get() = renderer.activeMap
    val sharing get() = session.isSharingMap
    @Volatile var version = 0; private set      // muda a cada alteração de lista (painéis atualizam)

    init {
        renderer.mapEditor = editor
        session.onMapReceived = { blob -> onReceived(blob) }
        session.onMapCleared = { onHostCleared() }
    }

    private fun teleportSpawn(m: MapData) { renderer.rigX = m.spawnX; renderer.rigZ = m.spawnZ }
    private fun teleportLobby() {
        val a = Math.toRadians((Math.abs(session.myId.hashCode()) % 360).toDouble())
        renderer.rigX = (3.5 * Math.sin(a)).toFloat(); renderer.rigZ = (3.5 * Math.cos(a)).toFloat()
    }

    private fun setActive(m: MapData?, id: String?, host: Boolean) {
        renderer.activeMap = m
        editor.map = m
        activeId = id; fromHost = host
        version++
    }

    fun create(kind: Int, size: Int, theme: Int) {
        val m = if (kind < 0) MapData("Mapa novo").also { it.floorColor = THEME_FLOOR[theme.coerceIn(0, 3)] }
                else MapTemplates.build(kind, size, theme)
        val id = store.newId()
        store.save(id, m)
        edit(id)
    }

    fun edit(id: String) {
        val m = store.load(id) ?: run { toast("Não consegui abrir esse mapa."); return }
        session.unshareMap()
        setActive(m, id, false)
        teleportSpawn(m)
        editor.undo.clear(); editor.active = true
        toast("Editando \"${m.name}\". Feche o dock: ZR/R/A coloca, ZL/L apaga.")
    }

    fun save() {
        val m = active ?: return; val id = activeId ?: return
        if (fromHost) return
        store.save(id, m); version++
        if (sharing) session.shareMap(m.encode())
        editor.message = "Salvo (${m.blocks.size} blocos)."
    }

    fun use(id: String) {
        val m = store.load(id) ?: run { toast("Não consegui abrir esse mapa."); return }
        editor.active = false
        setActive(m, id, false)
        teleportSpawn(m)
        session.shareMap(m.encode())
        toast(if (session.state == OnlineSession.State.ONLINE) "Mapa \"${m.name}\" ativo e compartilhado com a sala."
              else "Mapa \"${m.name}\" ativo. Quem entrar na sala depois que você conectar recebe o mapa.")
    }

    /** Do editor: salva e passa a compartilhar com a sala. */
    fun shareCurrent() {
        val m = active ?: return
        if (fromHost) return
        save()
        editor.active = false
        session.shareMap(m.encode())
        toast("Compartilhando \"${m.name}\" com a sala.")
    }

    fun closeEditor() { save(); editor.active = false }

    fun rename() {
        val m = active ?: return
        if (fromHost) return
        askName(m.name) { n -> m.name = n.take(24); save() }
    }

    fun delete(id: String) {
        if (id == activeId && !fromHost) exit()
        store.delete(id); version++
    }

    fun exit() {
        editor.active = false
        session.unshareMap()
        val had = active != null
        setActive(null, null, false)
        if (had) teleportLobby()
    }

    private fun onReceived(blob: ByteArray) {
        val m = MapData.decode(blob) ?: return
        editor.active = false
        setActive(m, null, true)
        teleportSpawn(m)
        toast("Mapa \"${m.name}\" recebido do dono da sala.")
    }

    private fun onHostCleared() {
        if (!fromHost) return
        setActive(null, null, false)
        teleportLobby()
        toast("O dono saiu do mapa: de volta ao lobby.")
    }

    companion object { val THEME_FLOOR = intArrayOf(2, 13, 7, 15) }
}

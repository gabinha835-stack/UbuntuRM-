package com.joyconxr.dock

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Atalho de site que vira um app do dock (abre no navegador do dock). */
data class WebEntry(val id: String, val name: String, val url: String, val color: Int)

/** Descrição de um app embutido, para a loja. */
class AppMeta(val id: String, val desc: String, val category: String, val removable: Boolean)

/**
 * Quem está instalado, quem está fixado na barra e os atalhos criados pelo usuário (sites e apps Android).
 * Persistido em SharedPreferences. A barra comporta [Dock.MAX_BAR] ícones; o resto fica em "Todos os apps".
 */
class AppCatalog(
    private val prefs: SharedPreferences,
    private val makeWeb: (WebEntry) -> PanelApp,
    private val makeApk: (String, String) -> PanelApp
) {
    val metas = listOf(
        AppMeta("allapps", "Todos os apps do Dayly e do Android, com Shizuku.", "Sistema", false),
        AppMeta("store", "Instale e remova apps e sites do dock.", "Sistema", false),
        AppMeta("settings", "Todos os botões de configuração.", "Sistema", false),
        AppMeta("account", "Conta local e perfis salvos.", "Sistema", false),
        AppMeta("tutorial", "Passo a passo e calibração.", "Sistema", false),
        AppMeta("about", "Créditos, licenças e diagnóstico para copiar.", "Sistema", false),
        AppMeta("models", "Troca o modelo 3D dos controles.", "Controles", true),
        AppMeta("colors", "Cor dos Joy-Cons para o rastreio.", "Controles", true),
        AppMeta("hands", "Câmera com aura neon nas mãos.", "Controles", true),
        AppMeta("browser", "Navegador web.", "Internet", true),
        AppMeta("friends", "Amigos, status e códigos.", "Social", true),
        AppMeta("online", "Realidade mista online com avatares.", "Social", true),
        AppMeta("vrchat", "Mundo VR com espelho e sala.", "Social", true),
        AppMeta("body", "Rastreio de corpo inteiro com a câmera de outro celular (Dayly Body).", "Controles", true),
        AppMeta("maps", "Crie mapas para o VR Chat (modelos ou blocos) e compartilhe com a sala.", "Social", true),
        AppMeta("avatars", "Seus avatares .vrm para o espelho do VR Chat.", "Social", true),
        AppMeta("saber", "Beat Saber com sabres no lugar dos controles.", "Jogos", true),
        AppMeta("emrd", "Instale e jogue jogos .emrd (Lua), como o Gorilla Tag MR.", "Jogos", true),
        AppMeta("pong", "Pong.", "Jogos", true),
        AppMeta("fruits", "Ninja de frutas: corte com a espada, fuja das bombas.", "Jogos", true),
        AppMeta("tennis", "Tênis de mesa contra o computador.", "Jogos", true),
        AppMeta("shoot", "Tiro ao alvo com pistola.", "Jogos", true),
        AppMeta("paint", "Quadro de desenho.", "Ferramentas", true),
        AppMeta("clock", "Relógio.", "Ferramentas", true),
        AppMeta("recorder", "Grava a cena em vídeo 16:9 na galeria.", "Ferramentas", true)
    )

    val installed = LinkedHashSet<String>()
    val pinned = ArrayList<String>()
    val web = ArrayList<WebEntry>()
    val apk = LinkedHashMap<String, String>()      // pacote -> nome
    private var dock: Dock? = null

    init { load() }

    private fun load() {
        val coreIds = metas.filter { !it.removable }.map { it.id }
        val saved = prefs.getString("dockInstalled", null)
        installed.addAll(coreIds)
        if (saved == null) installed.addAll(metas.map { it.id }) else {
            installed.addAll(saved.split(",").filter { it.isNotBlank() })
            // apps novos (adicionados em versões posteriores) entram instalados uma única vez
            val known = (prefs.getString("dockKnown", null) ?: "").split(",").filter { it.isNotBlank() }.toSet()
            if (known.isNotEmpty()) metas.filter { it.id !in known }.forEach { installed.add(it.id) }
            else listOf("fruits", "tennis", "shoot").forEach { installed.add(it) }
        }
        prefs.edit().putString("dockKnown", metas.joinToString(",") { it.id }).apply()
        val savedPins = prefs.getString("dockPinned", null)
        pinned.addAll(
            if (savedPins == null) listOf("allapps", "store", "settings", "models", "browser", "friends", "vrchat")
            else savedPins.split(",").filter { it.isNotBlank() }
        )
        try {
            val ja = JSONArray(prefs.getString("dockWeb", "[]"))
            for (i in 0 until ja.length()) {
                val o = ja.getJSONObject(i)
                web.add(WebEntry(o.getString("id"), o.getString("name"), o.getString("url"), o.optInt("color", 0xFF3B82F6.toInt())))
            }
            val jb = JSONArray(prefs.getString("dockApk", "[]"))
            for (i in 0 until jb.length()) { val o = jb.getJSONObject(i); apk[o.getString("pkg")] = o.getString("name") }
        } catch (_: Exception) {}
    }

    private fun save() {
        val ja = JSONArray(); web.forEach { ja.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("color", it.color)) }
        val jb = JSONArray(); apk.forEach { (k, v) -> jb.put(JSONObject().put("pkg", k).put("name", v)) }
        prefs.edit().putString("dockInstalled", installed.joinToString(","))
            .putString("dockPinned", pinned.joinToString(","))
            .putString("dockWeb", ja.toString()).putString("dockApk", jb.toString()).apply()
    }

    /** Apps dinâmicos que precisam existir quando o dock é criado. */
    fun dynamicApps(): List<PanelApp> = web.map(makeWeb) + apk.map { (p, n) -> makeApk(p, n) }

    fun attach(d: Dock) { dock = d; sync() }

    /** Empurra o estado para o dock. */
    fun sync() {
        val d = dock ?: return
        d.installed = installed + web.map { it.id } + apk.keys.map { "apk:$it" }
        d.pinned = pinned.toList()
    }

    fun isInstalled(id: String) = id in installed
    fun isPinned(id: String) = id in pinned

    fun install(id: String) { installed.add(id); save(); sync() }

    /** Remove do dock (e da barra). Falso se for app do sistema. */
    fun uninstall(id: String): Boolean {
        if (metas.find { it.id == id }?.removable == false) return false
        installed.remove(id); pinned.remove(id); save(); sync(); return true
    }

    /** Fixa/desafixa na barra. Devolve mensagem se não deu. */
    fun togglePin(id: String): String? {
        if (id in pinned) { pinned.remove(id); save(); sync(); return null }
        if (pinned.size >= Dock.MAX_BAR) return "A barra comporta ${Dock.MAX_BAR} ícones. Desafixe um antes."
        pinned.add(id); save(); sync(); return null
    }

    fun addWeb(name: String, url: String, color: Int = 0xFF3B82F6.toInt()): WebEntry {
        val u = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        web.find { it.url == u }?.let { return it }
        val e = WebEntry("web:" + Integer.toHexString(u.hashCode()), name.ifBlank { u.substringAfter("//").substringBefore("/") }, u, color)
        web.add(e); save()
        dock?.addApp(makeWeb(e))
        sync(); return e
    }

    fun removeWeb(id: String) {
        web.removeAll { it.id == id }; pinned.remove(id); save()
        dock?.removeApp(id); sync()
    }

    fun hasWeb(url: String) = web.any { it.url == url }

    fun pinApk(pkg: String, name: String): String? {
        if (pinned.size >= Dock.MAX_BAR && "apk:$pkg" !in pinned) return "A barra comporta ${Dock.MAX_BAR} ícones. Desafixe um antes."
        if (pkg !in apk) { apk[pkg] = name; dock?.addApp(makeApk(pkg, name)) }
        if ("apk:$pkg" !in pinned) pinned.add("apk:$pkg")
        save(); sync(); return null
    }

    fun unpinApk(pkg: String) {
        pinned.remove("apk:$pkg"); apk.remove(pkg); save()
        dock?.removeApp("apk:$pkg"); sync()
    }
}

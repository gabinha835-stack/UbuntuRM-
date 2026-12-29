package com.joyconxr.emrd

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

class EmrdException(msg: String) : Exception(msg)

class EmrdManifest(
    val id: String, val name: String, val version: String, val author: String, val description: String,
    val entry: String, val display: String, val permissions: List<String>, val minApi: Int
)

/** Jogos .emrd instalados: um zip com app.json + scripts Lua. Tudo é validado antes de gravar. */
class EmrdStore(private val root: File) {
    init { root.mkdirs() }

    fun dirOf(id: String) = File(root, id)

    fun list(): List<EmrdManifest> = (root.listFiles { f -> f.isDirectory } ?: emptyArray())
        .mapNotNull { d -> try { parse(File(d, "app.json").readText()) } catch (_: Exception) { null } }
        .sortedBy { it.name.lowercase() }

    fun remove(id: String) { if (ID.matches(id)) dirOf(id).deleteRecursively() }

    fun install(input: InputStream): EmrdManifest {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(input).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.isDirectory) continue
                if (files.size >= MAX_FILES) throw EmrdException("Pacote com arquivos demais (máx. $MAX_FILES).")
                val name = e.name.replace('\\', '/')
                if (name.startsWith("/") || name.split('/').any { it == ".." || it.isEmpty() } || name.contains(':'))
                    throw EmrdException("Caminho inválido dentro do pacote: $name")
                val bo = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024); var size = 0L
                while (true) {
                    val n = z.read(buf); if (n < 0) break
                    size += n; total += n
                    if (size > MAX_FILE || total > MAX_TOTAL) throw EmrdException("Pacote grande demais (máx. 40 MB descompactado).")
                    bo.write(buf, 0, n)
                }
                files[name] = bo.toByteArray()
            }
        }
        // o app.json pode estar na raiz ou dentro de uma única pasta
        val manifestPath = files.keys.filter { it == "app.json" || it.endsWith("/app.json") }.minByOrNull { it.length }
            ?: throw EmrdException("Não achei o app.json no pacote.")
        val prefix = manifestPath.removeSuffix("app.json")
        val m = parse(String(files[manifestPath]!!, Charsets.UTF_8))
        if (!files.containsKey(prefix + m.entry)) throw EmrdException("O script de entrada \"${m.entry}\" não está no pacote.")
        val dest = dirOf(m.id)
        dest.deleteRecursively()
        val canon = dest.canonicalPath + File.separator
        for ((name, data) in files) {
            if (!name.startsWith(prefix)) continue
            val f = File(dest, name.removePrefix(prefix))
            if (!f.canonicalPath.startsWith(canon)) throw EmrdException("Caminho inválido: $name")
            f.parentFile?.mkdirs(); f.writeBytes(data)
        }
        return m
    }

    companion object {
        private val ID = Regex("^[A-Za-z0-9._-]{3,64}$")
        const val MAX_FILES = 500
        const val MAX_FILE = 8L * 1024 * 1024
        const val MAX_TOTAL = 40L * 1024 * 1024
        const val API_VERSION = 1

        fun parse(json: String): EmrdManifest {
            val o = try { JSONObject(json) } catch (_: Exception) { throw EmrdException("app.json inválido.") }
            val id = o.optString("id")
            if (!ID.matches(id)) throw EmrdException("id inválido no app.json (use letras, números, ponto, hífen).")
            val type = o.optString("type", "lua")
            if (type != "lua") throw EmrdException("Só jogos do tipo \"lua\" são suportados (este é \"$type\").")
            val entry = o.optString("entry", "scripts/main.lua")
            if (entry.startsWith("/") || entry.contains("..") || !entry.endsWith(".lua")) throw EmrdException("Script de entrada inválido.")
            val min = o.optInt("minApiVersion", 1)
            if (min > API_VERSION) throw EmrdException("O jogo pede a API $min; este app implementa a API $API_VERSION.")
            val perms = o.optJSONArray("permissions")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
            return EmrdManifest(id, o.optString("name", id).take(40), o.optString("version", "?").take(20),
                o.optString("author", "").take(40), o.optString("description", "").take(300), entry,
                o.optString("display", "scene"), perms, min)
        }
    }
}

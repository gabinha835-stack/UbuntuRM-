package com.joyconxr.world

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.SecureRandom
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.Inflater

/** Um bloco: centro (x, z no chão; y = altura do CENTRO acima do chão) e tamanho, em metros. */
class MapBlock(var x: Float, var y: Float, var z: Float, var sx: Float, var sy: Float, var sz: Float, var color: Int)

object MapPalette {
    val COLORS = intArrayOf(
        0xF4F4F5, 0x9CA3AF, 0x374151, 0xEF4444, 0xF97316, 0xFACC15, 0x22C55E, 0x15803D,
        0x06B6D4, 0x3B82F6, 0x8B5CF6, 0xEC4899, 0x92400E, 0xE7D3A1, 0x1E3A8A, 0x18181B
    )
    fun r(i: Int) = ((COLORS[i.coerceIn(0, 15)] shr 16) and 255) / 255f
    fun g(i: Int) = ((COLORS[i.coerceIn(0, 15)] shr 8) and 255) / 255f
    fun b(i: Int) = (COLORS[i.coerceIn(0, 15)] and 255) / 255f
}

/** Mapa de blocos. Só visual: não há colisão nem gravidade no Dayly. */
class MapData(var name: String = "Meu mapa") {
    val blocks = CopyOnWriteArrayList<MapBlock>()
    var floorColor = 2
    var spawnX = 0f
    var spawnZ = 4f

    fun copy(): MapData {
        val m = MapData(name)
        m.floorColor = floorColor; m.spawnX = spawnX; m.spawnZ = spawnZ
        for (b in blocks) m.blocks.add(MapBlock(b.x, b.y, b.z, b.sx, b.sy, b.sz, b.color))
        return m
    }

    /** Formato compacto (centímetros em 16 bits) comprimido com deflate: 500 blocos cabem em ~3 KB. */
    fun encode(): ByteArray {
        val raw = ByteArrayOutputStream()
        val d = DataOutputStream(raw)
        d.writeByte('D'.code); d.writeByte('M'.code); d.writeByte(1)
        d.writeUTF(name.take(24))
        d.writeByte(floorColor)
        d.writeShort(cm(spawnX)); d.writeShort(cm(spawnZ))
        val list = blocks.toList().take(MAX_BLOCKS)
        d.writeShort(list.size)
        for (b in list) {
            d.writeByte(b.color)
            d.writeShort(cm(b.x)); d.writeShort(cm(b.y)); d.writeShort(cm(b.z))
            d.writeShort(cm(b.sx)); d.writeShort(cm(b.sy)); d.writeShort(cm(b.sz))
        }
        d.flush()
        val out = ByteArrayOutputStream()
        DeflaterOutputStream(out, Deflater(Deflater.BEST_COMPRESSION)).use { it.write(raw.toByteArray()) }
        return out.toByteArray()
    }

    companion object {
        const val MAX_BLOCKS = 500
        private fun cm(v: Float) = Math.round(v * 100f).coerceIn(-32000, 32000)

        /** Valida tudo (veio da rede): tamanho, quantidade, valores finitos e limites. Devolve null se algo estiver errado. */
        fun decode(blob: ByteArray): MapData? {
            try {
                if (blob.size > 64 * 1024) return null
                val inf = Inflater()
                inf.setInput(blob)
                val buf = ByteArray(80 * 1024)
                var n = 0
                while (!inf.finished() && n < buf.size) {
                    val k = inf.inflate(buf, n, buf.size - n)
                    if (k == 0 && (inf.needsInput() || inf.needsDictionary())) break
                    n += k
                }
                if (!inf.finished()) return null
                val d = DataInputStream(ByteArrayInputStream(buf, 0, n))
                if (d.readUnsignedByte() != 'D'.code || d.readUnsignedByte() != 'M'.code || d.readUnsignedByte() != 1) return null
                val m = MapData(d.readUTF().take(24).ifBlank { "Mapa" })
                m.floorColor = d.readUnsignedByte().coerceIn(0, 15)
                m.spawnX = d.readShort() / 100f; m.spawnZ = d.readShort() / 100f
                val count = d.readUnsignedShort()
                if (count > MAX_BLOCKS) return null
                for (i in 0 until count) {
                    val c = d.readUnsignedByte().coerceIn(0, 15)
                    val x = d.readShort() / 100f; val y = d.readShort() / 100f; val z = d.readShort() / 100f
                    val sx = d.readShort() / 100f; val sy = d.readShort() / 100f; val sz = d.readShort() / 100f
                    if (sx < 0.05f || sy < 0.05f || sz < 0.05f || sx > 200f || sy > 200f || sz > 200f) return null
                    m.blocks.add(MapBlock(x, y, z, sx, sy, sz, c))
                }
                return m
            } catch (_: Exception) { return null }
        }
    }
}

/** Parâmetros do editor (compartilhados entre o painel e o renderer). */
class MapEditor {
    @Volatile var active = false
    @Volatile var map: MapData? = null
    @Volatile var color = 9
    @Volatile var sizeIdx = intArrayOf(2, 2, 2)           // índices em SIZES para largura, altura, profundidade
    @Volatile var gridIdx = 1
    val undo = ArrayList<MapBlock>()
    @Volatile var message = ""

    fun size(axis: Int) = SIZES[sizeIdx[axis].coerceIn(0, SIZES.lastIndex)]
    fun grid() = GRIDS[gridIdx.coerceIn(0, GRIDS.lastIndex)]

    companion object {
        val SIZES = floatArrayOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 4f, 6f, 8f, 12f)
        val GRIDS = floatArrayOf(0.25f, 0.5f, 1f)
    }
}

/** Modelos para começar. */
object MapTemplates {
    val NAMES = listOf("Arena", "Labirinto", "Plataformas", "Ilha")
    private val THEMES = arrayOf(intArrayOf(2, 9, 5), intArrayOf(13, 4, 12), intArrayOf(7, 6, 5), intArrayOf(15, 10, 11))   // chão, parede, destaque
    val THEME_NAMES = arrayOf("Azul", "Deserto", "Floresta", "Neon")

    private fun add(m: MapData, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float, c: Int) {
        if (m.blocks.size < MapData.MAX_BLOCKS) m.blocks.add(MapBlock(x, y, z, sx, sy, sz, c))
    }

    fun build(kind: Int, size: Int, theme: Int): MapData {
        val t = THEMES[theme.coerceIn(0, 3)]
        val h = when (size) { 1 -> 6f; 3 -> 14f; else -> 10f }
        val m = MapData(if (kind in NAMES.indices) NAMES[kind] else "Em branco")
        m.floorColor = t[0]
        m.spawnX = 0f; m.spawnZ = h - 1.5f
        when (kind) {
            0 -> {                                              // arena: muros, pilares e um altar no centro
                add(m, 0f, 1.25f, -h, 2 * h, 2.5f, 0.5f, t[1]); add(m, 0f, 1.25f, h, 2 * h, 2.5f, 0.5f, t[1])
                add(m, -h, 1.25f, 0f, 0.5f, 2.5f, 2 * h, t[1]); add(m, h, 1.25f, 0f, 0.5f, 2.5f, 2 * h, t[1])
                for (sx in intArrayOf(-1, 1)) for (sz in intArrayOf(-1, 1)) add(m, sx * h / 2, 1.5f, sz * h / 2, 1f, 3f, 1f, t[2])
                for (i in 0 until 4) add(m, 0f, 0.15f + i * 0.3f, -i * 0.0f, 4f - i, 0.3f, 4f - i, if (i % 2 == 0) t[1] else t[2])
            }
            1 -> {                                              // labirinto (só visual: dá para atravessar as paredes)
                val n = when (size) { 1 -> 7; 3 -> 11; else -> 9 }
                val cell = 2f
                val rnd = Random(7L * n + theme)
                val seen = Array(n) { BooleanArray(n) }
                val openR = Array(n) { BooleanArray(n) }   // passagem para a direita (x+1)
                val openD = Array(n) { BooleanArray(n) }   // passagem para baixo (z+1)
                val st = ArrayList<IntArray>()
                st.add(intArrayOf(0, 0)); seen[0][0] = true
                while (st.isNotEmpty()) {
                    val (cx, cz) = st.last()
                    val dirs = ArrayList<IntArray>()
                    if (cx + 1 < n && !seen[cx + 1][cz]) dirs.add(intArrayOf(1, 0))
                    if (cx - 1 >= 0 && !seen[cx - 1][cz]) dirs.add(intArrayOf(-1, 0))
                    if (cz + 1 < n && !seen[cx][cz + 1]) dirs.add(intArrayOf(0, 1))
                    if (cz - 1 >= 0 && !seen[cx][cz - 1]) dirs.add(intArrayOf(0, -1))
                    if (dirs.isEmpty()) { st.removeAt(st.size - 1); continue }
                    val dd = dirs[rnd.nextInt(dirs.size)]
                    val nx = cx + dd[0]; val nz = cz + dd[1]
                    if (dd[0] == 1) openR[cx][cz] = true; if (dd[0] == -1) openR[nx][nz] = true
                    if (dd[1] == 1) openD[cx][cz] = true; if (dd[1] == -1) openD[nx][nz] = true
                    seen[nx][nz] = true; st.add(intArrayOf(nx, nz))
                }
                val o = -n * cell / 2f
                for (i in 0 until n) for (j in 0 until n) {
                    val x0 = o + i * cell; val z0 = o + j * cell
                    if (j == 0) add(m, x0 + cell / 2, 1.1f, z0, cell + 0.3f, 2.2f, 0.3f, t[1])
                    if (i == 0) add(m, x0, 1.1f, z0 + cell / 2, 0.3f, 2.2f, cell + 0.3f, t[1])
                    if (!openR[i][j]) add(m, x0 + cell, 1.1f, z0 + cell / 2, 0.3f, 2.2f, cell + 0.3f, t[1])
                    if (!openD[i][j]) add(m, x0 + cell / 2, 1.1f, z0 + cell, cell + 0.3f, 2.2f, 0.3f, t[1])
                }
                add(m, o + (n - 0.5f) * cell, 0.1f, o + (n - 0.5f) * cell, 1.2f, 0.2f, 1.2f, t[2])   // "meta" no canto
                m.spawnX = o + cell / 2; m.spawnZ = o + cell / 2
            }
            2 -> {                                              // plataformas subindo em zigue-zague
                val rnd = Random(11L + theme)
                var x = 0f; var z = h - 2f; var y = 0.2f
                for (i in 0 until 28) {
                    add(m, x, y, z, 2f, 0.4f, 2f, if (i % 5 == 4) t[2] else t[1])
                    x += (rnd.nextFloat() - 0.5f) * 4.5f; z -= 2.4f + rnd.nextFloat() * 0.8f; y += 0.25f
                    x = x.coerceIn(-h, h)
                    if (z < -2.5f * h) { z = h - 2f; x += 3f }
                }
            }
            3 -> {                                              // ilha com árvores e uma cabana
                add(m, 0f, 0.25f, 0f, 2 * h * 0.8f, 0.5f, 2 * h * 0.8f, 13)
                add(m, 0f, 0.55f, 0f, 2 * h * 0.55f, 0.2f, 2 * h * 0.55f, 6)
                val rnd = Random(3L + size)
                for (i in 0 until 8) {
                    val a = i * 0.785f + rnd.nextFloat() * 0.3f; val r = h * (0.35f + rnd.nextFloat() * 0.25f)
                    add(m, kotlin.math.sin(a) * r, 1.3f, kotlin.math.cos(a) * r, 0.35f, 1.6f, 0.35f, 12)
                    add(m, kotlin.math.sin(a) * r, 2.5f, kotlin.math.cos(a) * r, 1.8f, 1.1f, 1.8f, 7)
                }
                add(m, 0f, 1.4f, -1f, 3f, 1.8f, 2.4f, t[2]); add(m, 0f, 2.6f, -1f, 3.6f, 0.5f, 3f, 12)
                m.spawnZ = h * 0.5f
            }
        }
        return m
    }
}

/** Mapas salvos no aparelho (um arquivo por mapa). */
class MapStore(private val dir: File) {
    init { dir.mkdirs() }
    class Entry(val id: String, val name: String, val blocks: Int)

    fun list(): List<Entry> = (dir.listFiles { f -> f.name.endsWith(".dmap") } ?: emptyArray())
        .sortedByDescending { it.lastModified() }
        .mapNotNull { f -> MapData.decode(f.readBytes())?.let { Entry(f.name.removeSuffix(".dmap"), it.name, it.blocks.size) } }

    fun load(id: String): MapData? = File(dir, "$id.dmap").takeIf { it.exists() }?.let { MapData.decode(it.readBytes()) }
    fun save(id: String, m: MapData) { File(dir, "$id.dmap").writeBytes(m.encode()) }
    fun delete(id: String) { File(dir, "$id.dmap").delete() }
    fun newId(): String = ByteArray(4).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
}

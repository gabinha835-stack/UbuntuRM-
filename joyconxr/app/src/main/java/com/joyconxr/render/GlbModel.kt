package com.joyconxr.render

import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * Malha carregada de um GLB (glTF binário) SEM compressão Draco.
 *
 * Suporta: POSITION e NORMAL float, índices uint8/uint16/uint32 (até 65535 vértices),
 * várias primitivas de triângulos (concatenadas). Ignora transformações de nós, materiais
 * e texturas: o arquivo deve já vir no referencial do controle (X direita, Y cima, frente = -Z,
 * metros). Use tools/models/prepare_controller_glb.py para preparar um modelo.
 *
 * [vertices] é intercalado: posição(3) + normal(3), 24 bytes por vértice.
 */
class GlbModel private constructor(
    val vertices: FloatBuffer,
    val indices: ShortBuffer,
    val indexCount: Int,
    /** Ponta da frente do controle (onde nasce a linha de apontar), em Z local (negativo). */
    val muzzleZ: Float
) {
    companion object {
        private const val MAGIC = 0x46546C67      // "glTF"
        private const val CHUNK_JSON = 0x4E4F534A
        private const val CHUNK_BIN = 0x004E4942

        fun load(input: InputStream, mirrorX: Boolean): GlbModel {
            val bytes = input.readBytes()
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size > 20 && bb.getInt(0) == MAGIC) { "Não é um arquivo GLB." }

            var json: JSONObject? = null
            var binOff = -1
            var off = 12
            while (off + 8 <= bytes.size) {
                val len = bb.getInt(off)
                val type = bb.getInt(off + 4)
                if (type == CHUNK_JSON) json = JSONObject(String(bytes, off + 8, len, Charsets.UTF_8))
                if (type == CHUNK_BIN) binOff = off + 8
                off += 8 + len
            }
            val j = json ?: error("GLB sem chunk JSON.")
            require(binOff >= 0) { "GLB sem chunk BIN." }

            val required = j.optJSONArray("extensionsRequired")
            if (required != null) {
                for (i in 0 until required.length()) {
                    require(required.getString(i) != "KHR_draco_mesh_compression") {
                        "GLB com compressão Draco não é suportado: reduza/descomprima com prepare_controller_glb.py."
                    }
                }
            }

            val accessors = j.getJSONArray("accessors")
            val views = j.getJSONArray("bufferViews")

            fun floatsOf(accIdx: Int, comps: Int): FloatArray {
                val a = accessors.getJSONObject(accIdx)
                require(a.getInt("componentType") == 5126) { "Atributo não é float." }
                val v = views.getJSONObject(a.getInt("bufferView"))
                val count = a.getInt("count")
                val base = binOff + v.optInt("byteOffset", 0) + a.optInt("byteOffset", 0)
                val stride = v.optInt("byteStride", comps * 4).let { if (it == 0) comps * 4 else it }
                val out = FloatArray(count * comps)
                for (i in 0 until count) for (k in 0 until comps) {
                    out[i * comps + k] = bb.getFloat(base + i * stride + k * 4)
                }
                return out
            }

            fun indicesOf(accIdx: Int): IntArray {
                val a = accessors.getJSONObject(accIdx)
                val v = views.getJSONObject(a.getInt("bufferView"))
                val count = a.getInt("count")
                val base = binOff + v.optInt("byteOffset", 0) + a.optInt("byteOffset", 0)
                val out = IntArray(count)
                when (a.getInt("componentType")) {
                    5121 -> for (i in 0 until count) out[i] = bytes[base + i].toInt() and 0xFF
                    5123 -> for (i in 0 until count) out[i] = bb.getShort(base + i * 2).toInt() and 0xFFFF
                    5125 -> for (i in 0 until count) out[i] = bb.getInt(base + i * 4)
                    else -> error("Tipo de índice não suportado.")
                }
                return out
            }

            val allPos = ArrayList<FloatArray>()
            val allNor = ArrayList<FloatArray>()
            val allIdx = ArrayList<IntArray>()
            var vertexBase = 0

            val meshes = j.getJSONArray("meshes")
            for (mi in 0 until meshes.length()) {
                val prims = meshes.getJSONObject(mi).getJSONArray("primitives")
                for (pi in 0 until prims.length()) {
                    val p = prims.getJSONObject(pi)
                    if (p.optInt("mode", 4) != 4) continue
                    val attrs = p.getJSONObject("attributes")
                    val pos = floatsOf(attrs.getInt("POSITION"), 3)
                    val nVerts = pos.size / 3
                    val idx = if (p.has("indices")) indicesOf(p.getInt("indices"))
                    else IntArray(nVerts) { it }
                    val nor = if (attrs.has("NORMAL")) floatsOf(attrs.getInt("NORMAL"), 3)
                    else computeNormals(pos, idx)
                    for (i in idx.indices) idx[i] += vertexBase
                    vertexBase += nVerts
                    allPos += pos; allNor += nor; allIdx += idx
                }
            }
            require(allPos.isNotEmpty()) { "GLB sem malhas de triângulos." }
            require(vertexBase <= 65535) { "Mais de 65535 vértices ($vertexBase): reduza a malha." }

            val vb = ByteBuffer.allocateDirect(vertexBase * 24).order(ByteOrder.nativeOrder()).asFloatBuffer()
            var minZ = Float.MAX_VALUE
            for (m in allPos.indices) {
                val pos = allPos[m]; val nor = allNor[m]
                for (i in 0 until pos.size / 3) {
                    val sx = if (mirrorX) -1f else 1f
                    vb.put(pos[i * 3] * sx); vb.put(pos[i * 3 + 1]); vb.put(pos[i * 3 + 2])
                    vb.put(nor[i * 3] * sx); vb.put(nor[i * 3 + 1]); vb.put(nor[i * 3 + 2])
                    if (pos[i * 3 + 2] < minZ) minZ = pos[i * 3 + 2]
                }
            }
            vb.position(0)

            val total = allIdx.sumOf { it.size }
            val ib = ByteBuffer.allocateDirect(total * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
            for (idx in allIdx) for (v in idx) ib.put(v.toShort())
            ib.position(0)

            // ponta da frente: extras.muzzle do primeiro nó, senão o menor Z
            var muzzle = minZ
            val nodes = j.optJSONArray("nodes")
            if (nodes != null && nodes.length() > 0) {
                val m = nodes.getJSONObject(0).optJSONObject("extras")?.optJSONArray("muzzle")
                if (m != null && m.length() >= 3) muzzle = m.getDouble(2).toFloat()
            }
            return GlbModel(vb, ib, total, muzzle)
        }

        private fun computeNormals(pos: FloatArray, idx: IntArray): FloatArray {
            val n = FloatArray(pos.size)
            var t = 0
            while (t + 2 < idx.size) {
                val a = idx[t] * 3; val b = idx[t + 1] * 3; val c = idx[t + 2] * 3
                val ux = pos[b] - pos[a]; val uy = pos[b + 1] - pos[a + 1]; val uz = pos[b + 2] - pos[a + 2]
                val vx = pos[c] - pos[a]; val vy = pos[c + 1] - pos[a + 1]; val vz = pos[c + 2] - pos[a + 2]
                val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
                for (v in intArrayOf(a, b, c)) { n[v] += nx; n[v + 1] += ny; n[v + 2] += nz }
                t += 3
            }
            var i = 0
            while (i < n.size) {
                val l = Math.sqrt((n[i] * n[i] + n[i + 1] * n[i + 1] + n[i + 2] * n[i + 2]).toDouble()).toFloat()
                if (l > 1e-12f) { n[i] /= l; n[i + 1] /= l; n[i + 2] /= l }
                i += 3
            }
            return n
        }
    }
}

/** Modelos de controle disponíveis no menu "Modelos". [assetPath] null = Joy-Con feito de caixas (reserva). */
object ControllerModels {
    class Entry(val name: String, val assetPath: String?)

    val entries: List<Entry> = listOf(
        Entry("Controle (padrão)", "models/game_controller.glb"),
        Entry("Joy-Con de caixas", null)
    )
    /** Índice do modelo de caixas, usado se o GLB falhar ao carregar. */
    const val BOX_INDEX = 1
}

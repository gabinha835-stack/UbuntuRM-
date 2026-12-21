package com.joyconxr.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer

/**
 * Avatar .vrm (VRM 0.x e 1.0 = glTF binário com mapa de ossos humanóide).
 *
 * Suportado: malhas com textura de cor base, cor, MASK/BLEND, esqueleto humanóide. A cabeça segue a sua cabeça e os
 * braços chegam às mãos/controles por IK de dois ossos. Os demais ossos (cabelo, roupas, dedos) acompanham o osso
 * principal mais próximo, SEM física (spring bones). Não suporta: expressões faciais (blendshapes), shader MToon
 * (contorno/toon), olhos que seguem, nem arquivos com compressão Draco/meshopt.
 */
class VrmModel private constructor(
    val name: String,
    private val batches: List<Batch>,
    private val bitmaps: List<Bitmap?>,
    private val bones: Array<Bone?>,
    private val restPosA: Array<FloatArray>,
    private val restRotA: Array<FloatArray>,
    private val invRest: Array<FloatArray>,
    private val handDirRest: Array<FloatArray?>,
    private val scale: Float,
    private val flip: Boolean,
    val triangles: Int
) {
    class Bone(val name: String, val node: Int)
    class Mat(val color: FloatArray, val tex: Int, val alphaMode: Int, val cutoff: Float)
    class Batch(val verts: FloatBuffer, val idx: ShortBuffer, val count: Int, val vertCount: Int, val mat: Mat) {
        var vbo = 0; var ibo = 0
    }

    val jointCount = 1 + bones.size
    private var glTex = IntArray(0)
    private var whiteTex = 0
    private var inited = false

    /** Chamar quando o contexto GL foi recriado: os ids antigos não valem mais. */
    fun invalidateGl() {
        inited = false; glTex = IntArray(0); whiteTex = 0; prog = 0
        for (b in batches) { b.vbo = 0; b.ibo = 0 }
    }

    fun releaseGl() {
        if (!inited) return
        try {
            GLES20.glDeleteTextures(glTex.size, glTex, 0)
            if (whiteTex != 0) GLES20.glDeleteTextures(1, intArrayOf(whiteTex), 0)
            val ids = IntArray(batches.size * 2)
            for ((i, b) in batches.withIndex()) { ids[i * 2] = b.vbo; ids[i * 2 + 1] = b.ibo }
            GLES20.glDeleteBuffers(ids.size, ids, 0)
        } catch (_: Throwable) {}
        invalidateGl()
    }

    // ---------------------------------------------------------------- pose

    private val tmpM = FloatArray(16)
    private val tmpW = FloatArray(16)
    private val curPos = Array(bones.size) { FloatArray(3) }
    private val curRot = Array(bones.size) { FloatArray(4) }
    private fun idx(n: String) = bones.indexOfFirst { it?.name == n }

    private val iHead = idx("head"); private val iNeck = idx("neck")
    private val arm = arrayOf(
        intArrayOf(idx("leftUpperArm"), idx("leftLowerArm"), idx("leftHand")),
        intArrayOf(idx("rightUpperArm"), idx("rightLowerArm"), idx("rightHand"))
    )

    /**
     * Preenche [out] (jointCount*12 floats, 3 linhas por osso) com as matrizes de skin no espaço do avatar
     * (pés na origem, Y para cima, frente = -Z). [headRot] = quaternion xyzw da cabeça nesse espaço.
     */
    fun pose(out: FloatArray, headRot: FloatArray,
             lValid: Boolean, lPos: FloatArray, lFwd: FloatArray,
             rValid: Boolean, rPos: FloatArray, rFwd: FloatArray, legs: FloatArray? = null) {
        for (i in bones.indices) {
            System.arraycopy(restPosA[i], 0, curPos[i], 0, 3)
            System.arraycopy(restRotA[i], 0, curRot[i], 0, 4)
        }
        if (iHead >= 0) curRot[iHead] = qMul(headRot, restRotA[iHead])
        if (iNeck >= 0) curRot[iNeck] = qMul(qNlerp(IDQ, headRot, 0.4f), restRotA[iNeck])
        for (side in 0..1) {
            val a = arm[side]
            if (a[0] < 0 || a[1] < 0 || a[2] < 0) continue
            solveArm(a, side, if (side == 0) lValid else rValid, if (side == 0) lPos else rPos, if (side == 0) lFwd else rFwd)
        }
        if (legs != null && legs.size == 12) for (side in 0..1) solveLeg(leg[side], legs, side * 6)
        // raiz = escala/orientação do modelo (índice 0)
        pack(out, 0, floatArrayOf(0f, 0f, 0f), if (flip) FLIPQ else IDQ, null)
        for (i in bones.indices) pack(out, i + 1, curPos[i], curRot[i], invRest[i])
    }

    private fun pack(out: FloatArray, joint: Int, pos: FloatArray, rot: FloatArray, inv: FloatArray?) {
        qToMat(tmpW, rot, pos, scale)
        val m = if (inv != null) { Matrix.multiplyMM(tmpM, 0, tmpW, 0, inv, 0); tmpM } else tmpW
        val o = joint * 12
        for (r in 0..2) { out[o + r * 4] = m[r]; out[o + r * 4 + 1] = m[4 + r]; out[o + r * 4 + 2] = m[8 + r]; out[o + r * 4 + 3] = m[12 + r] }
    }

    private val leg = arrayOf(
        intArrayOf(idx("leftUpperLeg"), idx("leftLowerLeg"), idx("leftFoot")),
        intArrayOf(idx("rightUpperLeg"), idx("rightLowerLeg"), idx("rightFoot"))
    )

    /** Pernas por direção: coxa e canela apontam como no rastreio de corpo (vetores unitários em [d], a partir de [o]). */
    private fun solveLeg(a: IntArray, d: FloatArray, o: Int) {
        if (a[0] < 0 || a[1] < 0 || a[2] < 0) return
        val p0 = restPosA[a[0]]; val pk = restPosA[a[1]]; val pa = restPosA[a[2]]
        val l1 = dist(p0, pk); val l2 = dist(pk, pa)
        val th = norm(floatArrayOf(d[o], d[o + 1], d[o + 2])); val sh = norm(floatArrayOf(d[o + 3], d[o + 4], d[o + 5]))
        val d0u = norm(floatArrayOf(pk[0] - p0[0], pk[1] - p0[1], pk[2] - p0[2]))
        val d0l = norm(floatArrayOf(pa[0] - pk[0], pa[1] - pk[1], pa[2] - pk[2]))
        curRot[a[0]] = qMul(qFromTo(d0u, th), restRotA[a[0]])
        curPos[a[1]] = floatArrayOf(p0[0] + th[0] * l1, p0[1] + th[1] * l1, p0[2] + th[2] * l1)
        curRot[a[1]] = qMul(qFromTo(d0l, sh), restRotA[a[1]])
        val k = curPos[a[1]]
        curPos[a[2]] = floatArrayOf(k[0] + sh[0] * l2, k[1] + sh[1] * l2, k[2] + sh[2] * l2)
        curRot[a[2]] = qMul(qFromTo(d0l, sh), restRotA[a[2]])
    }

    private fun solveArm(a: IntArray, side: Int, valid: Boolean, hp: FloatArray, fwd: FloatArray) {
        val p0 = restPosA[a[0]]; val pl = restPosA[a[1]]; val ph = restPosA[a[2]]
        val l1 = dist(p0, pl); val l2 = dist(pl, ph)
        val sgn = if (side == 0) -1f else 1f
        val t = FloatArray(3)
        if (valid) for (k in 0..2) t[k] = hp[k]
        else { t[0] = p0[0] + sgn * 0.08f * scale; t[1] = p0[1] - (l1 + l2) * 0.97f; t[2] = p0[2] }
        var dx = t[0] - p0[0]; var dy = t[1] - p0[1]; var dz = t[2] - p0[2]
        var d = Math.sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
        val maxD = (l1 + l2) * 0.999f; val minD = Math.abs(l1 - l2) + 0.01f * (l1 + l2)
        if (d < 1e-5f) { dx = 0f; dy = -1f; dz = 0f; d = 1f }
        val ux = dx / d; val uy = dy / d; val uz = dz / d
        val dd = d.coerceIn(minD, maxD)
        val tx = p0[0] + ux * dd; val ty = p0[1] + uy * dd; val tz = p0[2] + uz * dd
        val aLen = (l1 * l1 - l2 * l2 + dd * dd) / (2f * dd)
        val h = Math.sqrt(Math.max(l1 * l1 - aLen * aLen, 0f).toDouble()).toFloat()
        // cotovelo: para baixo, um pouco para fora e para trás
        var hx = sgn * 0.3f; var hy = -1f; var hz = 0.6f
        val dp = hx * ux + hy * uy + hz * uz
        hx -= ux * dp; hy -= uy * dp; hz -= uz * dp
        val hn = Math.sqrt((hx * hx + hy * hy + hz * hz).toDouble()).toFloat().coerceAtLeast(1e-5f)
        hx /= hn; hy /= hn; hz /= hn
        val e = floatArrayOf(p0[0] + ux * aLen + hx * h, p0[1] + uy * aLen + hy * h, p0[2] + uz * aLen + hz * h)
        val du = norm(floatArrayOf(e[0] - p0[0], e[1] - p0[1], e[2] - p0[2]))
        val dl = norm(floatArrayOf(tx - e[0], ty - e[1], tz - e[2]))
        val d0u = norm(floatArrayOf(pl[0] - p0[0], pl[1] - p0[1], pl[2] - p0[2]))
        val d0l = norm(floatArrayOf(ph[0] - pl[0], ph[1] - pl[1], ph[2] - pl[2]))
        curRot[a[0]] = qMul(qFromTo(d0u, du), restRotA[a[0]])
        curPos[a[1]] = e
        curRot[a[1]] = qMul(qFromTo(d0l, dl), restRotA[a[1]])
        curPos[a[2]] = floatArrayOf(tx, ty, tz)
        val d0h = handDirRest[side] ?: d0l
        curRot[a[2]] = qMul(qFromTo(d0h, if (valid) norm(fwd.copyOf()) else dl), restRotA[a[2]])
    }

    // ---------------------------------------------------------------- desenho

    private fun initGl() {
        if (!initProgram()) return
        glTex = IntArray(bitmaps.size)
        for ((i, b) in bitmaps.withIndex()) {
            if (b == null) continue
            val t = IntArray(1); GLES20.glGenTextures(1, t, 0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, b, 0)
            glTex[i] = t[0]
        }
        val w = IntArray(1); GLES20.glGenTextures(1, w, 0); whiteTex = w[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, whiteTex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, 1, 1, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE,
            ByteBuffer.wrap(byteArrayOf(-1, -1, -1, -1)))
        for (b in batches) {
            val ids = IntArray(2); GLES20.glGenBuffers(2, ids, 0)
            b.vbo = ids[0]; b.ibo = ids[1]
            b.verts.position(0); b.idx.position(0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, b.vbo)
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, b.vertCount * 64, b.verts, GLES20.GL_STATIC_DRAW)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, b.ibo)
            GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, b.count * 2, b.idx, GLES20.GL_STATIC_DRAW)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        inited = true
    }

    /** [vp] * [root] (avatar → mundo); [joints] vindo de [pose]. Tem que rodar na thread do GL. */
    fun draw(vp: FloatArray, root: FloatArray, joints: FloatArray) {
        if (!inited) initGl()
        if (!inited || prog == 0) return
        Matrix.multiplyMM(tmpM, 0, vp, 0, root, 0)
        GLES20.glUseProgram(prog)
        GLES20.glUniformMatrix4fv(uVp, 1, false, tmpM, 0)
        GLES20.glUniform4fv(uJ, minOf(jointCount * 3, MAXJ * 3), joints, 0)
        GLES20.glEnableVertexAttribArray(aPos); GLES20.glEnableVertexAttribArray(aNrm); GLES20.glEnableVertexAttribArray(aUv)
        GLES20.glEnableVertexAttribArray(aJ); GLES20.glEnableVertexAttribArray(aW)
        for (pass in 0..1) for (b in batches) {
            val blend = b.mat.alphaMode == 2
            if (blend != (pass == 1)) continue
            GLES20.glUniform4fv(uColor, 1, b.mat.color, 0)
            GLES20.glUniform1f(uCut, if (b.mat.alphaMode == 1) b.mat.cutoff else 0f)
            GLES20.glUniform1f(uOpaque, if (b.mat.alphaMode == 0) 1f else 0f)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, glTex.getOrNull(b.mat.tex)?.takeIf { it != 0 } ?: whiteTex)
            GLES20.glUniform1i(uTex, 0)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, b.vbo)
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 64, 0)
            GLES20.glVertexAttribPointer(aNrm, 3, GLES20.GL_FLOAT, false, 64, 12)
            GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 64, 24)
            GLES20.glVertexAttribPointer(aJ, 4, GLES20.GL_FLOAT, false, 64, 32)
            GLES20.glVertexAttribPointer(aW, 4, GLES20.GL_FLOAT, false, 64, 48)
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, b.ibo)
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, b.count, GLES20.GL_UNSIGNED_SHORT, 0)
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0); GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0)
        GLES20.glDisableVertexAttribArray(aPos); GLES20.glDisableVertexAttribArray(aNrm); GLES20.glDisableVertexAttribArray(aUv)
        GLES20.glDisableVertexAttribArray(aJ); GLES20.glDisableVertexAttribArray(aW)
    }

    companion object {
        private const val MAXJ = 32
        private var prog = 0
        private var uVp = 0; private var uJ = 0; private var uColor = 0; private var uCut = 0; private var uOpaque = 0; private var uTex = 0
        private var aPos = 0; private var aNrm = 0; private var aUv = 0; private var aJ = 0; private var aW = 0
        private var progCtx = 0L

        private fun initProgram(): Boolean {
            // o programa é recriado por contexto GL (o do gravador compartilha objetos, mas não o estado)
            val ctx = android.opengl.EGL14.eglGetCurrentContext().nativeHandle
            if (prog != 0 && progCtx == ctx) return true
            if (prog != 0 && GLES20.glIsProgram(prog)) return true
            val vs = """
                attribute vec3 aPos; attribute vec3 aNrm; attribute vec2 aUv; attribute vec4 aJ; attribute vec4 aW;
                uniform mat4 uVp; uniform vec4 uJ[${MAXJ * 3}];
                varying vec2 vUv; varying float vL;
                void main() {
                    vec4 p = vec4(aPos, 1.0);
                    vec3 pos = vec3(0.0); vec3 n = vec3(0.0);
                    for (int k = 0; k < 4; k++) {
                        float w = aW[k];
                        if (w > 0.0) {
                            int j = int(aJ[k] + 0.5) * 3;
                            vec4 a = uJ[j]; vec4 b = uJ[j + 1]; vec4 c = uJ[j + 2];
                            pos += w * vec3(dot(a, p), dot(b, p), dot(c, p));
                            n += w * vec3(dot(a.xyz, aNrm), dot(b.xyz, aNrm), dot(c.xyz, aNrm));
                        }
                    }
                    gl_Position = uVp * vec4(pos, 1.0);
                    vUv = aUv;
                    vL = 0.58 + 0.42 * max(dot(normalize(n), normalize(vec3(0.3, 0.8, 0.5))), 0.0);
                }
            """.trimIndent()
            val fs = """
                precision mediump float;
                varying vec2 vUv; varying float vL;
                uniform sampler2D uTex; uniform vec4 uColor; uniform float uCut; uniform float uOpaque;
                void main() {
                    vec4 c = texture2D(uTex, vUv) * uColor;
                    if (c.a < uCut) discard;
                    gl_FragColor = vec4(c.rgb * vL, mix(c.a, 1.0, uOpaque));
                }
            """.trimIndent()
            fun sh(t: Int, s: String): Int {
                val id = GLES20.glCreateShader(t); GLES20.glShaderSource(id, s); GLES20.glCompileShader(id)
                val ok = IntArray(1); GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, ok, 0)
                return if (ok[0] == 0) 0 else id
            }
            val v = sh(GLES20.GL_VERTEX_SHADER, vs); val f = sh(GLES20.GL_FRAGMENT_SHADER, fs)
            if (v == 0 || f == 0) return false
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f); GLES20.glLinkProgram(p)
            val ok = IntArray(1); GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) return false
            prog = p; progCtx = ctx
            uVp = GLES20.glGetUniformLocation(p, "uVp"); uJ = GLES20.glGetUniformLocation(p, "uJ")
            uColor = GLES20.glGetUniformLocation(p, "uColor"); uCut = GLES20.glGetUniformLocation(p, "uCut")
            uOpaque = GLES20.glGetUniformLocation(p, "uOpaque"); uTex = GLES20.glGetUniformLocation(p, "uTex")
            aPos = GLES20.glGetAttribLocation(p, "aPos"); aNrm = GLES20.glGetAttribLocation(p, "aNrm")
            aUv = GLES20.glGetAttribLocation(p, "aUv"); aJ = GLES20.glGetAttribLocation(p, "aJ"); aW = GLES20.glGetAttribLocation(p, "aW")
            return true
        }

        private val IDQ = floatArrayOf(0f, 0f, 0f, 1f)
        private val FLIPQ = floatArrayOf(0f, 1f, 0f, 0f)   // 180° em Y

        private val BONE_NAMES = listOf(
            "hips", "spine", "chest", "upperChest", "neck", "head",
            "leftShoulder", "leftUpperArm", "leftLowerArm", "leftHand",
            "rightShoulder", "rightUpperArm", "rightLowerArm", "rightHand",
            "leftUpperLeg", "leftLowerLeg", "leftFoot", "leftToes",
            "rightUpperLeg", "rightLowerLeg", "rightFoot", "rightToes"
        )

        // ---------------- matemática (quaternions xyzw)
        private fun dist(a: FloatArray, b: FloatArray): Float {
            val x = a[0] - b[0]; val y = a[1] - b[1]; val z = a[2] - b[2]
            return Math.sqrt((x * x + y * y + z * z).toDouble()).toFloat()
        }
        private fun norm(a: FloatArray): FloatArray {
            val l = Math.sqrt((a[0] * a[0] + a[1] * a[1] + a[2] * a[2]).toDouble()).toFloat()
            if (l < 1e-8f) { a[0] = 0f; a[1] = -1f; a[2] = 0f; return a }
            a[0] /= l; a[1] /= l; a[2] /= l; return a
        }
        private fun qMul(a: FloatArray, b: FloatArray) = floatArrayOf(
            a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
            a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
            a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
            a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
        )
        private fun qNorm(q: FloatArray): FloatArray {
            val l = Math.sqrt((q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]).toDouble()).toFloat()
            if (l < 1e-8f) return floatArrayOf(0f, 0f, 0f, 1f)
            return floatArrayOf(q[0] / l, q[1] / l, q[2] / l, q[3] / l)
        }
        private fun qNlerp(a: FloatArray, b: FloatArray, t: Float): FloatArray {
            val s = if (a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3] < 0f) -1f else 1f
            return qNorm(floatArrayOf(a[0] + (s * b[0] - a[0]) * t, a[1] + (s * b[1] - a[1]) * t,
                a[2] + (s * b[2] - a[2]) * t, a[3] + (s * b[3] - a[3]) * t))
        }
        /** Menor rotação que leva a direção [a] em [b] (unitárias). */
        private fun qFromTo(a: FloatArray, b: FloatArray): FloatArray {
            val d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
            if (d < -0.99999f) {
                // oposto: eixo qualquer perpendicular
                var ax = floatArrayOf(-a[1], a[0], 0f)
                if (ax[0] * ax[0] + ax[1] * ax[1] < 1e-6f) ax = floatArrayOf(0f, -a[2], a[1])
                norm(ax); return floatArrayOf(ax[0], ax[1], ax[2], 0f)
            }
            return qNorm(floatArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0], 1f + d))
        }
        private fun qFromMat(m: FloatArray): FloatArray {
            // colunas de m (4x4 col-major) com escala removida
            fun col(c: Int): FloatArray { val x = m[c * 4]; val y = m[c * 4 + 1]; val z = m[c * 4 + 2]
                val l = Math.sqrt((x * x + y * y + z * z).toDouble()).toFloat().coerceAtLeast(1e-8f); return floatArrayOf(x / l, y / l, z / l) }
            val c0 = col(0); val c1 = col(1); val c2 = col(2)
            val m00 = c0[0]; val m10 = c0[1]; val m20 = c0[2]
            val m01 = c1[0]; val m11 = c1[1]; val m21 = c1[2]
            val m02 = c2[0]; val m12 = c2[1]; val m22 = c2[2]
            val tr = m00 + m11 + m22
            val q = FloatArray(4)
            if (tr > 0f) {
                val s = Math.sqrt((tr + 1f).toDouble()).toFloat() * 2f
                q[3] = 0.25f * s; q[0] = (m21 - m12) / s; q[1] = (m02 - m20) / s; q[2] = (m10 - m01) / s
            } else if (m00 > m11 && m00 > m22) {
                val s = Math.sqrt((1f + m00 - m11 - m22).toDouble()).toFloat() * 2f
                q[3] = (m21 - m12) / s; q[0] = 0.25f * s; q[1] = (m01 + m10) / s; q[2] = (m02 + m20) / s
            } else if (m11 > m22) {
                val s = Math.sqrt((1f + m11 - m00 - m22).toDouble()).toFloat() * 2f
                q[3] = (m02 - m20) / s; q[0] = (m01 + m10) / s; q[1] = 0.25f * s; q[2] = (m12 + m21) / s
            } else {
                val s = Math.sqrt((1f + m22 - m00 - m11).toDouble()).toFloat() * 2f
                q[3] = (m10 - m01) / s; q[0] = (m02 + m20) / s; q[1] = (m12 + m21) / s; q[2] = 0.25f * s
            }
            return qNorm(q)
        }
        /** T(pos) * R(q) * S(s) em [m] (4x4 col-major). */
        private fun qToMat(m: FloatArray, q: FloatArray, pos: FloatArray, s: Float) {
            val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
            m[0] = (1 - 2 * (y * y + z * z)) * s; m[1] = (2 * (x * y + z * w)) * s; m[2] = (2 * (x * z - y * w)) * s; m[3] = 0f
            m[4] = (2 * (x * y - z * w)) * s; m[5] = (1 - 2 * (x * x + z * z)) * s; m[6] = (2 * (y * z + x * w)) * s; m[7] = 0f
            m[8] = (2 * (x * z + y * w)) * s; m[9] = (2 * (y * z - x * w)) * s; m[10] = (1 - 2 * (x * x + y * y)) * s; m[11] = 0f
            m[12] = pos[0]; m[13] = pos[1]; m[14] = pos[2]; m[15] = 1f
        }

        /** Quaternion xyzw a partir da parte 3x3 de uma matriz 4x4 (para o chamador). */
        fun quatOf(m: FloatArray): FloatArray = qFromMat(m)

        // ---------------- leitura do GLB
        fun parse(bytes: ByteArray, name: String): VrmModel {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size > 20 && bb.getInt(0) == 0x46546C67) { "Não é um arquivo VRM/GLB." }
            var json: JSONObject? = null; var bin = -1
            var off = 12
            while (off + 8 <= bytes.size) {
                val len = bb.getInt(off); val type = bb.getInt(off + 4)
                if (type == 0x4E4F534A) json = JSONObject(String(bytes, off + 8, len, Charsets.UTF_8))
                if (type == 0x004E4942 && bin < 0) bin = off + 8
                off += 8 + len
            }
            val j = json ?: error("Sem JSON."); require(bin >= 0) { "Sem dados binários." }
            val req = j.optJSONArray("extensionsRequired")
            if (req != null) for (i in 0 until req.length()) {
                val e = req.getString(i)
                require(e != "KHR_draco_mesh_compression" && e != "EXT_meshopt_compression") { "Compressão $e não é suportada." }
            }
            val ext = j.optJSONObject("extensions")
            val v0 = ext?.optJSONObject("VRM"); val v1 = ext?.optJSONObject("VRMC_vrm")
            require(v0 != null || v1 != null) { "O arquivo não tem a extensão VRM (é um GLB comum)." }

            // mapa humanóide: nome -> nó
            val human = HashMap<String, Int>()
            if (v0 != null) {
                val hb = v0.optJSONObject("humanoid")?.optJSONArray("humanBones")
                if (hb != null) for (i in 0 until hb.length()) { val o = hb.getJSONObject(i); human[o.getString("bone")] = o.getInt("node") }
            } else {
                val hb = v1!!.optJSONObject("humanoid")?.optJSONObject("humanBones")
                if (hb != null) for (k in hb.keys()) human[k] = hb.getJSONObject(k).getInt("node")
            }
            require(human.containsKey("head") && human.containsKey("hips")) { "VRM sem ossos humanóides (head/hips)." }
            val flip = v0 == null   // VRM 1.0 olha para +Z; o app usa -Z como frente

            val nodes = j.getJSONArray("nodes"); val nN = nodes.length()
            val parent = IntArray(nN) { -1 }
            for (i in 0 until nN) { val ch = nodes.getJSONObject(i).optJSONArray("children"); if (ch != null) for (k in 0 until ch.length()) parent[ch.getInt(k)] = i }
            val world = Array(nN) { FloatArray(16) }; val done = BooleanArray(nN)
            fun local(n: JSONObject): FloatArray {
                val m = FloatArray(16)
                val mm = n.optJSONArray("matrix")
                if (mm != null) { for (i in 0 until 16) m[i] = mm.getDouble(i).toFloat(); return m }
                val t = n.optJSONArray("translation"); val r = n.optJSONArray("rotation"); val s = n.optJSONArray("scale")
                val q = if (r != null) floatArrayOf(r.getDouble(0).toFloat(), r.getDouble(1).toFloat(), r.getDouble(2).toFloat(), r.getDouble(3).toFloat()) else IDQ
                val p = if (t != null) floatArrayOf(t.getDouble(0).toFloat(), t.getDouble(1).toFloat(), t.getDouble(2).toFloat()) else floatArrayOf(0f, 0f, 0f)
                qToMat(m, qNorm(q), p, 1f)
                if (s != null) Matrix.scaleM(m, 0, s.getDouble(0).toFloat(), s.getDouble(1).toFloat(), s.getDouble(2).toFloat())
                return m
            }
            fun calc(i: Int) {
                if (done[i]) return
                val l = local(nodes.getJSONObject(i))
                if (parent[i] >= 0) { calc(parent[i]); Matrix.multiplyMM(world[i], 0, world[parent[i]], 0, l, 0) } else System.arraycopy(l, 0, world[i], 0, 16)
                done[i] = true
            }
            for (i in 0 until nN) calc(i)

            // ossos usados
            val present = BONE_NAMES.filter { human[it] != null }
            val boneArr = Array<Bone?>(present.size) { Bone(present[it], human[present[it]]!!) }
            val nodeToJoint = HashMap<Int, Int>()
            for ((i, b) in boneArr.withIndex()) nodeToJoint[b!!.node] = i + 1
            fun jointOfNode(n0: Int): Int { var n = n0; while (n >= 0) { nodeToJoint[n]?.let { return it }; n = parent[n] }; return 0 }

            // escala: olhos do avatar na altura dos seus olhos
            val headNode = human["head"]!!
            val headY = world[headNode][13]
            require(headY > 0.2f) { "Modelo com altura inválida." }
            val eyeY = headY * 1.05f
            val s = -VRRenderer.FLOOR_Y / eyeY
            fun posA(w: FloatArray): FloatArray = if (flip) floatArrayOf(-w[12] * s, w[13] * s, -w[14] * s) else floatArrayOf(w[12] * s, w[13] * s, w[14] * s)
            val restPos = Array(boneArr.size) { posA(world[boneArr[it]!!.node]) }
            val restRot = Array(boneArr.size) { val q = qFromMat(world[boneArr[it]!!.node]); if (flip) qMul(FLIPQ, q) else q }
            val inv = Array(boneArr.size) { val o = FloatArray(16); Matrix.invertM(o, 0, world[boneArr[it]!!.node], 0); o }
            val handDir = arrayOfNulls<FloatArray>(2)
            for (side in 0..1) {
                val pre = if (side == 0) "left" else "right"
                val hi = present.indexOf(pre + "Hand"); val mid = human[pre + "MiddleProximal"] ?: human[pre + "IndexProximal"]
                if (hi >= 0 && mid != null) {
                    val mp = posA(world[mid]); val hp = restPos[hi]
                    handDir[side] = norm(floatArrayOf(mp[0] - hp[0], mp[1] - hp[1], mp[2] - hp[2]))
                }
            }

            // buffers, texturas, materiais
            val accessors = j.getJSONArray("accessors"); val views = j.getJSONArray("bufferViews")
            fun accInfo(i: Int): Triple<JSONObject, Int, Int> {
                val a = accessors.getJSONObject(i); val bv = a.optInt("bufferView", -1)
                require(bv >= 0) { "Acessor sem bufferView (sparse não suportado)." }
                val v = views.getJSONObject(bv)
                val comps = when (a.getString("type")) { "SCALAR" -> 1; "VEC2" -> 2; "VEC3" -> 3; "VEC4" -> 4; "MAT4" -> 16; else -> 1 }
                return Triple(a, bin + v.optInt("byteOffset", 0) + a.optInt("byteOffset", 0), comps)
            }
            fun readF(i: Int): FloatArray {
                val (a, base, comps) = accInfo(i)
                val v = views.getJSONObject(a.getInt("bufferView"))
                val ct = a.getInt("componentType"); val norm = a.optBoolean("normalized", false); val n = a.getInt("count")
                val csz = when (ct) { 5120, 5121 -> 1; 5122, 5123 -> 2; else -> 4 }
                val stride = v.optInt("byteStride", 0).let { if (it == 0) comps * csz else it }
                val out = FloatArray(n * comps)
                for (e in 0 until n) for (c in 0 until comps) {
                    val p = base + e * stride + c * csz
                    out[e * comps + c] = when (ct) {
                        5126 -> bb.getFloat(p)
                        5121 -> (bb.get(p).toInt() and 0xFF).let { if (norm) it / 255f else it.toFloat() }
                        5120 -> bb.get(p).toFloat().let { if (norm) Math.max(it / 127f, -1f) else it }
                        5123 -> (bb.getShort(p).toInt() and 0xFFFF).let { if (norm) it / 65535f else it.toFloat() }
                        5122 -> bb.getShort(p).toFloat().let { if (norm) Math.max(it / 32767f, -1f) else it }
                        else -> bb.getInt(p).toFloat()
                    }
                }
                return out
            }
            fun readIdx(i: Int): IntArray {
                val (a, base, _) = accInfo(i)
                val v = views.getJSONObject(a.getInt("bufferView"))
                val ct = a.getInt("componentType"); val n = a.getInt("count")
                val csz = when (ct) { 5121 -> 1; 5123 -> 2; else -> 4 }
                val stride = v.optInt("byteStride", 0).let { if (it == 0) csz else it }
                return IntArray(n) { e -> val p = base + e * stride
                    when (ct) { 5121 -> bb.get(p).toInt() and 0xFF; 5123 -> bb.getShort(p).toInt() and 0xFFFF; else -> bb.getInt(p) } }
            }
            val images = j.optJSONArray("images") ?: JSONArray()
            val texArr = j.optJSONArray("textures") ?: JSONArray()
            val bitmaps = ArrayList<Bitmap?>()
            val texToBmp = IntArray(texArr.length()) { -1 }
            val imgToBmp = HashMap<Int, Int>()
            fun bmpForTexture(t: Int): Int {
                if (t < 0 || t >= texArr.length()) return -1
                if (texToBmp[t] >= 0) return texToBmp[t]
                val src = texArr.getJSONObject(t).optInt("source", -1)
                if (src < 0 || src >= images.length()) return -1
                val id = imgToBmp.getOrPut(src) {
                    val im = images.getJSONObject(src); val bv = im.optInt("bufferView", -1)
                    var bmp: Bitmap? = null
                    if (bv >= 0) {
                        val v = views.getJSONObject(bv); val o = bin + v.optInt("byteOffset", 0); val l = v.getInt("byteLength")
                        val bo = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, o, l, bo)
                        var ss = 1; while (maxOf(bo.outWidth, bo.outHeight) / ss > 1024) ss *= 2
                        bmp = BitmapFactory.decodeByteArray(bytes, o, l, BitmapFactory.Options().apply { inSampleSize = ss })
                    }
                    bitmaps.add(bmp); bitmaps.size - 1
                }
                texToBmp[t] = id; return id
            }
            val mats = j.optJSONArray("materials") ?: JSONArray()
            val vrm0Props = v0?.optJSONArray("materialProperties")
            val matCache = HashMap<Int, Mat>()
            fun material(i: Int): Mat = matCache.getOrPut(i) {
                if (i < 0 || i >= mats.length()) return@getOrPut Mat(floatArrayOf(0.8f, 0.8f, 0.8f, 1f), -1, 0, 0.5f)
                val m = mats.getJSONObject(i); val pbr = m.optJSONObject("pbrMetallicRoughness")
                val bf = pbr?.optJSONArray("baseColorFactor")
                val col = if (bf != null) floatArrayOf(bf.getDouble(0).toFloat(), bf.getDouble(1).toFloat(), bf.getDouble(2).toFloat(), bf.getDouble(3).toFloat()) else floatArrayOf(1f, 1f, 1f, 1f)
                var tex = pbr?.optJSONObject("baseColorTexture")?.optInt("index", -1) ?: -1
                var cut = m.optDouble("alphaCutoff", 0.5).toFloat()
                var mode = when (m.optString("alphaMode", "OPAQUE")) { "MASK" -> 1; "BLEND" -> 2; else -> 0 }
                val mp = vrm0Props?.optJSONObject(i)
                if (mp != null) {
                    if (tex < 0) tex = mp.optJSONObject("textureProperties")?.optInt("_MainTex", -1) ?: -1
                    val rt = mp.optJSONObject("tagMap")?.optString("RenderType", "") ?: ""
                    if (mode == 0 && rt == "TransparentCutout") mode = 1
                    if (mode == 0 && rt == "Transparent") mode = 2
                    mp.optJSONObject("floatProperties")?.let { if (it.has("_Cutoff")) cut = it.getDouble("_Cutoff").toFloat() }
                }
                Mat(col, bmpForTexture(tex), mode, cut)
            }

            val meshes = j.getJSONArray("meshes"); val skins = j.optJSONArray("skins") ?: JSONArray()
            val batches = ArrayList<Batch>(); var tris = 0
            for (ni in 0 until nN) {
                val nd = nodes.getJSONObject(ni); val mi = nd.optInt("mesh", -1); if (mi < 0) continue
                val skinIdx = nd.optInt("skin", -1)
                val skinJoints = if (skinIdx >= 0) skins.getJSONObject(skinIdx).getJSONArray("joints") else null
                val nodeJoint = jointOfNode(ni)
                val prims = meshes.getJSONObject(mi).getJSONArray("primitives")
                for (pi in 0 until prims.length()) {
                    val pr = prims.getJSONObject(pi)
                    if (pr.optInt("mode", 4) != 4) continue
                    val at = pr.getJSONObject("attributes"); if (!at.has("POSITION") || !pr.has("indices")) continue
                    val pos = readF(at.getInt("POSITION")); val nv = pos.size / 3
                    val nrm = if (at.has("NORMAL")) readF(at.getInt("NORMAL")) else FloatArray(nv * 3)
                    val uv = if (at.has("TEXCOORD_0")) readF(at.getInt("TEXCOORD_0")) else FloatArray(nv * 2)
                    val jo = if (skinJoints != null && at.has("JOINTS_0")) readF(at.getInt("JOINTS_0")) else null
                    val we = if (jo != null && at.has("WEIGHTS_0")) readF(at.getInt("WEIGHTS_0")) else null
                    val idxAll = readIdx(pr.getInt("indices"))
                    val vbuf = FloatArray(nv * 16)
                    val wm = world[ni]
                    for (v in 0 until nv) {
                        var px = pos[v * 3]; var py = pos[v * 3 + 1]; var pz = pos[v * 3 + 2]
                        var nx = nrm[v * 3]; var ny = nrm[v * 3 + 1]; var nz = nrm[v * 3 + 2]
                        val o = v * 16
                        if (jo != null && we != null) {
                            var sum = 0f
                            for (k in 0..3) sum += we[v * 4 + k]
                            for (k in 0..3) {
                                val w = if (sum > 0f) we[v * 4 + k] / sum else if (k == 0) 1f else 0f
                                val node = skinJoints!!.getInt(jo[v * 4 + k].toInt().coerceIn(0, skinJoints.length() - 1))
                                vbuf[o + 8 + k] = jointOfNode(node).toFloat(); vbuf[o + 12 + k] = w
                            }
                        } else {
                            // sem skin: aplica a transformação do nó e prende ao osso mais próximo
                            val x = wm[0] * px + wm[4] * py + wm[8] * pz + wm[12]
                            val y = wm[1] * px + wm[5] * py + wm[9] * pz + wm[13]
                            val z = wm[2] * px + wm[6] * py + wm[10] * pz + wm[14]
                            val qx = wm[0] * nx + wm[4] * ny + wm[8] * nz
                            val qy = wm[1] * nx + wm[5] * ny + wm[9] * nz
                            val qz = wm[2] * nx + wm[6] * ny + wm[10] * nz
                            px = x; py = y; pz = z; nx = qx; ny = qy; nz = qz
                            vbuf[o + 8] = nodeJoint.toFloat(); vbuf[o + 12] = 1f
                        }
                        vbuf[o] = px; vbuf[o + 1] = py; vbuf[o + 2] = pz
                        vbuf[o + 3] = nx; vbuf[o + 4] = ny; vbuf[o + 5] = nz
                        vbuf[o + 6] = uv[v * 2]; vbuf[o + 7] = uv[v * 2 + 1]
                    }
                    val mat = material(pr.optInt("material", -1))
                    // divide em pedaços de até 65535 vértices (índices de 16 bits)
                    var t0 = 0; val triN = idxAll.size / 3
                    while (t0 < triN) {
                        val remap = if (nv <= 65535) null else IntArray(nv) { -1 }
                        val used = ArrayList<Int>(); val outIdx = ArrayList<Short>()
                        var t = t0
                        while (t < triN) {
                            if (remap != null && used.size + 3 > 65535) break
                            for (k in 0..2) {
                                val o = idxAll[t * 3 + k]
                                if (remap == null) outIdx.add(o.toShort())
                                else { if (remap[o] < 0) { remap[o] = used.size; used.add(o) }; outIdx.add(remap[o].toShort()) }
                            }
                            t++
                        }
                        val vcount = if (remap == null) nv else used.size
                        val fb = ByteBuffer.allocateDirect(vcount * 64).order(ByteOrder.nativeOrder()).asFloatBuffer()
                        if (remap == null) fb.put(vbuf) else for (o in used) fb.put(vbuf, o * 16, 16)
                        fb.position(0)
                        val ib = ByteBuffer.allocateDirect(outIdx.size * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
                        for (x in outIdx) ib.put(x); ib.position(0)
                        batches.add(Batch(fb, ib, outIdx.size, vcount, mat))
                        tris += outIdx.size / 3
                        t0 = t
                    }
                }
            }
            require(batches.isNotEmpty()) { "Nenhuma malha encontrada." }
            return VrmModel(name, batches, bitmaps, boneArr, restPos, restRot, inv, handDir, s, flip, tris)
        }
    }
}

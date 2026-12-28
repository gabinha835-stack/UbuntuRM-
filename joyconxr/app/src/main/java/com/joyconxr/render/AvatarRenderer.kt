package com.joyconxr.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.GLES20
import android.opengl.Matrix
import com.joyconxr.net.OnlineSession
import com.joyconxr.net.RemotePeer

/**
 * Desenha os jogadores remotos como avatares de blocos. O mundo DELES é girado 180° em Y e
 * colocado [DIST] m à nossa frente: o -Z deles (para onde olham) aponta para nós, e a direita
 * deles vira a nossa esquerda, como numa conversa cara a cara.
 */
class AvatarRenderer(private val gl: GlDraw) {

    private class View(val peer: RemotePeer) {
        val head = FloatArray(16); val l = FloatArray(16); val r = FloatArray(16)
        var init = false
        var lastSeq = -1
        var tex = 0
        var bmp: Bitmap? = null
        var texName = ""
        var texColor = 0
        var lastLv = false; var lastRv = false
        var sx = 0f; var sz = 0f; var syaw = 0f
    }

    /** Avatar .vrm do jogador local (só aparece no espelho e na gravação; não é enviado aos outros). */
    @Volatile var vrm: VrmModel? = null
    private val vrmJoints = FloatArray(32 * 12)
    private val rootM = FloatArray(16); private val invRoot = FloatArray(16)
    private val tA = FloatArray(16); private val tH = FloatArray(16)
    private val lPos = FloatArray(3); private val rPos = FloatArray(3)
    private val lFwd = FloatArray(3); private val rFwd = FloatArray(3)

    private fun drawSelfVrm(vp: FloatArray, v: View, vm: VrmModel, head: FloatArray, hx: Float, hy: Float, hz: Float): Boolean {
        if (vm.jointCount > 32) return false
        val yaw = Math.toDegrees(Math.atan2(head[8].toDouble(), head[10].toDouble())).toFloat()
        Matrix.setIdentityM(rootM, 0)
        Matrix.translateM(rootM, 0, hx, VRRenderer.FLOOR_Y + hy, hz)
        Matrix.rotateM(rootM, 0, yaw, 0f, 1f, 0f)
        Matrix.invertM(invRoot, 0, rootM, 0)
        Matrix.multiplyMM(tA, 0, invRoot, 0, head, 0)
        val hq = VrmModel.quatOf(tA)
        val p = v.peer
        for (side in 0..1) {
            Matrix.multiplyMM(tH, 0, wTmp, 0, if (side == 0) v.l else v.r, 0)
            Matrix.multiplyMM(tA, 0, invRoot, 0, tH, 0)
            val pp = if (side == 0) lPos else rPos; val ff = if (side == 0) lFwd else rFwd
            pp[0] = tA[12]; pp[1] = tA[13]; pp[2] = tA[14]
            ff[0] = -tA[8]; ff[1] = -tA[9]; ff[2] = -tA[10]
        }
        vm.pose(vrmJoints, hq, p.leftValid, lPos, lFwd, p.rightValid, rPos, rFwd, p.legs)
        vm.draw(vp, rootM, vrmJoints)
        return true
    }

    /** Pernas do rastreio de corpo do jogador local (ou null). */
    fun setSelfLegs(l: FloatArray?) { selfPeer.legs = l }

    private val aim = FloatArray(16)
    private val aimM = FloatArray(16)

    /** Caixa longa em Y com [len] m de comprimento, saindo de (0,0,0) na direção [d] (no referencial de [base]). */
    private fun limb(vp: FloatArray, base: FloatArray, d: FloatArray, o: Int, len: Float, w: Float, r: Float, g: Float, b: Float): Boolean {
        val yx = d[o]; val yy = d[o + 1]; val yz = d[o + 2]
        var rx = 0f; var ry = 0f; var rz = 1f
        if (Math.abs(yz) > 0.9f) { rx = 1f; rz = 0f }
        // x = normalize(cross(y, ref))
        var xx = yy * rz - yz * ry; var xy = yz * rx - yx * rz; var xz = yx * ry - yy * rx
        val xl = Math.sqrt((xx * xx + xy * xy + xz * xz).toDouble()).toFloat().coerceAtLeast(1e-5f)
        xx /= xl; xy /= xl; xz /= xl
        val zx = xy * yz - xz * yy; val zy = xz * yx - xx * yz; val zz = xx * yy - xy * yx
        aim[0] = xx; aim[1] = xy; aim[2] = xz; aim[3] = 0f
        aim[4] = yx; aim[5] = yy; aim[6] = yz; aim[7] = 0f
        aim[8] = zx; aim[9] = zy; aim[10] = zz; aim[11] = 0f
        aim[12] = yx * len / 2f; aim[13] = yy * len / 2f; aim[14] = yz * len / 2f; aim[15] = 1f
        Matrix.multiplyMM(aimM, 0, base, 0, aim, 0)
        gl.box(vp, aimM, w, len, w, r, g, b, 1f)
        return true
    }

    private val views = HashMap<String, View>()
    private val world = FloatArray(16)
    private val m = FloatArray(16)
    private val m2 = FloatArray(16)
    private val m3 = FloatArray(16)
    private val pts = FloatArray(6)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dist = 1.8f

    init {
        Matrix.setIdentityM(world, 0)
        Matrix.translateM(world, 0, 0f, 0f, -dist)
        Matrix.rotateM(world, 0, 180f, 0f, 1f, 0f)
    }

    private fun smooth(dst: FloatArray, src: FloatArray, a: Float) {
        for (i in 0 until 16) dst[i] += (src[i] - dst[i]) * a
    }

    fun update(session: OnlineSession, dt: Float) {
        session.expire()
        val a = (1f - Math.exp(-dt * 18.0).toFloat()).coerceIn(0.05f, 1f)
        val it = views.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (!session.peers.containsKey(e.key)) {
                if (e.value.tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(e.value.tex), 0); gl.forgetTexture(e.value.tex) }
                it.remove()
            }
        }
        for ((id, p) in session.peers) {
            val v = views.getOrPut(id) { View(p) }
            if (v.lastSeq == p.seq) continue
            v.lastSeq = p.seq
            if (!v.init) {
                System.arraycopy(p.head, 0, v.head, 0, 16)
                System.arraycopy(p.left, 0, v.l, 0, 16)
                System.arraycopy(p.right, 0, v.r, 0, 16)
                v.sx = p.wx; v.sz = p.wz; v.syaw = p.wyaw
                v.init = true
            }
            // o alvo muda ~15x/s; o suavizado alcança entre pacotes
            v.lastLv = p.leftValid; v.lastRv = p.rightValid
        }
        for ((_, v) in views) {
            if (!v.init) continue
            smooth(v.head, v.peer.head, a)
            smooth(v.l, v.peer.left, a)
            smooth(v.r, v.peer.right, a)
            v.sx += (v.peer.wx - v.sx) * a
            v.sz += (v.peer.wz - v.sz) * a
            val dy = ((v.peer.wyaw - v.syaw + 540f) % 360f) - 180f
            v.syaw += dy * a
        }
    }

    private val wTmp = FloatArray(16)

    // meu próprio avatar: só aparece refletido no espelho do mundo
    private val selfPeer = RemotePeer("self")
    private val selfView = View(selfPeer).also { it.init = true }

    fun updateSelf(head: FloatArray, l: FloatArray, lv: Boolean, r: FloatArray, rv: Boolean,
                   cfg: com.joyconxr.net.OnlineConfig, x: Float, z: Float, yaw: Float) {
        selfPeer.name = cfg.name
        selfPeer.color = com.joyconxr.net.OnlineConfig.COLORS[cfg.colorIdx.coerceIn(0, com.joyconxr.net.OnlineConfig.COLORS.lastIndex)]
        selfPeer.shape = cfg.shape
        selfPeer.leftValid = lv; selfPeer.rightValid = rv
        System.arraycopy(head, 0, selfView.head, 0, 16)
        System.arraycopy(l, 0, selfView.l, 0, 16)
        System.arraycopy(r, 0, selfView.r, 0, 16)
        selfView.sx = x; selfView.sz = z; selfView.syaw = yaw
    }

    /** Desenha o meu avatar (e, se [others], os remotos) no espaço refletido; ignora quem está atrás do plano do espelho. */
    fun drawReflected(vp: FloatArray, vx: Float, vz: Float, planeZ: Float, others: Boolean) {
        if (selfView.sz > planeZ + 0.2f) drawOne(vp, selfView, true, vx, vz, false)
        if (others) for ((_, v) in views) if (v.init && v.sz > planeZ + 0.3f) drawOne(vp, v, true, vx, vz)
    }

    /** Meu avatar no lugar onde estou no mundo (usado só na câmera/gravação, para eu aparecer no vídeo). */
    fun drawSelf(vp: FloatArray) {
        drawOne(vp, selfView, true, selfView.sx, selfView.sz, false)
    }

    /** [worldMode]: avatares ficam onde estão no mundo virtual; senão, na nossa frente (realidade mista). [vx],[vz]: onde estamos. */
    fun draw(vp: FloatArray, worldMode: Boolean, vx: Float, vz: Float) {
        for ((_, v) in views) if (v.init) drawOne(vp, v, worldMode, vx, vz)
    }

    private fun drawOne(vp: FloatArray, v: View, worldMode: Boolean, vx: Float, vz: Float, drawTag: Boolean = true) {
        if (worldMode) {
            Matrix.setIdentityM(wTmp, 0)
            Matrix.translateM(wTmp, 0, v.sx, 0f, v.sz)
            Matrix.rotateM(wTmp, 0, v.syaw, 0f, 1f, 0f)
        } else System.arraycopy(world, 0, wTmp, 0, 16)
        val p = v.peer
        val c = p.color
        val cr = Color.red(c) / 255f; val cg = Color.green(c) / 255f; val cb = Color.blue(c) / 255f

        // cabeça no mundo do espectador
        Matrix.multiplyMM(m, 0, wTmp, 0, v.head, 0)
        // posição da cabeça: a matriz recebida só tem rotação; a cabeça fica na origem do mundo remoto
        val hx = m[12]; val hy = m[13]; val hz = m[14]
        val vm = vrm
        if (vm != null && v === selfView && drawSelfVrm(vp, v, vm, m, hx, hy, hz)) return
        val wide = if (p.shape == 2) 1.25f else 1f
        gl.box(vp, m, 0.20f * wide, 0.23f, 0.21f, cr, cg, cb, 1f)
        // viseira / olhos na frente (-Z da cabeça)
        Matrix.translateM(m2, 0, m, 0, 0f, 0.02f, -0.106f)
        gl.box(vp, m2, 0.16f * wide, 0.07f, 0.01f, 0.05f, 0.07f, 0.12f, 1f)
        Matrix.translateM(m2, 0, m, 0, -0.04f * wide, 0.02f, -0.113f)
        gl.box(vp, m2, 0.03f, 0.03f, 0.01f, 0.9f, 1f, 1f, 1f)
        Matrix.translateM(m2, 0, m, 0, 0.04f * wide, 0.02f, -0.113f)
        gl.box(vp, m2, 0.03f, 0.03f, 0.01f, 0.9f, 1f, 1f, 1f)
        when (p.shape) {
            0 -> { // robô: antena
                Matrix.translateM(m2, 0, m, 0, 0f, 0.16f, 0f)
                gl.box(vp, m2, 0.02f, 0.10f, 0.02f, 0.8f, 0.8f, 0.85f, 1f)
                Matrix.translateM(m2, 0, m, 0, 0f, 0.22f, 0f)
                gl.box(vp, m2, 0.05f, 0.05f, 0.05f, 1f, 0.3f, 0.3f, 1f)
            }
            1 -> { // gato: orelhas
                Matrix.translateM(m2, 0, m, 0, -0.07f, 0.15f, 0f)
                gl.box(vp, m2, 0.06f, 0.08f, 0.04f, cr * 0.8f, cg * 0.8f, cb * 0.8f, 1f)
                Matrix.translateM(m2, 0, m, 0, 0.07f, 0.15f, 0f)
                gl.box(vp, m2, 0.06f, 0.08f, 0.04f, cr * 0.8f, cg * 0.8f, cb * 0.8f, 1f)
            }
            else -> { // alien: olhos grandes laterais
                Matrix.translateM(m2, 0, m, 0, -0.14f, 0.03f, -0.06f)
                gl.box(vp, m2, 0.05f, 0.08f, 0.06f, 0.1f, 0.1f, 0.12f, 1f)
                Matrix.translateM(m2, 0, m, 0, 0.14f, 0.03f, -0.06f)
                gl.box(vp, m2, 0.05f, 0.08f, 0.06f, 0.1f, 0.1f, 0.12f, 1f)
            }
        }

        // tronco: acompanha só o giro (yaw) da cabeça, para não tombar junto
        val fx = -m[8]; val fz = -m[10]         // direção do olhar no mundo do espectador (-Z da cabeça)
        val yawDeg = Math.toDegrees(Math.atan2(-fx.toDouble(), -fz.toDouble())).toFloat()
        Matrix.setIdentityM(m3, 0)
        Matrix.translateM(m3, 0, hx, hy - 0.42f, hz)
        Matrix.rotateM(m3, 0, yawDeg, 0f, 1f, 0f)
        gl.box(vp, m3, 0.36f, 0.48f, 0.18f, cr * 0.6f, cg * 0.6f, cb * 0.6f, 1f)
        // pernas até o chão
        val legTop = hy - 0.66f
        val legH = (legTop - VRRenderer.FLOOR_Y).coerceAtLeast(0.1f)
        val lg = p.legs
        for (side in intArrayOf(-1, 1)) {
            if (lg != null) {
                // rastreio de corpo: coxa e canela seguem a pose (esquerda da pessoa = -X)
                val o = if (side < 0) 0 else 6
                Matrix.setIdentityM(m3, 0)
                Matrix.translateM(m3, 0, hx, legTop, hz)
                Matrix.rotateM(m3, 0, yawDeg, 0f, 1f, 0f)
                Matrix.translateM(m3, 0, side * 0.09f, 0f, 0f)
                val half = legH / 2f
                limb(vp, m3, lg, o, half, 0.13f, cr * 0.45f, cg * 0.45f, cb * 0.45f)
                System.arraycopy(m3, 0, m2, 0, 16)
                Matrix.translateM(m2, 0, lg[o] * half, lg[o + 1] * half, lg[o + 2] * half)
                limb(vp, m2, lg, o + 3, half, 0.11f, cr * 0.4f, cg * 0.4f, cb * 0.4f)
                continue
            }
            Matrix.setIdentityM(m3, 0)
            Matrix.translateM(m3, 0, hx, legTop - legH / 2f, hz)
            Matrix.rotateM(m3, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(m3, 0, side * 0.09f, 0f, 0f)
            gl.box(vp, m3, 0.13f, legH, 0.13f, cr * 0.45f, cg * 0.45f, cb * 0.45f, 1f)
        }

        // mãos + braços
        for (side in 0..1) {
            val valid = if (side == 0) p.leftValid else p.rightValid
            if (!valid) continue
            val hm = if (side == 0) v.l else v.r
            Matrix.multiplyMM(m, 0, wTmp, 0, hm, 0)
            val sx = if (side == 0) -0.22f else 0.22f
            // ombro (no referencial do tronco)
            Matrix.setIdentityM(m2, 0)
            Matrix.translateM(m2, 0, hx, hy - 0.22f, hz)
            Matrix.rotateM(m2, 0, yawDeg, 0f, 1f, 0f)
            val shx = m2[12] + m2[0] * sx; val shy = m2[13] + m2[1] * sx; val shz = m2[14] + m2[2] * sx
            pts[0] = shx; pts[1] = shy; pts[2] = shz
            pts[3] = m[12]; pts[4] = m[13]; pts[5] = m[14]
            gl.lines(vp, IDENT, pts, 6, cr, cg, cb, 1f, 6f)
            // "controle" na mão: corpo comprido + ponta clara
            gl.box(vp, m, 0.05f, 0.04f, 0.14f, 0.2f, 0.2f, 0.24f, 1f)
            Matrix.translateM(m2, 0, m, 0, 0f, 0f, -0.08f)
            gl.box(vp, m2, 0.04f, 0.03f, 0.03f, cr, cg, cb, 1f)
        }

        if (!drawTag) return
        // nome (billboard virado para quem olha, que está na origem)
        ensureTag(v)
        Matrix.setIdentityM(m3, 0)
        Matrix.translateM(m3, 0, hx, hy + 0.38f, hz)
        val face = Math.toDegrees(Math.atan2(-(hx - vx).toDouble(), -(hz - vz).toDouble())).toFloat()
        Matrix.rotateM(m3, 0, face, 0f, 1f, 0f)
        gl.texturedQuad(vp, m3, 0.5f, 0.125f, v.tex, 1f)
    }

    private fun ensureTag(v: View) {
        val p = v.peer
        if (v.tex == 0) v.tex = gl.createTexture()
        if (v.bmp == null) v.bmp = Bitmap.createBitmap(256, 64, Bitmap.Config.ARGB_8888)
        if (v.texName == p.name && v.texColor == p.color && v.texName.isNotEmpty()) return
        val b = v.bmp!!
        val cv = Canvas(b)
        cv.drawColor(0x00000000, android.graphics.PorterDuff.Mode.CLEAR)
        paint.color = 0xB0101828.toInt()
        cv.drawRoundRect(0f, 0f, 256f, 64f, 20f, 20f, paint)
        paint.color = p.color
        paint.textSize = 34f
        paint.isFakeBoldText = true
        paint.textAlign = Paint.Align.CENTER
        cv.drawText(p.name.take(14), 128f, 44f, paint)
        gl.uploadTexture(v.tex, b)
        v.texName = p.name; v.texColor = p.color
    }

    fun release() {
        for ((_, v) in views) if (v.tex != 0) { GLES20.glDeleteTextures(1, intArrayOf(v.tex), 0); gl.forgetTexture(v.tex) }
        views.clear()
    }

    companion object {
        private val IDENT = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
    }
}

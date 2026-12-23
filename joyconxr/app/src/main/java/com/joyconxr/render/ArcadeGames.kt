package com.joyconxr.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.opengl.Matrix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Três minijogos originais que usam os controles (ou os braços do Dayly Body) como ferramenta:
 *  - FRUTAS: corte frutas com a espada (ponta = frente do controle); bombas tiram vida.
 *  - TENIS: tênis de mesa contra o computador. A raquete é o controle, com a face virada para a frente.
 *  - TIRO: pistola; gatilho ZR/R (direita) ou ZL/L (esquerda), ou um empurrão rápido da mão para a frente.
 *
 * Limites honestos: tudo é feito de caixas (visual simples), a raquete tem uma ajuda de mira para compensar o
 * rastreio impreciso, e nada disso foi testado em aparelho. Mundo: X direita, Y cima, -Z à frente.
 */
class ArcadeGames {
    @Volatile var mode = 0
        private set
    @Volatile var active = false
        private set
    @Volatile var over = false
        private set
    @Volatile var score = 0
        private set
    @Volatile var score2 = 0
        private set
    @Volatile var status = ""
        private set

    @Volatile private var cmdMode = 0
    @Volatile private var cmdLevel = 1
    @Volatile private var cmdStop = false
    fun requestStart(m: Int, level: Int) { cmdLevel = level; cmdMode = m }
    fun requestStop() { cmdStop = true }

    private var level = 1
    private var t = 0f
    private var fx = 0f
    private val rnd = java.util.Random(7)
    private val sfx = Sfx()

    // ------------------------------------------------------------------ mãos
    private class Hand {
        val p = FloatArray(3); val pp = FloatArray(3); val f = FloatArray(3); val v = FloatArray(3)
        val base = FloatArray(3); val tip = FloatArray(3); val tipPrev = FloatArray(3); val tipVel = FloatArray(3)
        var tipSpeed = 0f
        var valid = false
        var shotCd = 0f
        var trigPrev = false
    }
    private val hands = arrayOf(Hand(), Hand())
    private val v4 = FloatArray(4)
    private val o4 = FloatArray(4)

    private fun updateHand(s: Int, m: FloatArray, dt: Float) {
        val h = hands[s]
        System.arraycopy(h.p, 0, h.pp, 0, 3)
        h.p[0] = m[12]; h.p[1] = m[13]; h.p[2] = m[14]
        h.f[0] = -m[8]; h.f[1] = -m[9]; h.f[2] = -m[10]
        if (h.valid && dt > 1e-4f) {
            for (k in 0..2) h.v[k] += ((h.p[k] - h.pp[k]) / dt - h.v[k]) * 0.5f
            val sp = sqrt(h.v[0] * h.v[0] + h.v[1] * h.v[1] + h.v[2] * h.v[2])
            if (sp > 12f) for (k in 0..2) h.v[k] *= 12f / sp
        } else for (k in 0..2) h.v[k] = 0f
        // lâmina (só usada nas frutas)
        pt(m, 0f, 0f, BASE_Z, h.base)
        pt(m, 0f, 0f, BASE_Z - BLADE_LEN, h.tip)
        if (h.valid && dt > 1e-4f) {
            for (k in 0..2) h.tipVel[k] = (h.tip[k] - h.tipPrev[k]) / dt
            h.tipSpeed = sqrt(h.tipVel[0] * h.tipVel[0] + h.tipVel[1] * h.tipVel[1] + h.tipVel[2] * h.tipVel[2])
        } else h.tipSpeed = 0f
        System.arraycopy(h.tip, 0, h.tipPrev, 0, 3)
        h.valid = true
        h.shotCd = (h.shotCd - dt).coerceAtLeast(0f)
    }

    private fun pt(m: FloatArray, x: Float, y: Float, z: Float, out: FloatArray) {
        v4[0] = x; v4[1] = y; v4[2] = z; v4[3] = 1f
        Matrix.multiplyMV(o4, 0, m, 0, v4, 0)
        out[0] = o4[0]; out[1] = o4[1]; out[2] = o4[2]
    }

    private fun distToBlade(s: Int, px: Float, py: Float, pz: Float): Float {
        val a = hands[s].base; val b = hands[s].tip
        val abx = b[0] - a[0]; val aby = b[1] - a[1]; val abz = b[2] - a[2]
        val apx = px - a[0]; val apy = py - a[1]; val apz = pz - a[2]
        val len2 = abx * abx + aby * aby + abz * abz
        val tt = if (len2 > 1e-6f) ((apx * abx + apy * aby + apz * abz) / len2).coerceIn(0f, 1f) else 0f
        val dx = px - (a[0] + abx * tt); val dy = py - (a[1] + aby * tt); val dz = pz - (a[2] + abz * tt)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    // ------------------------------------------------------------------ ciclo
    fun update(dt0: Float, paused: Boolean, mL: FloatArray, mR: FloatArray, trigL: Boolean, trigR: Boolean) {
        val sm = cmdMode
        if (sm != 0) { cmdMode = 0; begin(sm, cmdLevel) }
        if (cmdStop) { cmdStop = false; active = false; over = false; mode = 0; status = ""; clearAll() }
        if (!active) return
        val dt = dt0.coerceIn(0f, 0.05f)
        if (paused) { hands[0].valid = false; hands[1].valid = false; return }
        updateHand(0, mL, dt); updateHand(1, mR, dt)
        t += dt
        fx = (fx - dt * 2.5f).coerceAtLeast(0f)
        if (!over) when (mode) {
            FRUIT -> stepFruit(dt)
            TENNIS -> stepTennis(dt)
            SHOOT -> stepShoot(dt, trigL, trigR)
        }
        stepSparks(dt)
        hudDirty = true
    }

    private fun clearAll() {
        fruits.clear(); halves.clear(); sparks.clear(); targets.clear(); tracers.clear()
        ballLive = false
    }

    private fun begin(m: Int, lv: Int) {
        clearAll()
        mode = m; level = lv.coerceIn(0, 2); t = 0f; fx = 0f
        score = 0; score2 = 0; combo = 0; lives = 3; over = false; active = true
        hands[0].valid = false; hands[1].valid = false
        spawnT = 1f; ammo = 12; reloadT = 0f; msg = ""; msgT = 0f
        pointTimer = 0f; ballLive = false; roundT = 60f
        if (m == TENNIS) { pointTimer = 0.01f; serveNext = true }
        status = ""
        hudDirty = true
    }

    private fun end(gameOver: Boolean) {
        over = gameOver
        if (!gameOver) active = false
        status = when (mode) {
            FRUIT -> "Fim: $score pontos"
            TENNIS -> if (score > score2) "Você venceu $score x $score2!" else "Você perdeu $score x $score2"
            else -> "Fim: $score pontos, $hitCount acertos"
        }
        hudDirty = true
    }

    private fun say(s: String, sec: Float = 1.2f) { msg = s; msgT = sec }

    // ------------------------------------------------------------------ FRUTAS
    private class Fruit(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float,
                        val kind: Int, val bomb: Boolean) {
        var rot = 0f; var spin = 0f; var wentUp = false; val r = 0.14f
    }
    private class Half(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float,
                       val kind: Int, var rot: Float, val spin: Float, var life: Float)
    private val fruits = ArrayList<Fruit>()
    private val halves = ArrayList<Half>()
    private var spawnT = 1f
    private var combo = 0
    private var lives = 3
    private var comboT = 0f

    private fun stepFruit(dt: Float) {
        if (t > START_DELAY) {
            spawnT -= dt
            if (spawnT <= 0f) {
                spawnT = SPAWN_EVERY[level] * (0.75f + 0.5f * rnd.nextFloat())
                var n = 1 + (if (rnd.nextFloat() < 0.35f) 1 else 0) + (if (level == 2 && rnd.nextFloat() < 0.3f) 1 else 0)
                while (n-- > 0) spawnFruit()
            }
        }
        comboT -= dt; if (comboT <= 0f) combo = 0
        val it = fruits.iterator()
        while (it.hasNext()) {
            val f = it.next()
            f.vy -= 7f * dt
            f.x += f.vx * dt; f.y += f.vy * dt; f.z += f.vz * dt
            f.rot += f.spin * dt
            if (f.vy > 0f) f.wentUp = true
            var cut = -1
            for (s in 0..1) {
                val h = hands[s]
                if (h.valid && h.tipSpeed > MIN_CUT_SPEED && distToBlade(s, f.x, f.y, f.z) < f.r + 0.035f) { cut = s; break }
            }
            if (cut >= 0) { it.remove(); cutFruit(f, cut); if (over) return; continue }
            if (f.y < VRRenderer.FLOOR_Y - 0.15f && f.vy < 0f) {
                it.remove()
                if (!f.bomb && f.wentUp) {
                    combo = 0; lives--; fx = 0.6f; sfx.miss()
                    if (lives <= 0) { end(true); return }
                }
            }
        }
        val hi = halves.iterator()
        while (hi.hasNext()) {
            val h = hi.next()
            h.life -= dt; if (h.life <= 0f) { hi.remove(); continue }
            h.vy -= 7f * dt
            h.x += h.vx * dt; h.y += h.vy * dt; h.z += h.vz * dt; h.rot += h.spin * dt
        }
    }

    private fun spawnFruit() {
        val bomb = rnd.nextFloat() < BOMB_CHANCE[level]
        val x = (rnd.nextFloat() * 2f - 1f) * 0.85f
        val z = -1.0f - rnd.nextFloat() * 0.6f
        val y0 = VRRenderer.FLOOR_Y + 0.05f
        val apex = -0.15f + rnd.nextFloat() * 0.7f
        val vy = sqrt(2f * 7f * (apex - y0))
        val f = Fruit(x, y0, z, -x * 0.3f + (rnd.nextFloat() - 0.5f) * 0.4f, vy, 0.1f + rnd.nextFloat() * 0.3f,
            rnd.nextInt(FRUIT_COL.size), bomb)
        f.spin = (rnd.nextFloat() - 0.5f) * 360f
        fruits += f
    }

    private fun cutFruit(f: Fruit, s: Int) {
        val h = hands[s]
        var tx = h.tipVel[0]; var ty = h.tipVel[1]
        val l = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-3f); tx /= l; ty /= l
        if (f.bomb) {
            lives--; combo = 0; fx = 1f; sfx.boom()
            burst(f.x, f.y, f.z, 0.15f, 0.15f, 0.15f, 18)
            burst(f.x, f.y, f.z, 1f, 0.4f, 0.1f, 14)
            if (lives <= 0) end(true)
            return
        }
        combo++; comboT = 1.4f
        score += 10 + (combo - 1).coerceAtMost(10) * 2
        sfx.slice()
        val c = FRUIT_COL[f.kind]
        for (sign in intArrayOf(-1, 1)) {
            halves += Half(f.x, f.y, f.z, f.vx + (-ty) * 1.3f * sign + tx * 0.6f, f.vy + 0.5f, f.vz + tx * 0.4f * sign,
                f.kind, f.rot, f.spin * 1.5f + sign * 120f, 1.1f)
        }
        burst(f.x, f.y, f.z, c[0], c[1], c[2], 10)
    }

    // ------------------------------------------------------------------ TÊNIS DE MESA
    private var ballLive = false
    private var bx = 0f; private var by = 0f; private var bz = 0f
    private var bvx = 0f; private var bvy = 0f; private var bvz = 0f
    private var lastHitter = 0
    private var valid = false
    private var aiDecided = false
    private var pointTimer = 0f
    private var serveNext = false
    private var ballTime = 0f
    private val hitCd = FloatArray(2)

    private fun stepTennis(dt: Float) {
        if (t < START_DELAY) return
        hitCd[0] = (hitCd[0] - dt).coerceAtLeast(0f); hitCd[1] = (hitCd[1] - dt).coerceAtLeast(0f)
        if (pointTimer > 0f) {
            pointTimer -= dt
            if (pointTimer <= 0f) {
                if (score >= WIN_POINTS || score2 >= WIN_POINTS) { end(true); return }
                serveNext = true
            }
            return
        }
        if (serveNext) { serveNext = false; serve() }
        if (!ballLive) return
        val sp = sqrt(bvx * bvx + bvy * bvy + bvz * bvz)
        val n = (sp * dt / 0.03f).toInt().coerceIn(1, 6)
        val h = dt / n
        for (i in 0 until n) { integrate(h); if (!ballLive) return }
        ballTime += dt
        if (ballTime > 10f) resolveFall()
    }

    private fun serve() {
        bx = (rnd.nextFloat() - 0.5f) * 0.5f; by = TT_TOP + 0.28f; bz = TT_FAR + 0.1f
        lastHitter = 2; valid = false; aiDecided = false; ballTime = 0f
        launchTo(0.35f * (rnd.nextFloat() * 2f - 1f), -1.2f - rnd.nextFloat() * 0.3f, 0.8f)
        ballLive = true
        say("Saque!", 0.8f)
    }

    private fun launchTo(tx: Float, tz: Float, tt: Float) {
        bvx = (tx - bx) / tt; bvz = (tz - bz) / tt
        bvy = (TT_TOP + BALL_R - by + 0.5f * G * tt * tt) / tt
    }

    private fun integrate(h: Float) {
        val py = by; val pz = bz
        bvy -= G * h
        bx += bvx * h; by += bvy * h; bz += bvz * h
        // raquetes
        for (s in 0..1) {
            val hd = hands[s]
            if (!hd.valid || hitCd[s] > 0f) continue
            val nx = hd.f[0]; val ny = hd.f[1]; val nz = hd.f[2]
            val cx = hd.p[0] + nx * 0.12f; val cy = hd.p[1] + ny * 0.12f; val cz = hd.p[2] + nz * 0.12f
            val dx = bx - cx; val dy = by - cy; val dz = bz - cz
            val dn = dx * nx + dy * ny + dz * nz
            val lat2 = dx * dx + dy * dy + dz * dz - dn * dn
            val vn = (bvx - hd.v[0]) * nx + (bvy - hd.v[1]) * ny + (bvz - hd.v[2]) * nz
            if (abs(dn) < 0.08f && lat2 < 0.18f * 0.18f && vn < 0f) {
                paddleHit(s, nx, ny, nz, vn)
                return
            }
        }
        // rede
        if (((pz > TT_NET && bz <= TT_NET) || (pz < TT_NET && bz >= TT_NET)) &&
            by < TT_TOP + 0.15f + BALL_R && by > TT_TOP - 0.1f && abs(bx) < TT_HALF_W + 0.1f) {
            bvz *= -0.2f; bvx *= 0.3f
            sfx.bounce()
            pointFor(if (lastHitter == 1) 2 else 1, "Na rede!")
            return
        }
        // mesa
        if (bvy < 0f && by - BALL_R <= TT_TOP && py - BALL_R > TT_TOP - 0.03f &&
            abs(bx) <= TT_HALF_W && bz <= TT_NEAR + 0.02f && bz >= TT_FAR - 0.02f) {
            by = TT_TOP + BALL_R; bvy = -bvy * 0.88f
            sfx.bounce()
            val far = bz < TT_NET
            if (lastHitter == 1) {
                if (far && !valid) valid = true
                else if (far) { pointFor(1, "Ponto!"); return }
                else { pointFor(2, "Bola curta!"); return }
            } else {
                if (!far && !valid) valid = true
                else if (!far) { pointFor(2, "Você deixou passar"); return }
                else { pointFor(1, "Ponto!"); return }
            }
        }
        // adversário
        if (lastHitter == 1 && valid && !aiDecided && bvz < 0f && bz <= TT_FAR + 0.25f) {
            aiDecided = true
            if (rnd.nextFloat() < AI_SKILL[level]) {
                lastHitter = 2; valid = false
                launchTo((rnd.nextFloat() * 2f - 1f) * 0.5f, -1.15f - rnd.nextFloat() * 0.4f, 0.75f)
                sfx.pong()
            }
        }
        if (by < VRRenderer.FLOOR_Y + 0.1f || bz < TT_FAR - 2f || bz > 2f || abs(bx) > 4f) resolveFall()
    }

    private fun paddleHit(s: Int, nx: Float, ny: Float, nz: Float, vn: Float) {
        val hd = hands[s]
        // reflexo relativo à raquete em movimento
        var rx = bvx - (1f + 0.85f) * vn * nx
        var ry = bvy - (1f + 0.85f) * vn * ny
        var rz = bvz - (1f + 0.85f) * vn * nz
        // ajuda de mira: mistura com um arremesso que cai na metade do adversário
        val tt = 0.8f
        val ax = (bx * 0.3f - bx) / tt
        val az = (-2.4f - bz) / tt
        val ay = (TT_TOP + BALL_R - by + 0.5f * G * tt * tt) / tt
        rx = 0.55f * ax + 0.45f * rx; ry = 0.55f * ay + 0.45f * ry; rz = 0.55f * az + 0.45f * rz
        val sp = sqrt(rx * rx + ry * ry + rz * rz)
        if (sp > 9f) { rx *= 9f / sp; ry *= 9f / sp; rz *= 9f / sp }
        bvx = rx; bvy = ry; bvz = rz
        lastHitter = 1; valid = false; aiDecided = false
        hitCd[s] = 0.25f
        sfx.pong()
        burst(bx, by, bz, 1f, 1f, 0.6f, 4)
    }

    private fun resolveFall() {
        val player = if (lastHitter == 1) valid else !valid
        pointFor(if (player) 1 else 2, if (player) "Ponto!" else "Ponto do adversário")
    }

    private fun pointFor(winner: Int, text: String) {
        if (!ballLive) return
        ballLive = false
        if (winner == 1) { score++; sfx.good() } else { score2++; sfx.miss() }
        say(text, 1.4f)
        pointTimer = 1.6f
    }

    // ------------------------------------------------------------------ TIRO AO ALVO
    private class Target(val x: Float, val y: Float, val z: Float, val r: Float, var life: Float, val max: Float)
    private class Tracer(val a: FloatArray, val b: FloatArray, var life: Float)
    private val targets = ArrayList<Target>()
    private val tracers = ArrayList<Tracer>()
    private var ammo = 12
    private var reloadT = 0f
    private var roundT = 60f
    private var hitCount = 0
    private var shotCount = 0

    private fun stepShoot(dt: Float, trigL: Boolean, trigR: Boolean) {
        if (t < START_DELAY) return
        roundT -= dt
        if (roundT <= 0f) { end(true); return }
        spawnT -= dt
        if (spawnT <= 0f && targets.size < MAX_TARGETS[level]) {
            spawnT = TARGET_EVERY[level] * (0.7f + 0.6f * rnd.nextFloat())
            val z = -3.5f - rnd.nextFloat() * 4.5f
            val r = 0.16f + 0.04f * (-z)
            val life = TARGET_LIFE[level]
            targets += Target((rnd.nextFloat() * 2f - 1f) * 2.2f, -0.5f + rnd.nextFloat() * 1.8f, z, r, life, life)
        }
        val ti = targets.iterator()
        while (ti.hasNext()) { val g = ti.next(); g.life -= dt; if (g.life <= 0f) ti.remove() }
        val tr = tracers.iterator()
        while (tr.hasNext()) { val x = tr.next(); x.life -= dt; if (x.life <= 0f) tr.remove() }

        // recarregar: apontar a pistola para baixo
        val down = hands.any { it.valid && it.f[1] < -0.75f }
        if (ammo < 12) {
            if (down) { reloadT += dt; if (reloadT >= 0.8f) { ammo = 12; reloadT = 0f; sfx.reload(); say("Recarregada", 0.8f) } }
            else reloadT = 0f
        }
        for (s in 0..1) {
            val h = hands[s]
            val trig = if (s == 0) trigL else trigR
            val thrust = (h.v[0] * h.f[0] + h.v[1] * h.f[1] + h.v[2] * h.f[2]) > 1.7f
            val fire = (trig && !h.trigPrev) || (thrust && h.shotCd <= 0f && !down)
            h.trigPrev = trig
            if (fire && h.shotCd <= 0f) { h.shotCd = 0.3f; shoot(s) }
        }
    }

    private fun shoot(s: Int) {
        if (ammo <= 0) { sfx.click(); say("Sem munição: aponte para baixo", 1f); return }
        ammo--; shotCount++
        sfx.shot()
        val h = hands[s]
        val ox = h.p[0] + h.f[0] * 0.15f; val oy = h.p[1] + h.f[1] * 0.15f; val oz = h.p[2] + h.f[2] * 0.15f
        var ex = ox + h.f[0] * 14f; var ey = oy + h.f[1] * 14f; var ez = oz + h.f[2] * 14f
        var best: Target? = null; var bestT = 1e9f; var bestD = 0f
        for (g in targets) {
            if (h.f[2] > -0.05f) continue
            val tt = (g.z - oz) / h.f[2]
            if (tt <= 0f) continue
            val px = ox + h.f[0] * tt; val py = oy + h.f[1] * tt
            val d = sqrt((px - g.x) * (px - g.x) + (py - g.y) * (py - g.y)) / g.r
            if (d <= 1f && tt < bestT) { best = g; bestT = tt; bestD = d }
        }
        if (best != null) {
            ex = ox + h.f[0] * bestT; ey = oy + h.f[1] * bestT; ez = oz + h.f[2] * bestT
            val pts = if (bestD < 0.33f) 100 else if (bestD < 0.66f) 50 else 25
            score += pts; hitCount++
            targets.remove(best)
            sfx.ding(pts)
            burst(best.x, best.y, best.z, 1f, if (pts == 100) 0.85f else 0.3f, 0.2f, 12)
            say(if (pts == 100) "NA MOSCA! +100" else "+$pts", 0.8f)
        }
        tracers += Tracer(floatArrayOf(ox, oy, oz), floatArrayOf(ex, ey, ez), 0.08f)
    }

    // ------------------------------------------------------------------ partículas
    private class Spark(var x: Float, var y: Float, var z: Float, val vx: Float, val vy: Float, val vz: Float,
                        var life: Float, val r: Float, val g: Float, val b: Float)
    private val sparks = ArrayList<Spark>()

    private fun burst(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float, n: Int) {
        for (i in 0 until n) {
            val a = rnd.nextFloat() * (2f * PI.toFloat()); val e = rnd.nextFloat() * 2f - 1f
            val sp = 0.6f + rnd.nextFloat() * 1.8f
            sparks += Spark(x, y, z, kotlin.math.cos(a) * sp, e * sp, sin(a) * sp, 0.5f, r, g, b)
        }
    }

    private fun stepSparks(dt: Float) {
        val it = sparks.iterator()
        while (it.hasNext()) {
            val s = it.next()
            s.life -= dt
            if (s.life <= 0f) { it.remove(); continue }
            s.x += s.vx * dt; s.y += s.vy * dt; s.z += s.vz * dt
        }
    }

    // ------------------------------------------------------------------ desenho
    private val m = FloatArray(16)
    private val m2 = FloatArray(16)
    private val ln = FloatArray(6)

    fun drawHeld(gl: GlDraw, vp: FloatArray, model: FloatArray, side: Int) {
        when (mode) {
            FRUIT -> {
                val c = if (side == 0) floatArrayOf(1f, 0.35f, 0.25f) else floatArrayOf(0.3f, 0.7f, 1f)
                Matrix.translateM(m, 0, model, 0, 0f, 0f, 0.01f)
                gl.box(vp, m, 0.03f, 0.03f, 0.12f, 0.25f, 0.2f, 0.15f, 1f)
                Matrix.translateM(m, 0, model, 0, 0f, 0f, BASE_Z - BLADE_LEN / 2f)
                gl.box(vp, m, 0.012f, 0.05f, BLADE_LEN, 0.85f, 0.88f, 0.92f, 1f)
                gl.box(vp, m, 0.03f, 0.075f, BLADE_LEN, c[0], c[1], c[2], 0.2f)
            }
            TENNIS -> {
                Matrix.translateM(m, 0, model, 0, 0f, 0f, -0.03f)
                gl.box(vp, m, 0.03f, 0.03f, 0.1f, 0.6f, 0.4f, 0.2f, 1f)
                Matrix.translateM(m, 0, model, 0, 0f, 0f, -0.13f)
                if (side == 0) gl.box(vp, m, 0.19f, 0.19f, 0.014f, 0.1f, 0.1f, 0.12f, 1f)
                else gl.box(vp, m, 0.19f, 0.19f, 0.014f, 0.85f, 0.12f, 0.1f, 1f)
            }
            SHOOT -> {
                Matrix.translateM(m, 0, model, 0, 0f, -0.05f, 0.03f)
                gl.box(vp, m, 0.032f, 0.1f, 0.045f, 0.12f, 0.12f, 0.14f, 1f)
                Matrix.translateM(m, 0, model, 0, 0f, 0f, -0.05f)
                gl.box(vp, m, 0.038f, 0.042f, 0.2f, 0.22f, 0.23f, 0.27f, 1f)
                // mira laser: ajuda a apontar
                v4[0] = 0f; v4[1] = 0f; v4[2] = -0.15f; v4[3] = 1f
                Matrix.multiplyMV(o4, 0, model, 0, v4, 0)
                ln[0] = o4[0]; ln[1] = o4[1]; ln[2] = o4[2]
                v4[2] = -12f; Matrix.multiplyMV(o4, 0, model, 0, v4, 0)
                ln[3] = o4[0]; ln[4] = o4[1]; ln[5] = o4[2]
                Matrix.setIdentityM(m2, 0)
                gl.lines(vp, m2, ln, 6, 1f, 0.15f, 0.1f, 0.35f, 2f)
            }
        }
    }

    fun drawWorld(gl: GlDraw, vp: FloatArray) {
        if (!active) return
        when (mode) {
            FRUIT -> drawFruit(gl, vp)
            TENNIS -> drawTennis(gl, vp)
            SHOOT -> drawShoot(gl, vp)
        }
        for (s in sparks) {
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, s.x, s.y, s.z)
            val k = 0.03f * (s.life / 0.5f).coerceIn(0.2f, 1f)
            gl.box(vp, m, k, k, k, s.r, s.g, s.b, 1f)
        }
        drawHud(gl, vp)
    }

    private fun drawFruit(gl: GlDraw, vp: FloatArray) {
        for (f in fruits) {
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, f.x, f.y, f.z)
            Matrix.rotateM(m, 0, f.rot, 0.5f, 1f, 0.3f)
            if (f.bomb) {
                gl.box(vp, m, f.r * 2f, f.r * 2f, f.r * 2f, 0.08f, 0.08f, 0.1f, 1f)
                Matrix.translateM(m2, 0, m, 0, 0f, f.r * 1.25f, 0f)
                gl.box(vp, m2, 0.03f, 0.1f, 0.03f, 1f, 0.45f, 0.1f, 1f)
            } else {
                val c = FRUIT_COL[f.kind]
                gl.box(vp, m, f.r * 2f, f.r * 2f, f.r * 2f, c[0], c[1], c[2], 1f)
                Matrix.translateM(m2, 0, m, 0, 0f, f.r * 1.1f, 0f)
                gl.box(vp, m2, 0.025f, 0.06f, 0.025f, 0.25f, 0.55f, 0.2f, 1f)
            }
        }
        for (h in halves) {
            val c = FRUIT_COL[h.kind]
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, h.x, h.y, h.z)
            Matrix.rotateM(m, 0, h.rot, 0.3f, 0.2f, 1f)
            val a = (h.life / 1.1f).coerceIn(0f, 1f)
            gl.box(vp, m, 0.27f, 0.13f, 0.27f, c[0], c[1], c[2], a)
            gl.box(vp, m, 0.2f, 0.135f, 0.2f, 1f, 0.95f, 0.8f, a)
        }
        if (fx > 0f) {
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, 0f, 0f, -0.6f)
            gl.box(vp, m, 3f, 3f, 0.01f, 1f, 0.1f, 0.05f, 0.25f * fx)
        }
    }

    private fun drawTennis(gl: GlDraw, vp: FloatArray) {
        val len = TT_NEAR - TT_FAR; val cz = (TT_NEAR + TT_FAR) / 2f
        Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, 0f, TT_TOP - 0.02f, cz)
        gl.box(vp, m, TT_HALF_W * 2f, 0.04f, len, 0.06f, 0.3f, 0.65f, 1f)
        // linhas
        Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, 0f, TT_TOP + 0.001f, cz)
        gl.box(vp, m, 0.012f, 0.002f, len, 1f, 1f, 1f, 1f)
        gl.box(vp, m, TT_HALF_W * 2f, 0.002f, 0.012f, 1f, 1f, 1f, 1f)
        // pernas
        for (sx in intArrayOf(-1, 1)) for (zz in floatArrayOf(TT_NEAR - 0.15f, TT_FAR + 0.15f)) {
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, sx * (TT_HALF_W - 0.06f), (TT_TOP + VRRenderer.FLOOR_Y) / 2f, zz)
            gl.box(vp, m, 0.06f, TT_TOP - VRRenderer.FLOOR_Y - 0.04f, 0.06f, 0.15f, 0.15f, 0.18f, 1f)
        }
        // rede
        Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, 0f, TT_TOP + 0.075f, TT_NET)
        gl.box(vp, m, TT_HALF_W * 2f + 0.2f, 0.15f, 0.012f, 0.85f, 0.85f, 0.88f, 0.55f)
        gl.box(vp, m, TT_HALF_W * 2f + 0.2f, 0.012f, 0.014f, 1f, 1f, 1f, 1f)
        if (ballLive) {
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, bx, by, bz)
            gl.box(vp, m, BALL_R * 2f, BALL_R * 2f, BALL_R * 2f, 1f, 0.6f, 0.15f, 1f)
            // sombra na mesa
            if (abs(bx) < TT_HALF_W && bz < TT_NEAR && bz > TT_FAR && by > TT_TOP) {
                Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, bx, TT_TOP + 0.003f, bz)
                gl.box(vp, m, 0.07f, 0.002f, 0.07f, 0f, 0f, 0f, 0.4f)
            }
        }
    }

    private fun drawShoot(gl: GlDraw, vp: FloatArray) {
        for (g in targets) {
            val a = (g.life / g.max).coerceIn(0.3f, 1f)
            val rings = arrayOf(floatArrayOf(1f, 0.85f, 0.1f, 0.2f), floatArrayOf(0.95f, 0.95f, 0.95f, 0.1f), floatArrayOf(0.9f, 0.15f, 0.1f, 0.05f))
            var k = 0
            for ((i, c) in listOf(1f to floatArrayOf(0.9f, 0.15f, 0.1f), 0.66f to floatArrayOf(0.95f, 0.95f, 0.95f),
                0.33f to floatArrayOf(1f, 0.85f, 0.1f)).withIndex()) {
                val sz = g.r * 2f * c.first
                for (rot in intArrayOf(0, 45)) {
                    Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, g.x, g.y, g.z + 0.004f * (i + 1))
                    Matrix.rotateM(m, 0, rot.toFloat(), 0f, 0f, 1f)
                    gl.box(vp, m, sz, sz, 0.006f, c.second[0], c.second[1], c.second[2], a)
                }
                k++
            }
            // pino de apoio
            Matrix.setIdentityM(m, 0); Matrix.translateM(m, 0, g.x, (g.y + VRRenderer.FLOOR_Y) / 2f, g.z - 0.03f)
            gl.box(vp, m, 0.03f, g.y - VRRenderer.FLOOR_Y, 0.03f, 0.3f, 0.3f, 0.34f, 0.8f)
        }
        for (tr in tracers) {
            ln[0] = tr.a[0]; ln[1] = tr.a[1]; ln[2] = tr.a[2]; ln[3] = tr.b[0]; ln[4] = tr.b[1]; ln[5] = tr.b[2]
            Matrix.setIdentityM(m, 0)
            gl.lines(vp, m, ln, 6, 1f, 0.95f, 0.6f, (tr.life / 0.08f).coerceIn(0f, 1f), 4f)
        }
    }

    // ------------------------------------------------------------------ HUD
    private val hudBmp = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
    private val hudCanvas = Canvas(hudBmp)
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hudTex = 0
    private var hudDirty = true
    private var hudLastMs = 0L
    private var msg = ""
    private var msgT = 0f

    fun initGl(gl: GlDraw) { hudTex = gl.createTexture() }

    private fun drawHud(gl: GlDraw, vp: FloatArray) {
        val now = System.currentTimeMillis()
        if (msgT > 0f) { msgT -= 0.016f; if (msgT <= 0f) { msg = ""; hudDirty = true } }
        if (hudDirty && now - hudLastMs > 100) {
            hudDirty = false; hudLastMs = now
            val c = hudCanvas; val p = hudPaint
            c.drawColor(0xCC0B1020.toInt())
            p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.isFakeBoldText = true
            when (mode) {
                FRUIT -> {
                    p.textSize = 76f; c.drawText(if (over) "FIM" else score.toString(), 256f, 96f, p)
                    p.isFakeBoldText = false; p.textSize = 34f; p.color = 0xFFB8C4E0.toInt()
                    c.drawText(if (over) "$score pontos" else if (combo > 1) "combo x$combo" else "corte as frutas, fuja das bombas", 256f, 150f, p)
                    for (i in 0 until 3) { p.color = if (i < lives) 0xFFEF4444.toInt() else 0xFF334155.toInt(); c.drawCircle(196f + i * 60f, 204f, 20f, p) }
                }
                TENNIS -> {
                    p.textSize = 72f; c.drawText(if (over) (if (score > score2) "VITÓRIA" else "DERROTA") else "$score  x  $score2", 256f, 96f, p)
                    p.isFakeBoldText = false; p.textSize = 32f; p.color = 0xFFB8C4E0.toInt()
                    c.drawText(if (msg.isNotEmpty()) msg else "VOCÊ  x  ADVERSÁRIO  (até $WIN_POINTS)", 256f, 150f, p)
                    p.textSize = 26f; c.drawText(if (t < START_DELAY) "prepare-se" else "bata com a face da raquete", 256f, 200f, p)
                }
                else -> {
                    p.textSize = 76f; c.drawText(if (over) "FIM" else score.toString(), 256f, 96f, p)
                    p.isFakeBoldText = false; p.textSize = 32f; p.color = 0xFFB8C4E0.toInt()
                    c.drawText(if (over) "$hitCount acertos em $shotCount tiros" else "tempo ${roundT.toInt().coerceAtLeast(0)}s  ·  munição $ammo/12", 256f, 148f, p)
                    p.textSize = 30f; p.color = 0xFFFDE68A.toInt()
                    c.drawText(if (msg.isNotEmpty()) msg else if (ammo == 0) "aponte para baixo: recarregar" else "", 256f, 200f, p)
                }
            }
            gl.uploadTexture(hudTex, hudBmp)
        }
        Matrix.setIdentityM(m, 0)
        when (mode) {
            FRUIT -> Matrix.translateM(m, 0, 0f, 0.65f, -2.6f)
            TENNIS -> Matrix.translateM(m, 0, 0f, 0.55f, -3.3f)
            else -> Matrix.translateM(m, 0, 0f, 1.5f, -8.8f)
        }
        val k = if (mode == SHOOT) 2f else 1f
        gl.texturedQuad(vp, m, 1.6f * k, 0.8f * k, hudTex, 0.9f)
    }

    fun release() { sfx.release() }

    // ------------------------------------------------------------------ sons sintetizados
    private class Sfx {
        private val sr = 22050
        private val pool = arrayOfNulls<AudioTrack>(8)
        private var idx = 0
        private val rn = java.util.Random(3)
        private val sliceS = gen(0.14f) { i, tt -> ((rn.nextFloat() * 2f - 1f) * exp(-tt * 28f) * 0.6f + sin(2.0 * PI * (1800f - 4000f * tt) * tt).toFloat() * exp(-tt * 20f) * 0.3f) }
        private val boomS = gen(0.5f) { i, tt -> (sin(2.0 * PI * (70f - 60f * tt) * tt).toFloat() * exp(-tt * 6f) * 0.9f + (rn.nextFloat() * 2f - 1f) * exp(-tt * 9f) * 0.5f) }
        private val shotS = gen(0.18f) { i, tt -> ((rn.nextFloat() * 2f - 1f) * exp(-tt * 30f) * 0.7f + sin(2.0 * PI * (400f - 1500f * tt) * tt).toFloat() * exp(-tt * 18f) * 0.5f) }
        private val clickS = gen(0.04f) { i, tt -> ((rn.nextFloat() * 2f - 1f) * exp(-tt * 90f) * 0.5f) }
        private val dingS = gen(0.25f) { i, tt -> (sin(2.0 * PI * 1320.0 * tt).toFloat() * 0.5f + sin(2.0 * PI * 1980.0 * tt).toFloat() * 0.25f) * exp(-tt * 12f) }
        private val dingHiS = gen(0.35f) { i, tt -> (sin(2.0 * PI * 1568.0 * tt).toFloat() * 0.5f + sin(2.0 * PI * 2349.0 * tt).toFloat() * 0.3f) * exp(-tt * 8f) }
        private val pongS = gen(0.07f) { i, tt -> sin(2.0 * PI * 700.0 * tt).toFloat() * exp(-tt * 45f) * 0.7f }
        private val bounceS = gen(0.05f) { i, tt -> sin(2.0 * PI * 320.0 * tt).toFloat() * exp(-tt * 60f) * 0.6f }
        private val goodS = gen(0.3f) { i, tt -> (if (tt < 0.14f) sin(2.0 * PI * 660.0 * tt).toFloat() else sin(2.0 * PI * 880.0 * tt).toFloat()) * exp(-tt * 6f) * 0.5f }
        private val missS = gen(0.3f) { i, tt -> sin(2.0 * PI * (220f - 80f * tt) * tt).toFloat() * exp(-tt * 7f) * 0.6f }
        private val reloadS = gen(0.12f) { i, tt -> sin(2.0 * PI * 500.0 * tt).toFloat() * exp(-tt * 25f) * 0.5f }

        private fun gen(sec: Float, f: (Int, Float) -> Float): ShortArray {
            val n = (sr * sec).toInt()
            return ShortArray(n) { i -> (f(i, i / sr.toFloat()).coerceIn(-1f, 1f) * 30000f).toInt().toShort() }
        }

        private fun play(pcm: ShortArray) {
            try {
                val t = AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(pcm.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
                t.write(pcm, 0, pcm.size)
                t.play()
                pool[idx]?.let { try { it.release() } catch (_: Throwable) {} }
                pool[idx] = t; idx = (idx + 1) % pool.size
            } catch (_: Throwable) {}
        }

        fun slice() = play(sliceS); fun boom() = play(boomS); fun shot() = play(shotS); fun click() = play(clickS)
        fun ding(pts: Int) = play(if (pts >= 100) dingHiS else dingS)
        fun pong() = play(pongS); fun bounce() = play(bounceS); fun good() = play(goodS); fun miss() = play(missS); fun reload() = play(reloadS)
        fun release() { for (i in pool.indices) { try { pool[i]?.release() } catch (_: Throwable) {}; pool[i] = null } }
    }

    companion object {
        const val FRUIT = 1
        const val TENNIS = 2
        const val SHOOT = 3
        private const val START_DELAY = 2f
        private const val BASE_Z = -0.04f
        private const val BLADE_LEN = 0.8f
        private const val MIN_CUT_SPEED = 1.3f
        private val SPAWN_EVERY = floatArrayOf(1.5f, 1.1f, 0.75f)
        private val BOMB_CHANCE = floatArrayOf(0.1f, 0.16f, 0.22f)
        private val FRUIT_COL = arrayOf(
            floatArrayOf(0.9f, 0.15f, 0.15f), floatArrayOf(1f, 0.55f, 0.1f), floatArrayOf(0.4f, 0.8f, 0.2f),
            floatArrayOf(1f, 0.9f, 0.2f), floatArrayOf(0.6f, 0.25f, 0.8f)
        )
        private const val G = 9.8f
        private const val TT_TOP = VRRenderer.FLOOR_Y + 0.78f
        private const val TT_NEAR = -0.55f
        private const val TT_FAR = -3.05f
        private const val TT_NET = -1.8f
        private const val TT_HALF_W = 0.76f
        private const val BALL_R = 0.04f
        private const val WIN_POINTS = 7
        private val AI_SKILL = floatArrayOf(0.7f, 0.82f, 0.92f)
        private val MAX_TARGETS = intArrayOf(3, 4, 5)
        private val TARGET_EVERY = floatArrayOf(1.1f, 0.8f, 0.6f)
        private val TARGET_LIFE = floatArrayOf(3.5f, 2.6f, 1.9f)
    }
}

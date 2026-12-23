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
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Beat Saber simplificado: os controles viram dois sabres (esquerdo vermelho, direito azul),
 * blocos vêm na sua direção no ritmo de uma batida sintetizada e você corta com o sabre da cor certa.
 *
 * Limites honestos: sem direção de corte (qualquer direção vale, desde que o sabre esteja
 * rápido o bastante), sem bombas/paredes, e a música é sintetizada (não há arquivo de música).
 * A posição do sabre vem do rastreio por cor (ou posição padrão) e a ponta aponta conforme
 * a orientação do Joy-Con; sem IMU a lâmina aponta sempre para a frente.
 *
 * Mundo: X direita, Y cima, -Z à frente (cabeça na origem). Tudo é atualizado na thread GL.
 */
class SaberGame {

    @Volatile var active = false
        private set
    @Volatile var over = false
        private set
    @Volatile var score = 0
        private set
    @Volatile var combo = 0
        private set
    @Volatile var maxCombo = 0
        private set
    @Volatile var hits = 0
        private set
    @Volatile var misses = 0
        private set
    @Volatile var health = 1f
        private set
    @Volatile var bpm = 120
        private set

    @Volatile private var cmdStartBpm = 0
    @Volatile private var cmdSong: Pair<SongData, Int>? = null
    private var song: SongData? = null
    private var songTimes = FloatArray(0)
    private var songStr = FloatArray(0)
    private var songIdx = 0
    @Volatile var songName = ""
        private set
    private var songWriter: Thread? = null
    @Volatile private var songStop = false
    @Volatile private var cmdStop = false

    /** Chamado da UI: inicia uma partida no BPM dado (90/120/150). */
    fun requestStart(bpm: Int) { cmdStartBpm = bpm }
    fun requestStop() { cmdStop = true }

    /** Inicia uma partida com música própria; [bpm] só escolhe a dificuldade (90 fácil, 120 normal, 150 difícil). */
    fun requestStartSong(data: SongData, bpm: Int) { cmdSong = Pair(data, bpm) }

    private class Note(var x: Float, var y: Float, var z: Float, val color: Int)
    private class Spark(var x: Float, var y: Float, var z: Float,
                        val vx: Float, val vy: Float, val vz: Float, var life: Float, val color: Int)

    private val notes = ArrayList<Note>()
    private val sparks = ArrayList<Spark>()
    private var rnd = java.util.Random(1)
    private var songTime = 0f
    private var nextBeat = 0
    private var beatDur = 0.5f
    private var lastColor = 1
    private var audio: AudioTrack? = null
    private var audioStarted = false
    private var audioPaused = false
    private var flash = 0f

    // pontas dos sabres (mundo) para velocidade de corte
    private val tipPrev = Array(2) { FloatArray(3) }
    private val tipValid = BooleanArray(2)
    private val tipSpeed = FloatArray(2)
    private val base = Array(2) { FloatArray(3) }
    private val tip = Array(2) { FloatArray(3) }
    private val v4 = FloatArray(4)
    private val o4 = FloatArray(4)

    // HUD
    private val hudBmp = Bitmap.createBitmap(512, 256, Bitmap.Config.ARGB_8888)
    private val hudCanvas = Canvas(hudBmp)
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var hudTex = 0
    private var hudDirty = true
    private var hudLastMs = 0L

    private val m = FloatArray(16)
    private val ln = FloatArray(6)

    fun initGl(gl: GlDraw) { hudTex = gl.createTexture() }

    // ------------------------------------------------------------------ lógica

    /** [paused]: dock aberto. [mL]/[mR]: matriz de cada mão no mundo (coluna-principal). */
    fun update(dt0: Float, paused: Boolean, mL: FloatArray, mR: FloatArray) {
        val sb = cmdStartBpm
        if (sb != 0) { cmdStartBpm = 0; begin(sb) }
        cmdSong?.let { cmdSong = null; begin(it.second, it.first) }
        if (cmdStop) { cmdStop = false; finish(false) }
        if (!active) return

        val dt = dt0.coerceIn(0f, 0.05f)
        computeBlade(0, mL)
        computeBlade(1, mR)
        setAudioPaused(paused)
        if (paused) { tipValid[0] = false; tipValid[1] = false; return }

        for (s in 0..1) {
            if (tipValid[s] && dt > 1e-4f) {
                val dx = tip[s][0] - tipPrev[s][0]; val dy = tip[s][1] - tipPrev[s][1]; val dz = tip[s][2] - tipPrev[s][2]
                val sp = sqrt(dx * dx + dy * dy + dz * dz) / dt
                tipSpeed[s] = tipSpeed[s] * 0.6f + sp * 0.4f
            } else tipSpeed[s] = 0f
            System.arraycopy(tip[s], 0, tipPrev[s], 0, 3)
            tipValid[s] = true
        }

        if (over) { stepSparks(dt); return }

        songTime += dt
        flash = (flash - dt * 3f).coerceAtLeast(0f)
        // gera notas no ritmo
        if (song == null) {
            while (songTime >= nextBeat * beatDur) { spawnBeat(nextBeat); nextBeat++ }
        } else {
            while (songIdx < songTimes.size && songTime >= songTimes[songIdx]) { spawnSongNote(songStr[songIdx]); songIdx++ }
            // fim da música: sem blocos pendentes nem na tela
            if (songIdx >= songTimes.size && notes.isEmpty() && songTime > LEAD + (song?.durationSec ?: 0f) + 1f) {
                finish(true); return
            }
        }
        // a música começa quando a primeira nota chega
        if (!audioStarted && songTime >= LEAD) {
            audioStarted = true; audio?.play()
            song?.let { startSongWriter(it) }
        }

        val it = notes.iterator()
        while (it.hasNext()) {
            val n = it.next()
            n.z += SPEED * dt
            if (n.z > MISS_Z) {
                it.remove(); miss(); continue
            }
            if (n.z < -3.2f) continue // só testa corte perto do jogador
            for (s in 0..1) {
                if (tipSpeed[s] < MIN_SWING) continue
                if (distToBlade(s, n.x, n.y, n.z) > HIT_R) continue
                it.remove()
                if (s == n.color) hit(n) else { bad(n) }
                break
            }
        }
        stepSparks(dt)
        // modo música: a vida zerada não derruba a música; ela toca até o fim (a vida só trava em 0)
        if (health <= 0f) { if (song == null) finish(true) else health = 0f }
        hudDirty = true
    }

    private fun begin(b: Int, data: SongData? = null) {
        finish(false)
        bpm = b
        beatDur = 60f / b
        song = data
        songName = data?.name ?: ""
        if (data != null) {
            val gap = when { b <= 90 -> 0.75f; b <= 120 -> 0.45f; else -> 0.28f }
            songTimes = data.pick(gap)
            songStr = FloatArray(songTimes.size) { i ->
                // força da batida mais próxima (para decidir quando vira par de blocos)
                var best = 0f
                for (k in data.onsetTimes.indices) if (abs(data.onsetTimes[k] - songTimes[i]) < 1e-3f) { best = data.onsetStrength[k]; break }
                best
            }
            songIdx = 0
        } else { songTimes = FloatArray(0); songStr = FloatArray(0) }
        rnd = java.util.Random(b.toLong() * 7919L)
        notes.clear(); sparks.clear()
        score = 0; combo = 0; maxCombo = 0; hits = 0; misses = 0; health = 1f
        songTime = 0f; nextBeat = 0; lastColor = 1; flash = 0f
        tipValid[0] = false; tipValid[1] = false
        over = false; active = true; audioStarted = false; audioPaused = false
        audio = try { if (data != null) buildSongTrack(data) else buildAudio(b) } catch (e: Throwable) { null }
        hudDirty = true
    }

    private fun finish(gameOver: Boolean) {
        if (gameOver) {
            over = true
            notes.clear()
        } else {
            active = false; over = false
        }
        releaseAudio()
        hudDirty = true
    }

    private fun spawnBeat(beat: Int) {
        val r = rnd.nextFloat()
        when {
            r < 0.20f -> {}                                    // pausa
            r < 0.75f -> { lastColor = 1 - lastColor; spawn(lastColor) }    // nota única, alterna a mão
            else -> { spawn(0); spawn(1) }                      // par
        }
    }

    private fun spawnSongNote(strength: Float) {
        val r = rnd.nextFloat()
        if (strength > 0.8f && r < 0.35f) { spawn(0); spawn(1) }
        else { lastColor = 1 - lastColor; spawn(lastColor) }
    }

    private fun spawn(color: Int) {
        val lane = if (color == 0) rnd.nextInt(2) else 2 + rnd.nextInt(2)
        val row = rnd.nextInt(3)
        notes += Note(LANES[lane], ROWS[row], -SPAWN_Z, color)
    }

    private fun hit(n: Note) {
        combo++
        if (combo > maxCombo) maxCombo = combo
        hits++
        val mult = 1 + (combo / 4).coerceAtMost(7)
        score += 100 * mult
        health = (health + 0.03f).coerceAtMost(1f)
        flash = 1f
        burst(n.x, n.y, n.z, n.color, 14)
    }

    private fun bad(n: Note) {
        combo = 0; misses++
        health -= 0.10f
        burst(n.x, n.y, n.z, 2, 8)
    }

    private fun miss() {
        combo = 0; misses++
        health -= 0.08f
    }

    private fun burst(x: Float, y: Float, z: Float, color: Int, n: Int) {
        for (i in 0 until n) {
            val a = rnd.nextFloat() * (2f * PI.toFloat())
            val sp = 0.6f + rnd.nextFloat() * 1.8f
            sparks += Spark(x, y, z, kotlin.math.cos(a) * sp, sin(a) * sp, (rnd.nextFloat() - 0.2f) * 2.5f, 0.5f, color)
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

    private fun computeBlade(s: Int, model: FloatArray) {
        point(model, 0f, 0f, BASE_Z, base[s])
        point(model, 0f, 0f, BASE_Z - BLADE_LEN, tip[s])
    }

    private fun point(model: FloatArray, x: Float, y: Float, z: Float, out: FloatArray) {
        v4[0] = x; v4[1] = y; v4[2] = z; v4[3] = 1f
        Matrix.multiplyMV(o4, 0, model, 0, v4, 0)
        out[0] = o4[0]; out[1] = o4[1]; out[2] = o4[2]
    }

    private fun distToBlade(s: Int, px: Float, py: Float, pz: Float): Float {
        val a = base[s]; val b = tip[s]
        val abx = b[0] - a[0]; val aby = b[1] - a[1]; val abz = b[2] - a[2]
        val apx = px - a[0]; val apy = py - a[1]; val apz = pz - a[2]
        val len2 = abx * abx + aby * aby + abz * abz
        val t = if (len2 > 1e-6f) ((apx * abx + apy * aby + apz * abz) / len2).coerceIn(0f, 1f) else 0f
        val dx = px - (a[0] + abx * t); val dy = py - (a[1] + aby * t); val dz = pz - (a[2] + abz * t)
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    // ------------------------------------------------------------------ desenho

    /** Desenha o sabre no lugar do controle. [side]: 0 esquerdo, 1 direito. */
    fun drawSaber(gl: GlDraw, vp: FloatArray, model: FloatArray, side: Int) {
        val (r, g, b) = if (side == 0) C_RED else C_BLUE
        // cabo
        Matrix.translateM(m, 0, model, 0, 0f, 0f, 0.01f)
        gl.box(vp, m, 0.028f, 0.028f, 0.14f, 0.18f, 0.18f, 0.2f, 1f)
        // lâmina + brilho
        Matrix.translateM(m, 0, model, 0, 0f, 0f, BASE_Z - BLADE_LEN / 2f)
        gl.box(vp, m, 0.016f, 0.016f, BLADE_LEN, r, g, b, 1f)
        gl.box(vp, m, 0.05f, 0.05f, BLADE_LEN, r, g, b, 0.22f)
        Matrix.translateM(m, 0, model, 0, 0f, 0f, BASE_Z - BLADE_LEN / 2f)
        gl.box(vp, m, 0.006f, 0.006f, BLADE_LEN * 1.0f, 1f, 1f, 1f, 0.9f)
    }

    fun drawWorld(gl: GlDraw, vp: FloatArray) {
        if (!active) return
        val beatPhase = if (beatDur > 0f) (songTime % beatDur) / beatDur else 0f
        val pulse = exp(-beatPhase * 4f)
        // trilhos no chão
        for (x in LANES) {
            ln[0] = x; ln[1] = VRRenderer.FLOOR_Y + 0.01f; ln[2] = -SPAWN_Z
            ln[3] = x; ln[4] = VRRenderer.FLOOR_Y + 0.01f; ln[5] = 0f
            Matrix.setIdentityM(m, 0)
            gl.lines(vp, m, ln, 6, 0.25f + 0.5f * pulse, 0.15f, 0.6f + 0.4f * pulse, 0.9f, 3f)
        }
        // linha de chegada
        ln[0] = -0.7f; ln[1] = VRRenderer.FLOOR_Y + 0.01f; ln[2] = HIT_Z
        ln[3] = 0.7f; ln[4] = VRRenderer.FLOOR_Y + 0.01f; ln[5] = HIT_Z
        gl.lines(vp, m, ln, 6, 0.9f, 0.9f, 1f, 0.5f + 0.5f * flash, 3f)

        for (n in notes) {
            val (r, g, b) = if (n.color == 0) C_RED else C_BLUE
            Matrix.setIdentityM(m, 0)
            Matrix.translateM(m, 0, n.x, n.y, n.z)
            gl.box(vp, m, 0.24f, 0.24f, 0.24f, r * 0.9f, g * 0.9f, b * 0.9f, 1f)
            Matrix.translateM(m, 0, 0f, 0f, 0.125f)
            gl.box(vp, m, 0.11f, 0.11f, 0.01f, 1f, 1f, 1f, 1f)
        }
        for (s in sparks) {
            val (r, g, b) = when (s.color) { 0 -> C_RED; 1 -> C_BLUE; else -> C_GRAY }
            Matrix.setIdentityM(m, 0)
            Matrix.translateM(m, 0, s.x, s.y, s.z)
            val k = 0.03f * (s.life / 0.5f).coerceIn(0.2f, 1f)
            gl.box(vp, m, k, k, k, r, g, b, 1f)
        }
        drawHud(gl, vp)
    }

    private fun drawHud(gl: GlDraw, vp: FloatArray) {
        val now = System.currentTimeMillis()
        if (hudDirty && now - hudLastMs > 100) {
            hudDirty = false; hudLastMs = now
            val c = hudCanvas
            c.drawColor(0xCC0B1020.toInt())
            val p = hudPaint
            p.color = Color.WHITE
            p.textAlign = Paint.Align.CENTER
            p.isFakeBoldText = true
            p.textSize = 72f
            c.drawText(if (over) "FIM" else score.toString(), 256f, 92f, p)
            p.textSize = 34f
            p.isFakeBoldText = false
            p.color = 0xFFB8C4E0.toInt()
            c.drawText(
                if (over) "pontos $score  ·  melhor combo $maxCombo" else "combo $combo   ·   x${1 + (combo / 4).coerceAtMost(7)}",
                256f, 148f, p
            )
            // barra de vida
            p.color = 0xFF1E293B.toInt()
            c.drawRect(56f, 190f, 456f, 222f, p)
            p.color = if (health > 0.35f) 0xFF22C55E.toInt() else 0xFFEF4444.toInt()
            c.drawRect(56f, 190f, 56f + 400f * health.coerceIn(0f, 1f), 222f, p)
            gl.uploadTexture(hudTex, hudBmp)
        }
        Matrix.setIdentityM(m, 0)
        Matrix.translateM(m, 0, 0f, 0.75f, -6f)
        gl.texturedQuad(vp, m, 2.4f, 1.2f, hudTex, 0.9f)
    }

    // ------------------------------------------------------------------ áudio sintetizado

    private fun buildAudio(b: Int): AudioTrack {
        val sr = 22050
        val beat = 60f / b
        val beats = 8
        val n = (sr * beat * beats).toInt()
        val buf = FloatArray(n)
        val rn = java.util.Random(5)
        val bass = floatArrayOf(55f, 55f, 65.4f, 49f, 55f, 55f, 73.4f, 49f)
        for (k in 0 until beats) {
            val t0 = (k * beat * sr).toInt()
            // bumbo
            val kl = (sr * 0.28f).toInt()
            var ph = 0.0
            for (i in 0 until kl) {
                val t = i / sr.toFloat()
                val f = 45f + 110f * exp(-t * 28f)
                ph += 2.0 * PI * f / sr
                add(buf, t0 + i, (sin(ph) * exp(-t * 9f) * 0.9f).toFloat())
            }
            // chimbal no contratempo
            val th = t0 + (beat * sr / 2f).toInt()
            for (i in 0 until (sr * 0.05f).toInt()) {
                val t = i / sr.toFloat()
                add(buf, th + i, (rn.nextFloat() * 2f - 1f) * exp(-t * 90f) * 0.22f)
            }
            // caixa nos tempos 2 e 4
            if (k % 2 == 1) for (i in 0 until (sr * 0.14f).toInt()) {
                val t = i / sr.toFloat()
                val tone = sin(2.0 * PI * 190.0 * t).toFloat() * 0.35f
                add(buf, t0 + i, ((rn.nextFloat() * 2f - 1f) * 0.5f + tone) * exp(-t * 28f) * 0.6f)
            }
            // baixo
            val bl = (beat * sr * 0.9f).toInt()
            for (i in 0 until bl) {
                val t = i / sr.toFloat()
                val s = sin(2.0 * PI * bass[k] * t).toFloat()
                add(buf, t0 + i, (if (s > 0) 0.5f else -0.5f) * 0.25f * exp(-t * 2.5f))
            }
        }
        val pcm = ShortArray(n) { (buf[it].coerceIn(-1f, 1f) * 32000f).toInt().toShort() }
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(n * 2)
            .build()
        track.write(pcm, 0, n)
        track.setLoopPoints(0, n, -1)
        return track
    }

    /** Faixa em modo stream: o PCM da música vai sendo escrito por uma thread própria. */
    private fun buildSongTrack(d: SongData): AudioTrack {
        val mask = if (d.channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val min = AudioTrack.getMinBufferSize(d.sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(d.sampleRate).setChannelMask(mask).build())
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(max(min * 4, 32768))
            .build()
    }

    private fun startSongWriter(d: SongData) {
        val tr = audio ?: return
        songStop = false
        songWriter = Thread({
            var pos = 0
            val chunk = 4096
            while (!songStop && pos < d.pcm.size) {
                val n = minOf(chunk, d.pcm.size - pos)
                val w = try { tr.write(d.pcm, pos, n) } catch (_: Throwable) { -1 }
                if (w <= 0) { if (songStop) break; try { Thread.sleep(5) } catch (_: InterruptedException) { break }; continue }
                pos += w
            }
        }, "saber-song").apply { isDaemon = true; start() }
    }

    private fun add(buf: FloatArray, i: Int, v: Float) { if (i in buf.indices) buf[i] += v }

    private fun setAudioPaused(p: Boolean) {
        val a = audio ?: return
        if (!audioStarted) return
        if (p && !audioPaused) { try { a.pause() } catch (_: Throwable) {}; audioPaused = true }
        else if (!p && audioPaused) { try { a.play() } catch (_: Throwable) {}; audioPaused = false }
    }

    private fun releaseAudio() {
        songStop = true
        audio?.let { try { it.pause(); it.flush() } catch (_: Throwable) {} }
        try { songWriter?.join(400) } catch (_: Throwable) {}
        songWriter = null
        audio?.let { try { it.stop() } catch (_: Throwable) {}; it.release() }
        audio = null; audioStarted = false
    }

    fun release() { releaseAudio(); active = false }

    companion object {
        const val SPAWN_Z = 14f
        const val HIT_Z = -0.9f
        const val SPEED = 7f
        const val LEAD = (SPAWN_Z + HIT_Z) / SPEED   // HIT_Z negativo: |HIT_Z| = 0.9
        const val MISS_Z = -0.1f
        const val HIT_R = 0.20f
        const val MIN_SWING = 1.1f
        const val BASE_Z = -0.08f
        const val BLADE_LEN = 1.0f
        val LANES = floatArrayOf(-0.45f, -0.15f, 0.15f, 0.45f)
        val ROWS = floatArrayOf(-0.45f, -0.05f, 0.35f)
        private val C_RED = Triple(1f, 0.15f, 0.2f)
        private val C_BLUE = Triple(0.15f, 0.5f, 1f)
        private val C_GRAY = Triple(0.7f, 0.7f, 0.75f)
    }
}

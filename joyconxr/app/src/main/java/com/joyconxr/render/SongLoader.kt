package com.joyconxr.render

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/** Música decodificada (PCM 16 bits intercalado, 1 ou 2 canais) mais os instantes de batida detectados. */
class SongData(
    val name: String,
    val pcm: ShortArray,
    val sampleRate: Int,
    val channels: Int,
    /** Instantes (s) e força (0..1) de cada batida detectada, em ordem de tempo. */
    val onsetTimes: FloatArray,
    val onsetStrength: FloatArray
) {
    val durationSec: Float get() = pcm.size / channels.toFloat() / sampleRate

    /** Escolhe as batidas que viram blocos: respeita um intervalo mínimo, dando preferência às mais fortes. */
    fun pick(minGapSec: Float): FloatArray {
        val idx = onsetTimes.indices.sortedByDescending { onsetStrength[it] }
        val taken = ArrayList<Float>()
        val sorted = java.util.TreeSet<Float>()
        for (i in idx) {
            val t = onsetTimes[i]
            val lo = sorted.floor(t); val hi = sorted.ceiling(t)
            if ((lo != null && t - lo < minGapSec) || (hi != null && hi - t < minGapSec)) continue
            sorted.add(t); taken.add(t)
        }
        return sorted.toFloatArray()
    }
}

/**
 * Decodifica um arquivo de áudio (mp3, m4a, ogg, wav: o que o Android abrir) e acha as batidas.
 * A detecção é simples: energia em três faixas de frequência, aumento súbito de energia = batida.
 * Funciona bem em músicas com percussão marcada; em músicas suaves os blocos podem ficar irregulares.
 */
object SongLoader {
    private const val MAX_SECONDS = 8 * 60

    fun load(file: File, onProgress: (String) -> Unit = {}): SongData {
        onProgress("Decodificando…")
        val ex = MediaExtractor()
        ex.setDataSource(file.absolutePath)
        var track = -1
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if ((f.getString(MediaFormat.KEY_MIME) ?: "").startsWith("audio/")) { track = i; break }
        }
        if (track < 0) { ex.release(); throw IllegalStateException("O arquivo não tem áudio.") }
        ex.selectTrack(track)
        val fmt = ex.getTrackFormat(track)
        val dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        dec.configure(fmt, null, null, 0)
        dec.start()

        var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var out = ShortArray(sr * 2 * 60)
        var n = 0
        val info = MediaCodec.BufferInfo()
        var inDone = false; var outDone = false
        try {
            while (!outDone) {
                if (!inDone) {
                    val ii = dec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = dec.getInputBuffer(ii)!!
                        val sz = ex.readSampleData(buf, 0)
                        if (sz < 0) { dec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { dec.queueInputBuffer(ii, 0, sz, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val oi = dec.dequeueOutputBuffer(info, 10_000)
                when {
                    oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val nf = dec.outputFormat
                        sr = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    oi >= 0 -> {
                        val ob = dec.getOutputBuffer(oi)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val sb = ob.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                        val cnt = sb.remaining()
                        // reduz para no máximo 2 canais (mantém os dois primeiros)
                        val outCh = if (ch >= 2) 2 else 1
                        val frames = cnt / ch
                        if (n + frames * outCh > out.size) {
                            if (n / outCh / sr.toFloat() > MAX_SECONDS) { outDone = true }
                            else out = out.copyOf(max(out.size * 2, n + frames * outCh))
                        }
                        if (!outDone) {
                            val tmp = ShortArray(cnt); sb.get(tmp)
                            if (ch == outCh) { System.arraycopy(tmp, 0, out, n, cnt); n += cnt }
                            else for (f in 0 until frames) { for (c in 0 until outCh) out[n++] = tmp[f * ch + c] }
                        }
                        dec.releaseOutputBuffer(oi, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true
                    }
                }
            }
        } finally {
            try { dec.stop() } catch (_: Throwable) {}
            dec.release(); ex.release()
        }
        val outCh = if (ch >= 2) 2 else 1
        val pcm = out.copyOf(n)
        if (n < sr) throw IllegalStateException("Áudio muito curto ou ilegível.")
        onProgress("Procurando as batidas…")
        val (times, strength) = detect(pcm, sr, outCh)
        return SongData(file.nameWithoutExtension, pcm, sr, outCh, times, strength)
    }

    private fun detect(pcm: ShortArray, sr: Int, ch: Int): Pair<FloatArray, FloatArray> {
        val hop = 512
        val frames = pcm.size / ch / hop
        if (frames < 16) return Pair(FloatArray(0), FloatArray(0))
        val aLow = exp(-2.0 * PI * 150.0 / sr).toFloat()
        val aMid = exp(-2.0 * PI * 3000.0 / sr).toFloat()
        var lp1 = 0f; var lp2 = 0f
        val env = Array(3) { FloatArray(frames) }
        for (t in 0 until frames) {
            var el = 0f; var em = 0f; var eh = 0f
            for (i in 0 until hop) {
                val k = (t * hop + i) * ch
                var x = pcm[k] / 32768f
                if (ch == 2) x = (x + pcm[k + 1] / 32768f) * 0.5f
                lp1 = (1f - aLow) * x + aLow * lp1
                lp2 = (1f - aMid) * x + aMid * lp2
                val low = lp1; val mid = lp2 - lp1; val high = x - lp2
                el += low * low; em += mid * mid; eh += high * high
            }
            env[0][t] = sqrt(el / hop); env[1][t] = sqrt(em / hop); env[2][t] = sqrt(eh / hop)
        }
        val weights = floatArrayOf(1.0f, 0.7f, 0.5f)
        val onset = FloatArray(frames)
        for (b in 0..2) {
            val flux = FloatArray(frames)
            for (t in 4 until frames) {
                val m = (env[b][t - 1] + env[b][t - 2] + env[b][t - 3] + env[b][t - 4]) / 4f
                flux[t] = max(0f, env[b][t] - m)
            }
            // normaliza pela faixa "alta" (percentil 95), para as 3 faixas pesarem de forma parecida
            val sorted = flux.copyOf(); sorted.sort()
            val ref = max(sorted[(frames * 0.95f).toInt().coerceIn(0, frames - 1)], 1e-6f)
            for (t in 0 until frames) onset[t] += weights[b] * (flux[t] / ref).coerceAtMost(3f)
        }
        // escolhe os picos: acima da média local e máximos numa janela curta
        val win = (sr / hop.toFloat()).toInt().coerceAtLeast(8)        // ~1 s
        val times = ArrayList<Float>(); val strengths = ArrayList<Float>()
        var maxV = 1e-6f
        for (v in onset) if (v > maxV) maxV = v
        for (t in 3 until frames - 3) {
            val v = onset[t]
            if (v < onset[t - 1] || v < onset[t + 1] || v < onset[t - 2] || v < onset[t + 2] || v <= onset[t - 3] || v < onset[t + 3]) continue
            var s = 0f; var c = 0
            for (u in max(0, t - win)..minOf(frames - 1, t + win)) { s += onset[u]; c++ }
            val mean = s / c
            if (v > mean * 1.4f + 0.25f) { times += t * hop / sr.toFloat(); strengths += (v / maxV).coerceIn(0f, 1f) }
        }
        return Pair(times.toFloatArray(), strengths.toFloatArray())
    }
}

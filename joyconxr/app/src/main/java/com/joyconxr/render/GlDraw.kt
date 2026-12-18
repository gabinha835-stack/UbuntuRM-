package com.joyconxr.render

import android.opengl.GLES20
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/** Desenho mínimo em OpenGL ES 2.0: caixas com sombreamento simples e linhas. */
class GlDraw {
    private var program = 0
    private var aPos = 0
    private var aNormal = 0
    private var uMvp = 0
    private var uModel = 0
    private var uColor = 0
    private var uLit = 0

    private lateinit var cube: FloatBuffer
    private var lineBuf: FloatBuffer = allocFloats(4096)

    private val mvp = FloatArray(16)
    private val scaled = FloatArray(16)

    fun init() {
        val vs = """
            attribute vec3 aPos;
            attribute vec3 aNormal;
            uniform mat4 uMvp;
            uniform mat4 uModel;
            uniform vec4 uColor;
            uniform float uLit;
            varying vec4 vColor;
            void main() {
                gl_Position = uMvp * vec4(aPos, 1.0);
                vec3 n = normalize((uModel * vec4(aNormal, 0.0)).xyz);
                float d = max(dot(n, normalize(vec3(0.3, 0.8, 0.5))), 0.0);
                float shade = mix(1.0, 0.45 + 0.55 * d, uLit);
                vColor = vec4(uColor.rgb * shade, uColor.a);
            }
        """.trimIndent()
        val fs = """
            precision mediump float;
            varying vec4 vColor;
            void main() { gl_FragColor = vColor; }
        """.trimIndent()

        program = link(compile(GLES20.GL_VERTEX_SHADER, vs), compile(GLES20.GL_FRAGMENT_SHADER, fs))
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        uMvp = GLES20.glGetUniformLocation(program, "uMvp")
        uModel = GLES20.glGetUniformLocation(program, "uModel")
        uColor = GLES20.glGetUniformLocation(program, "uColor")
        uLit = GLES20.glGetUniformLocation(program, "uLit")

        cube = buildCube()
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }

    /** [model] sem escala; a escala (sx, sy, sz) é aplicada aqui. */
    fun box(vp: FloatArray, model: FloatArray, sx: Float, sy: Float, sz: Float,
            r: Float, g: Float, b: Float, a: Float = 1f) {
        Matrix.scaleM(scaled, 0, model, 0, sx, sy, sz)
        Matrix.multiplyMM(mvp, 0, vp, 0, scaled, 0)
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniform4f(uColor, r, g, b, a)
        GLES20.glUniform1f(uLit, 1f)

        cube.position(0)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, cube)
        cube.position(3)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, cube)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNormal)
    }

    /** [pts]: pares de pontos xyz (cada linha = 6 floats), [count] = nº de floats usados. */
    fun lines(vp: FloatArray, model: FloatArray, pts: FloatArray, count: Int,
              r: Float, g: Float, b: Float, a: Float = 1f, width: Float = 2f) {
        if (count > lineBuf.capacity()) lineBuf = allocFloats(count)
        lineBuf.clear()
        lineBuf.put(pts, 0, count)
        lineBuf.position(0)

        Matrix.multiplyMM(mvp, 0, vp, 0, model, 0)
        GLES20.glUseProgram(program)
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0)
        GLES20.glUniform4f(uColor, r, g, b, a)
        GLES20.glUniform1f(uLit, 0f)
        GLES20.glLineWidth(width)

        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 12, lineBuf)
        GLES20.glDisableVertexAttribArray(aNormal)
        GLES20.glVertexAttrib3f(aNormal, 0f, 0f, 0f)
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, count / 3)
        GLES20.glDisableVertexAttribArray(aPos)
    }

    private fun buildCube(): FloatBuffer {
        // (normal, u, v) por face
        val faces = arrayOf(
            floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
            floatArrayOf(-1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f),
            floatArrayOf(0f, 1f, 0f, 0f, 0f, 1f, 1f, 0f, 0f),
            floatArrayOf(0f, -1f, 0f, 0f, 0f, 1f, 1f, 0f, 0f),
            floatArrayOf(0f, 0f, 1f, 1f, 0f, 0f, 0f, 1f, 0f),
            floatArrayOf(0f, 0f, -1f, 1f, 0f, 0f, 0f, 1f, 0f)
        )
        val corners = arrayOf(
            floatArrayOf(-1f, -1f), floatArrayOf(1f, -1f), floatArrayOf(1f, 1f),
            floatArrayOf(-1f, -1f), floatArrayOf(1f, 1f), floatArrayOf(-1f, 1f)
        )
        val data = FloatArray(6 * 6 * 6)
        var i = 0
        for (f in faces) {
            for (c in corners) {
                for (k in 0 until 3) data[i++] = (f[k] + c[0] * f[3 + k] + c[1] * f[6 + k]) * 0.5f
                for (k in 0 until 3) data[i++] = f[k]
            }
        }
        return allocFloats(data.size).apply { put(data); position(0) }
    }

    private fun allocFloats(n: Int): FloatBuffer =
        ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { "Shader: " + GLES20.glGetShaderInfoLog(s) }
        return s
    }

    private fun link(vs: Int, fs: Int): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, vs)
        GLES20.glAttachShader(p, fs)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Link: " + GLES20.glGetProgramInfoLog(p) }
        return p
    }
}

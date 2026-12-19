package com.joyconxr.tracking

import android.content.SharedPreferences
import com.joyconxr.sensors.AxisCalibration
import com.joyconxr.vision.HsvRange

enum class CalStep(val title: String) {
    CONNECT("1/8 Conectar Joy-Cons"),
    COLORS("2/8 Identificar cores"),
    CAMERA("3/8 Calibrar câmera"),
    SENSORS("4/8 Calibrar sensores"),
    ORIGIN("5/8 Posição inicial"),
    TEST_3DOF("6/8 Testar 3DoF"),
    TEST_6DOF("7/8 Testar 6DoF"),
    CONFIRM("8/8 Confirmar")
}

/**
 * Assistente de calibração em 8 passos. Os passos só avançam quando a condição real
 * foi observada (nada é marcado como feito por padrão), exceto os que dependem de IMU
 * quando não há fonte de IMU configurada: nesse caso são pulados e a UI avisa.
 */
class CalibrationManager(private val prefs: SharedPreferences) {

    var step: CalStep = CalStep.CONNECT
        private set
    var done = false
        private set

    var leftRange: HsvRange = DEFAULT_LEFT
    var rightRange: HsvRange = DEFAULT_RIGHT
    var markerDiameterM: Float = 0.10f

    var imuAvailable = false
    var leftConnected = false
    var rightConnected = false

    /** índice 0 = esquerdo, 1 = direito */
    val colorCaptured = booleanArrayOf(false, false)

    /** Índice do preset em JoyConColors escolhido por lado, ou -1 (cor capturada pela câmera / padrão). */
    val presetIdx = intArrayOf(-1, -1)

    /** Cor (ARGB) para pintar o controle virtual; 0 = usar a cor padrão do lado. */
    val bodyArgb = intArrayOf(0, 0)
    var gyroDone = false

    /** Eixos medidos por lado (0 = esq, 1 = dir); null = ainda não calibrado. */
    val axisCal = arrayOfNulls<AxisCalibration>(2)
    val axesDone: Boolean get() = axisCal[0] != null && axisCal[1] != null
    var originSet = false
    var rotationOk = false
    var visualOk = false

    init { load() }

    fun canAdvance(): Boolean = when (step) {
        CalStep.CONNECT -> !imuAvailable || (leftConnected && rightConnected)
        CalStep.COLORS -> colorCaptured[0] && colorCaptured[1]
        CalStep.CAMERA -> true
        CalStep.SENSORS -> !imuAvailable || (gyroDone && axesDone)
        CalStep.ORIGIN -> originSet
        CalStep.TEST_3DOF -> !imuAvailable || rotationOk
        CalStep.TEST_6DOF -> visualOk
        CalStep.CONFIRM -> true
    }

    fun next(): Boolean {
        if (!canAdvance()) return false
        if (step == CalStep.CONFIRM) { done = true; return true }
        step = CalStep.values()[step.ordinal + 1]
        if (step == CalStep.TEST_3DOF) rotationOk = false
        if (step == CalStep.TEST_6DOF) visualOk = false
        return true
    }

    fun back() {
        if (step.ordinal > 0) step = CalStep.values()[step.ordinal - 1]
        done = false
    }

    fun restart() { step = CalStep.CONNECT; done = false }

    fun instruction(): String = when (step) {
        CalStep.CONNECT ->
            if (!imuAvailable) "Sem fonte de IMU (Fonte: NENHUMA): sem orientação dos controles. Pode avançar; só color tracking funcionará."
            else "Ligue os dois Joy-Cons e aguarde ESQ e DIR ficarem conectados."
        CalStep.COLORS ->
            "Mire a mira central da câmera no Joy-Con (ou marcador) e toque em COR ESQ / COR DIR. Falta: " +
                listOfNotNull(if (!colorCaptured[0]) "ESQ" else null, if (!colorCaptured[1]) "DIR" else null).joinToString(", ").ifEmpty { "nada" }
        CalStep.CAMERA ->
            "Campo de visão lido do sensor. Meça o diâmetro do marcador e ajuste com MARC -/+ (atual %.0f mm). Joy-Con sem esfera dá Z impreciso.".format(markerDiameterM * 1000f)
        CalStep.SENSORS ->
            if (!imuAvailable) "Sem IMU: nada a calibrar."
            else "1) Controles PARADOS na mesa: toque GYRO (1,5 s) " + (if (gyroDone) "[ok]" else "[falta]") +
                ". 2) EIXOS em duas poses: plano com botões para cima, depois ponta dos gatilhos levantada " +
                (if (axesDone) "[ok]" else "[falta]")
        CalStep.ORIGIN ->
            "Olhe para a frente com os Joy-Cons apontados para a frente e toque em CENTRO."
        CalStep.TEST_3DOF ->
            if (!imuAvailable) "Sem IMU: teste pulado." else "Gire os dois Joy-Cons mais de 45° (vire o pulso) para validar a orientação."
        CalStep.TEST_6DOF ->
            "Mostre os dois controles à câmera. Precisa ver posição VISUAL nos dois (modo AUTO, 6DoF ou HÍBRIDO)."
        CalStep.CONFIRM ->
            "Confira os controles virtuais seguindo seus movimentos. Toque em ▶ para concluir."
    }

    fun markColor(index: Int, range: HsvRange, preset: Int = -1, argb: Int = 0) {
        if (index == 0) leftRange = range else rightRange = range
        colorCaptured[index] = true
        presetIdx[index] = preset
        bodyArgb[index] = argb
        save()
    }

    fun setAxis(index: Int, cal: AxisCalibration) {
        axisCal[index] = cal
        save()
    }

    fun adjustMarker(deltaMm: Int) {
        markerDiameterM = (markerDiameterM + deltaMm / 1000f).coerceIn(0.01f, 0.30f)
        save()
    }

    fun save() {
        prefs.edit()
            .putString("rangeL", encode(leftRange))
            .putString("rangeR", encode(rightRange))
            .putBoolean("capL", colorCaptured[0])
            .putBoolean("capR", colorCaptured[1])
            .putInt("presetL", presetIdx[0])
            .putInt("presetR", presetIdx[1])
            .putInt("bodyL", bodyArgb[0])
            .putInt("bodyR", bodyArgb[1])
            .putFloat("markerM", markerDiameterM)
            .putString("axisL", axisCal[0]?.encode())
            .putString("axisR", axisCal[1]?.encode())
            .apply()
    }

    private fun load() {
        prefs.getString("rangeL", null)?.let { decode(it)?.let { r -> leftRange = r } }
        prefs.getString("rangeR", null)?.let { decode(it)?.let { r -> rightRange = r } }
        colorCaptured[0] = prefs.getBoolean("capL", false)
        colorCaptured[1] = prefs.getBoolean("capR", false)
        presetIdx[0] = prefs.getInt("presetL", -1)
        presetIdx[1] = prefs.getInt("presetR", -1)
        bodyArgb[0] = prefs.getInt("bodyL", 0)
        bodyArgb[1] = prefs.getInt("bodyR", 0)
        markerDiameterM = prefs.getFloat("markerM", 0.10f)
        axisCal[0] = AxisCalibration.decode(prefs.getString("axisL", null))
        axisCal[1] = AxisCalibration.decode(prefs.getString("axisR", null))
    }

    private fun encode(r: HsvRange) = "${r.hMin},${r.hMax},${r.sMin},${r.sMax},${r.vMin},${r.vMax}"

    private fun decode(s: String): HsvRange? {
        val p = s.split(',').mapNotNull { it.toIntOrNull() }
        return if (p.size == 6) HsvRange(p[0], p[1], p[2], p[3], p[4], p[5]) else null
    }

    companion object {
        // Azul e vermelho neon dos Joy-Cons de fábrica (ponto de partida; calibre mesmo assim)
        val DEFAULT_LEFT = HsvRange.around(100, 200, 200)
        val DEFAULT_RIGHT = HsvRange.around(0, 200, 200)
    }
}

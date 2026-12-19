package com.joyconxr.input

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import com.joyconxr.bluetooth.JoyConButtons

/**
 * Função oculta: qualquer gamepad reconhecido pelo Android (PS4, Xbox, Joy-Con pareado
 * como gamepad, genéricos) conta como DOIS controles. A metade esquerda do gamepad
 * alimenta o Joy-Con virtual esquerdo e a metade direita alimenta o direito.
 * Um Joy-Con avulso (só uma metade física) é espelhado nos dois lados.
 *
 * Só entrada de botões e analógicos: não inventa orientação nem posição.
 */
class GamepadInput(context: Context) : InputManager.InputDeviceListener {
    private val im = context.getSystemService(Context.INPUT_SERVICE) as InputManager

    @Volatile var connected = false
        private set
    @Volatile var mirrored = false
        private set

    // estado por lado (acessado do thread de UI e do GL)
    @Volatile private var maskL = 0
    @Volatile private var maskR = 0
    @Volatile private var stickL = Pair(0f, 0f)
    @Volatile private var stickR = Pair(0f, 0f)

    fun start() {
        im.registerInputDeviceListener(this, null)
        refresh()
    }

    fun stop() {
        im.unregisterInputDeviceListener(this)
    }

    fun buttonsLeft() = JoyConButtons(maskL or if (mirrored) maskR else 0)
    fun buttonsRight() = JoyConButtons(maskR or if (mirrored) maskL else 0)
    fun stickLeft() = if (mirrored && stickL == Pair(0f, 0f)) stickR else stickL
    fun stickRight() = if (mirrored && stickR == Pair(0f, 0f)) stickL else stickR

    private fun isPad(d: InputDevice?): Boolean {
        if (d == null || d.isVirtual) return false
        val s = d.sources
        return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun refresh() {
        var any = false
        var single = false
        for (id in im.inputDeviceIds) {
            val d = im.getInputDevice(id) ?: continue
            if (!isPad(d)) continue
            any = true
            if (d.name.contains("Joy-Con", ignoreCase = true) && !d.name.contains("(L/R)", ignoreCase = true)) single = true
        }
        connected = any
        mirrored = any && single
        if (!any) { maskL = 0; maskR = 0; stickL = Pair(0f, 0f); stickR = Pair(0f, 0f) }
    }

    override fun onInputDeviceAdded(id: Int) = refresh()
    override fun onInputDeviceRemoved(id: Int) = refresh()
    override fun onInputDeviceChanged(id: Int) = refresh()

    /** Retorna true se o evento foi consumido. */
    fun onKey(e: KeyEvent): Boolean {
        if (!isPad(e.device)) return false
        if (!connected) refresh()
        val down = e.action == KeyEvent.ACTION_DOWN
        val (side, bit) = map(e.keyCode) ?: return false
        if (side == 0) maskL = if (down) maskL or bit else maskL and bit.inv()
        else maskR = if (down) maskR or bit else maskR and bit.inv()
        return true
    }

    fun onMotion(e: MotionEvent): Boolean {
        if (!isPad(e.device) || e.action != MotionEvent.ACTION_MOVE) return false
        if (!connected) refresh()
        fun ax(a: Int) = dz(e.getAxisValue(a))
        // Y do Android cresce para baixo; Joy-Con: para cima é positivo
        stickL = Pair(ax(MotionEvent.AXIS_X), -ax(MotionEvent.AXIS_Y))
        val rx = if (ax(MotionEvent.AXIS_Z) != 0f || ax(MotionEvent.AXIS_RZ) != 0f) ax(MotionEvent.AXIS_Z) else ax(MotionEvent.AXIS_RX)
        val ry = if (ax(MotionEvent.AXIS_Z) != 0f || ax(MotionEvent.AXIS_RZ) != 0f) ax(MotionEvent.AXIS_RZ) else ax(MotionEvent.AXIS_RY)
        stickR = Pair(rx, -ry)
        // gatilhos analógicos (PS4/Xbox muitas vezes só mandam eixo)
        val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)) > 0.5f
        val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)) > 0.5f
        maskL = if (lt) maskL or TRIG_L else maskL and TRIG_L.inv()
        maskR = if (rt) maskR or TRIG_R else maskR and TRIG_R.inv()
        // direcional como eixo hat
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val dm = JoyConButtons.LEFT or JoyConButtons.RIGHT or JoyConButtons.UP or JoyConButtons.DOWN
        var d = 0
        if (hx < -0.5f) d = d or JoyConButtons.LEFT
        if (hx > 0.5f) d = d or JoyConButtons.RIGHT
        if (hy < -0.5f) d = d or JoyConButtons.UP
        if (hy > 0.5f) d = d or JoyConButtons.DOWN
        maskL = (maskL and dm.inv()) or d
        return true
    }

    private fun dz(v: Float) = if (kotlin.math.abs(v) < 0.15f) 0f else v

    /** (lado 0=esq 1=dir, bit do Joy-Con). Face: A/B/X/Y do Android são posicionais do Xbox. */
    private fun map(k: Int): Pair<Int, Int>? = when (k) {
        KeyEvent.KEYCODE_BUTTON_A -> 1 to JoyConButtons.B
        KeyEvent.KEYCODE_BUTTON_B -> 1 to JoyConButtons.A
        KeyEvent.KEYCODE_BUTTON_X -> 1 to JoyConButtons.Y
        KeyEvent.KEYCODE_BUTTON_Y -> 1 to JoyConButtons.X
        KeyEvent.KEYCODE_BUTTON_R1 -> 1 to JoyConButtons.R
        KeyEvent.KEYCODE_BUTTON_R2 -> 1 to JoyConButtons.ZR
        KeyEvent.KEYCODE_BUTTON_THUMBR -> 1 to JoyConButtons.R_STICK
        KeyEvent.KEYCODE_BUTTON_START -> 1 to JoyConButtons.PLUS
        KeyEvent.KEYCODE_BUTTON_L1 -> 0 to JoyConButtons.L
        KeyEvent.KEYCODE_BUTTON_L2 -> 0 to JoyConButtons.ZL
        KeyEvent.KEYCODE_BUTTON_THUMBL -> 0 to JoyConButtons.L_STICK
        KeyEvent.KEYCODE_BUTTON_SELECT -> 0 to JoyConButtons.MINUS
        KeyEvent.KEYCODE_DPAD_UP -> 0 to JoyConButtons.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> 0 to JoyConButtons.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> 0 to JoyConButtons.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> 0 to JoyConButtons.RIGHT
        else -> null
    }

    private companion object {
        const val TRIG_L = JoyConButtons.ZL
        const val TRIG_R = JoyConButtons.ZR
    }
}

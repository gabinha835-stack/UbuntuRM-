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

    /** Estado de cada aparelho. [route]: 0 só esquerdo, 1 só direito, 2 dividido (gamepad comum), 3 espelhado (Joy-Con avulso). */
    private class Dev(val id: Int, val name: String, val route: Int) {
        @Volatile var maskL = 0
        @Volatile var maskR = 0
        @Volatile var stickL = Pair(0f, 0f)
        @Volatile var stickR = Pair(0f, 0f)
    }

    private val devs = java.util.concurrent.ConcurrentHashMap<Int, Dev>()

    @Volatile var connected = false
        private set
    @Volatile var leftPresent = false
        private set
    @Volatile var rightPresent = false
        private set
    @Volatile var summary = "nenhum"
        private set

    fun start() {
        im.registerInputDeviceListener(this, null)
        refresh()
    }

    fun stop() {
        im.unregisterInputDeviceListener(this)
    }

    fun buttonsLeft() = JoyConButtons(devs.values.fold(0) { acc, d -> acc or d.maskL })
    fun buttonsRight() = JoyConButtons(devs.values.fold(0) { acc, d -> acc or d.maskR })
    fun stickLeft(): Pair<Float, Float> = devs.values.map { it.stickL }.firstOrNull { it != Pair(0f, 0f) } ?: Pair(0f, 0f)
    fun stickRight(): Pair<Float, Float> = devs.values.map { it.stickR }.firstOrNull { it != Pair(0f, 0f) } ?: Pair(0f, 0f)

    /** Último evento recebido e o que foi feito com ele (aparece no HUD para diagnóstico). */
    @Volatile var lastEvent = "nenhum botão recebido ainda"
        private set

    private val nameHints = listOf("controller", "gamepad", "joy", "pad", "nintendo", "xbox", "playstation",
        "dualshock", "dualsense", "8bitdo", "wireless")

    private fun isPad(d: InputDevice?): Boolean {
        if (d == null || d.isVirtual) return false
        if (isJoyCon(d.name)) return true
        val nm = d.name.lowercase()
        if (nameHints.any { nm.contains(it) } && d.id > 0) return true
        val s = d.sources
        return (s and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (s and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun isJoyCon(n: String) = n.contains("Joy-Con", ignoreCase = true) || n.contains("JoyCon", ignoreCase = true)

    private fun sideOfName(n: String): Int = when {
        n.contains("(L)") || n.contains("Joy-Con L", ignoreCase = true) || n.contains("Left", ignoreCase = true) -> 0
        n.contains("(R)") || n.contains("Joy-Con R", ignoreCase = true) || n.contains("Right", ignoreCase = true) -> 1
        else -> -1
    }

    /** Reconstrói a lista a partir do Android (cada Joy-Con pareado vira um aparelho próprio). */
    private fun refresh() {
        val seen = HashSet<Int>()
        val names = ArrayList<String>()
        var l = false
        var r = false
        // Joy-Cons sem (L)/(R) no nome: se vierem dois, o primeiro é o esquerdo e o segundo o direito
        val unsided = im.inputDeviceIds.sorted().mapNotNull { im.getInputDevice(it) }
            .filter { isPad(it) && isJoyCon(it.name) && sideOfName(it.name) < 0 }.map { it.id }
        for (id in im.inputDeviceIds) {
            val d = im.getInputDevice(id) ?: continue
            if (!isPad(d)) continue
            seen += id
            val side = if (isJoyCon(d.name)) {
                val n = sideOfName(d.name)
                if (n >= 0) n else if (unsided.size >= 2) unsided.indexOf(id).coerceAtMost(1) else -1
            } else -1
            val route = when {
                isJoyCon(d.name) && side == 0 -> 0
                isJoyCon(d.name) && side == 1 -> 1
                isJoyCon(d.name) -> 3
                else -> 2
            }
            val old = devs[id]
            if (old == null || old.route != route) devs[id] = Dev(id, d.name, route)
            names += d.name
            if (route == 0 || route >= 2) l = true
            if (route == 1 || route >= 2) r = true
        }
        devs.keys.retainAll(seen)
        connected = seen.isNotEmpty()
        leftPresent = l
        rightPresent = r
        summary = if (names.isEmpty()) "nenhum" else names.joinToString(", ")
    }

    override fun onInputDeviceAdded(id: Int) = refresh()
    override fun onInputDeviceRemoved(id: Int) = refresh()
    override fun onInputDeviceChanged(id: Int) = refresh()

    private fun dev(e: InputDevice?): Dev? {
        if (!isPad(e)) return null
        var d = devs[e!!.id]
        if (d == null) { refresh(); d = devs[e.id] }
        return d
    }

    /** Controle que o Android não marcou como gamepad mas mandou botão de gamepad: aceita mesmo assim. */
    private fun forceDev(e: InputDevice): Dev {
        val route = if (isJoyCon(e.name)) when (sideOfName(e.name)) { 0 -> 0; 1 -> 1; else -> 3 } else 2
        return devs.getOrPut(e.id) { Dev(e.id, e.name, route) }.also {
            connected = true
            if (it.route == 0 || it.route >= 2) leftPresent = true
            if (it.route == 1 || it.route >= 2) rightPresent = true
        }
    }

    /** Retorna true se o evento foi consumido. */
    fun onKey(e: KeyEvent): Boolean {
        val code = KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_")
        val devName = e.device?.name ?: "?"
        val dv = dev(e.device) ?: if (KeyEvent.isGamepadButton(e.keyCode) && e.device != null) forceDev(e.device) else null
        if (dv == null) { lastEvent = "$devName: $code ignorado (não é controle)"; return false }
        val d = dv
        val down = e.action == KeyEvent.ACTION_DOWN
        val m = map(e.keyCode)
        if (m == null) { lastEvent = "$devName: $code sem mapeamento"; return false }
        lastEvent = "$devName: $code ${if (down) "↓" else "↑"}"
        val (mapSide, bit) = m
        // Joy-Con de um lado só: tudo que ele manda vale para o lado dele
        val sides = when (d.route) {
            0 -> intArrayOf(0)
            1 -> intArrayOf(1)
            3 -> intArrayOf(0, 1)
            else -> intArrayOf(mapSide)
        }
        for (sd in sides) {
            if (sd == 0) d.maskL = if (down) d.maskL or bit else d.maskL and bit.inv()
            else d.maskR = if (down) d.maskR or bit else d.maskR and bit.inv()
        }
        return true
    }

    fun onMotion(e: MotionEvent): Boolean {
        val d = dev(e.device) ?: return false
        if (e.action != MotionEvent.ACTION_MOVE) return false
        fun ax(a: Int) = dz(e.getAxisValue(a))
        // Y do Android cresce para baixo; Joy-Con: para cima é positivo
        val main = Pair(ax(MotionEvent.AXIS_X), -ax(MotionEvent.AXIS_Y))
        val altZ = ax(MotionEvent.AXIS_Z) != 0f || ax(MotionEvent.AXIS_RZ) != 0f
        val sec = Pair(
            if (altZ) ax(MotionEvent.AXIS_Z) else ax(MotionEvent.AXIS_RX),
            -(if (altZ) ax(MotionEvent.AXIS_RZ) else ax(MotionEvent.AXIS_RY))
        )
        when (d.route) {
            0 -> d.stickL = main
            1 -> d.stickR = main
            3 -> { d.stickL = main; d.stickR = main }
            else -> { d.stickL = main; d.stickR = sec }
        }
        // gatilhos analógicos (PS4/Xbox muitas vezes só mandam eixo)
        val lt = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE)) > 0.5f
        val rt = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS)) > 0.5f
        if (lt || rt || e.getAxisValue(MotionEvent.AXIS_LTRIGGER) != 0f || e.getAxisValue(MotionEvent.AXIS_RTRIGGER) != 0f) {
            lastEvent = "${e.device?.name}: gatilho analógico L=${"%.1f".format(e.getAxisValue(MotionEvent.AXIS_LTRIGGER))} R=${"%.1f".format(e.getAxisValue(MotionEvent.AXIS_RTRIGGER))}"
        }
        val zl = JoyConButtons.ZL; val zr = JoyConButtons.ZR
        when (d.route) {
            2 -> {
                d.maskL = if (lt) d.maskL or zl else d.maskL and zl.inv()
                d.maskR = if (rt) d.maskR or zr else d.maskR and zr.inv()
            }
            0 -> if (lt || rt) d.maskL = d.maskL or zl else d.maskL = d.maskL and zl.inv()
            1 -> if (lt || rt) d.maskR = d.maskR or zr else d.maskR = d.maskR and zr.inv()
            else -> {
                val any = lt || rt
                d.maskL = if (any) d.maskL or zl else d.maskL and zl.inv()
                d.maskR = if (any) d.maskR or zr else d.maskR and zr.inv()
            }
        }
        // direcional como eixo hat
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val dm = JoyConButtons.LEFT or JoyConButtons.RIGHT or JoyConButtons.UP or JoyConButtons.DOWN
        var dir = 0
        if (hx < -0.5f) dir = dir or JoyConButtons.LEFT
        if (hx > 0.5f) dir = dir or JoyConButtons.RIGHT
        if (hy < -0.5f) dir = dir or JoyConButtons.UP
        if (hy > 0.5f) dir = dir or JoyConButtons.DOWN
        if (d.route != 1) d.maskL = (d.maskL and dm.inv()) or dir
        else d.maskR = (d.maskR and dm.inv()) or dir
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
        KeyEvent.KEYCODE_BUTTON_C -> 1 to JoyConButtons.A
        KeyEvent.KEYCODE_BUTTON_Z -> 1 to JoyConButtons.X
        KeyEvent.KEYCODE_BUTTON_MODE -> 1 to JoyConButtons.PLUS
        KeyEvent.KEYCODE_BUTTON_1 -> 1 to JoyConButtons.A
        KeyEvent.KEYCODE_BUTTON_2 -> 1 to JoyConButtons.B
        KeyEvent.KEYCODE_BUTTON_3 -> 1 to JoyConButtons.X
        KeyEvent.KEYCODE_BUTTON_4 -> 1 to JoyConButtons.Y
        KeyEvent.KEYCODE_BUTTON_5 -> 0 to JoyConButtons.L
        KeyEvent.KEYCODE_BUTTON_6 -> 1 to JoyConButtons.R
        KeyEvent.KEYCODE_BUTTON_7 -> 0 to JoyConButtons.ZL
        KeyEvent.KEYCODE_BUTTON_8 -> 1 to JoyConButtons.ZR
        KeyEvent.KEYCODE_DPAD_UP -> 0 to JoyConButtons.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> 0 to JoyConButtons.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> 0 to JoyConButtons.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> 0 to JoyConButtons.RIGHT
        else -> null
    }

}

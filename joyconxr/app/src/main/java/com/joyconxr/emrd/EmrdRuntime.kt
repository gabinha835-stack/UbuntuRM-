package com.joyconxr.emrd

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.opengl.Matrix
import com.joyconxr.dock.PanelSurface
import com.joyconxr.render.GlDraw
import org.luaj.vm2.Globals
import org.luaj.vm2.LoadState
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.BaseLib
import org.luaj.vm2.lib.Bit32Lib
import org.luaj.vm2.lib.jse.JseMathLib
import org.luaj.vm2.lib.ResourceFinder
import org.luaj.vm2.lib.StringLib
import org.luaj.vm2.lib.TableLib
import org.luaj.vm2.lib.VarArgFunction
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Objeto 3D do jogo (coordenadas do EMR: Unity, Y para cima, +Z para a frente). */
class EObj(val id: Int, val shape: String, var name: String) {
    @Volatile var x = 0f; @Volatile var y = 0f; @Volatile var z = 0f
    @Volatile var rx = 0f; @Volatile var ry = 0f; @Volatile var rz = 0f
    @Volatile var sx = 1f; @Volatile var sy = 1f; @Volatile var sz = 1f
    @Volatile var r = 1f; @Volatile var g = 1f; @Volatile var b = 1f; @Volatile var a = 1f
    @Volatile var parent = 0
    @Volatile var head = false
    @Volatile var hx = 0f; @Volatile var hy = 0f; @Volatile var hz = 0f
}

class EUi(val id: Int) {
    @Volatile var text = ""
    @Volatile var x = 0f; @Volatile var y = 0f; @Volatile var w = 300f; @Volatile var h = 50f
    @Volatile var color = Color.WHITE
    @Volatile var active = true
}

/** Dados dos controles/cabeça já no espaço do EMR; escritos pelo renderer a cada quadro. */
class EmrdInput {
    @Volatile var headPos = FloatArray(3); @Volatile var headQuat = floatArrayOf(0f, 0f, 0f, 1f)
    @Volatile var lPos = FloatArray(3); @Volatile var lQuat = floatArrayOf(0f, 0f, 0f, 1f)
    @Volatile var rPos = FloatArray(3); @Volatile var rQuat = floatArrayOf(0f, 0f, 0f, 1f)
    @Volatile var lOk = false; @Volatile var rOk = false
    @Volatile var lGrab = false; @Volatile var rGrab = false
}

/**
 * Executa um jogo .emrd: Lua isolado (sem io/os/rede/arquivos), na própria thread, com a parte da API EMRAPI
 * que o Dayly consegue cumprir. O que não existe aqui é registrado em [unsupported] e mostrado no app.
 */
class EmrdRuntime(private val ctx: Context, val man: EmrdManifest, private val dir: File) {
    val input = EmrdInput()
    val objects = ConcurrentHashMap<Int, EObj>()
    val ui = CopyOnWriteArrayList<EUi>()
    val logs = ArrayDeque<String>()
    val unsupported = LinkedHashSet<String>()
    @Volatile var state = "parado"; private set
    @Volatile var error: String? = null; private set
    @Volatile var hideBackground = false; private set
    @Volatile private var running = false
    @Volatile private var callStart = 0L
    private var nextId = 1
    private var thread: Thread? = null
    private val timers = ArrayList<Timer>()
    private var nextTimer = 1
    private var startNs = 0L
    @Volatile private var lastDt = 0.016f
    private val hud = PanelSurface(1024, 512)
    @Volatile private var hudDirty = true
    private var hudTex = 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rng = java.util.Random()
    private val prefs = ctx.getSharedPreferences("emrd_" + man.id, Context.MODE_PRIVATE)

    private class Timer(val id: Int, var left: Float, val every: Float, val fn: LuaValue, val repeat: Boolean)

    private fun log(s: String) = synchronized(logs) { logs.addLast(s.take(200)); while (logs.size > 40) logs.removeFirst() }
    fun logLines(): List<String> = synchronized(logs) { logs.toList() }
    private fun unsup(n: String) { synchronized(unsupported) { if (unsupported.add(n)) log("Não suportado no Dayly: $n") } }
    fun unsupportedList(): List<String> = synchronized(unsupported) { unsupported.toList() }

    fun start() {
        if (running) return
        running = true; state = "iniciando"; error = null
        val t = Thread({ run() }, "emrd-lua")
        t.isDaemon = true; thread = t; t.start()
        // vigia: uma chamada Lua que passa de 5 s sem voltar é tratada como travada
        Thread({
            while (running) {
                try { Thread.sleep(500) } catch (_: InterruptedException) { return@Thread }
                val s = callStart
                if (s != 0L && System.nanoTime() - s > 5_000_000_000L && running) {
                    running = false; error = "O jogo travou (uma função Lua passou de 5 s sem voltar)."; state = "travou"
                    objects.clear(); ui.clear()
                }
            }
        }, "emrd-watch").apply { isDaemon = true; start() }
    }

    fun stop() { running = false; thread?.interrupt() }

    private fun fail(msg: String) { error = msg; state = "erro"; log("ERRO: $msg"); running = false }

    private fun run() {
        try {
            val g = buildGlobals()
            val entry = File(dir, man.entry)
            if (!entry.exists()) { fail("Script de entrada não encontrado."); return }
            callStart = System.nanoTime()
            g.load(entry.readText(Charsets.UTF_8), man.entry).call()
            callStart = 0L
            callFn(g, "OnStart")
            state = "rodando"
            startNs = System.nanoTime()
            var last = System.nanoTime()
            while (running) {
                val now = System.nanoTime()
                val dt = ((now - last) / 1e9f).coerceIn(0.001f, 0.1f); last = now; lastDt = dt
                tickTimers(dt)
                callFn(g, "OnUpdate", LuaValue.valueOf(dt.toDouble()))
                if (hudDirty) { hudDirty = false; drawHud() }
                val spent = (System.nanoTime() - now) / 1_000_000L
                if (spent < 16) try { Thread.sleep(16 - spent) } catch (_: InterruptedException) {}
            }
            if (state != "travou" && state != "erro") { callFn(g, "OnDestroy"); state = "parado" }
        } catch (e: LuaError) { fail(e.message ?: "erro Lua")
        } catch (e: InterruptedException) { state = "parado"
        } catch (e: Throwable) { fail(e.javaClass.simpleName + ": " + (e.message ?: ""))
        } finally { callStart = 0L; running = false; timers.clear() }
    }

    private fun callFn(g: Globals, name: String, vararg args: LuaValue) {
        val f = g.get(name)
        if (!f.isfunction()) return
        callStart = System.nanoTime()
        try { if (args.isEmpty()) f.call() else f.call(args[0]) } finally { callStart = 0L }
    }

    private fun tickTimers(dt: Float) {
        val it = timers.iterator()
        val due = ArrayList<Timer>()
        while (it.hasNext()) {
            val t = it.next(); t.left -= dt
            if (t.left <= 0f) { due.add(t); if (t.repeat) t.left += t.every else it.remove() }
        }
        for (t in due) { callStart = System.nanoTime(); try { t.fn.call() } finally { callStart = 0L } }
    }

    // ------------------------------------------------------------------ Lua

    private fun buildGlobals(): Globals {
        val g = Globals()
        g.load(BaseLib()); g.load(Bit32Lib()); g.load(TableLib()); g.load(StringLib()); g.load(JseMathLib())
        LoadState.install(g); LuaC.install(g)
        g.finder = ResourceFinder { null }                   // nada de arquivos do aparelho
        for (n in listOf("dofile", "loadfile", "require", "module")) g.set(n, LuaValue.NIL)
        g.set("print", object : VarArgFunction() {
            override fun invoke(a: Varargs): Varargs {
                val sb = StringBuilder(); for (i in 1..a.narg()) { if (i > 1) sb.append('\t'); sb.append(a.arg(i).tojstring()) }
                log(sb.toString()); return LuaValue.NONE
            }
        })
        val cache = HashMap<String, LuaValue>()
        g.set("require", object : VarArgFunction() {          // só carrega .lua de dentro do pacote
            override fun invoke(a: Varargs): Varargs {
                val name = a.checkjstring(1)
                if (!Regex("^[A-Za-z0-9_./-]{1,80}$").matches(name) || name.contains("..")) throw LuaError("require: nome inválido")
                cache[name]?.let { return it }
                val rel = name.replace('.', '/').let { if (it.endsWith("/lua")) it.removeSuffix("/lua") + ".lua" else "$it.lua" }
                val entryDir = File(dir, man.entry).parentFile ?: dir
                val f = listOf(File(entryDir, rel), File(dir, rel)).firstOrNull {
                    it.isFile && it.canonicalPath.startsWith(dir.canonicalPath + File.separator) } ?: throw LuaError("require: módulo \"$name\" não existe no pacote")
                val r = g.load(f.readText(Charsets.UTF_8), rel).call()
                val v = if (r.isnil()) LuaValue.TRUE else r
                cache[name] = v; return v
            }
        })
        val api = LuaTable()
        g.set("EMRAPI", api)
        def(api, "Log") { log(it.optjstring(1, "")); LuaValue.NONE }
        api.set("Scene", scene()); api.set("Input", inputLib()); api.set("UI", uiLib()); api.set("Timer", timerLib())
        api.set("Math", mathLib()); api.set("System", systemLib()); api.set("Storage", storageLib()); api.set("Camera", cameraLib())
        api.set("Audio", stubs("Audio", "Play", "PlayAtPoint", "PlayLoop", "SetVolume", "SetPitch", "Stop"))
        api.set("Hands", stubs("Hands", "SetColor", "SetPointColor", "SetLinkColor", "SetAlpha", "SetVisible", "IsVisible", "Reset"))
        return g
    }

    private fun def(t: LuaTable, name: String, f: (Varargs) -> Varargs) {
        t.set(name, object : VarArgFunction() { override fun invoke(a: Varargs): Varargs = f(a.subargs(2)) })
    }
    private fun n(d: Float): LuaValue = LuaValue.valueOf(d.toDouble())
    private fun stubs(mod: String, vararg names: String): LuaTable {
        val t = LuaTable()
        for (nm in names) def(t, nm) { unsup("$mod:$nm"); LuaValue.NIL }
        return t
    }
    private fun obj(a: Varargs, i: Int): EObj? = objects[a.optint(i, -1)]

    private fun scene(): LuaTable {
        val t = LuaTable()
        fun create(shape: String, name: String): LuaValue {
            if (objects.size >= 2000) throw LuaError("limite de 2000 objetos na cena")
            val o = EObj(nextId++, shape, name); objects[o.id] = o; return LuaValue.valueOf(o.id)
        }
        def(t, "CreatePrimitive") { val s = it.optjstring(1, "cube"); create(if (s in SHAPES) s else "cube", s) }
        def(t, "CreateObject") { create("none", it.optjstring(1, "Object")) }
        def(t, "GetRoot") { LuaValue.valueOf(0) }
        def(t, "SetPosition") { a -> obj(a, 1)?.let { it.x = a.optdouble(2, 0.0).toFloat(); it.y = a.optdouble(3, 0.0).toFloat(); it.z = a.optdouble(4, 0.0).toFloat() }; LuaValue.NONE }
        def(t, "SetRotation") { a -> obj(a, 1)?.let { it.rx = a.optdouble(2, 0.0).toFloat(); it.ry = a.optdouble(3, 0.0).toFloat(); it.rz = a.optdouble(4, 0.0).toFloat() }; LuaValue.NONE }
        def(t, "SetScale") { a -> obj(a, 1)?.let { it.sx = a.optdouble(2, 1.0).toFloat(); it.sy = a.optdouble(3, 1.0).toFloat(); it.sz = a.optdouble(4, 1.0).toFloat() }; LuaValue.NONE }
        def(t, "SetColor") { a -> obj(a, 1)?.let { it.r = a.optdouble(2, 1.0).toFloat(); it.g = a.optdouble(3, 1.0).toFloat(); it.b = a.optdouble(4, 1.0).toFloat(); it.a = a.optdouble(5, 1.0).toFloat() }; LuaValue.NONE }
        def(t, "GetPositionX") { n(obj(it, 1)?.x ?: 0f) }
        def(t, "GetPositionY") { n(obj(it, 1)?.y ?: 0f) }
        def(t, "GetPositionZ") { n(obj(it, 1)?.z ?: 0f) }
        def(t, "SetParent") { a -> obj(a, 1)?.let { c -> val p = a.optint(2, 0); if (p != c.id && (p == 0 || objects.containsKey(p))) c.parent = p }; LuaValue.NONE }
        def(t, "Find") { a -> val nm = a.optjstring(1, ""); objects.values.filter { it.name == nm }.minByOrNull { it.id }?.let { LuaValue.valueOf(it.id) } ?: LuaValue.NIL }
        def(t, "Destroy") { a ->
            val id = a.optint(1, -1)
            fun kill(i: Int) { objects.remove(i); objects.values.filter { it.parent == i }.forEach { kill(it.id) } }
            kill(id); LuaValue.NONE
        }
        def(t, "AttachToHead") { a -> obj(a, 1)?.let { it.head = true; it.hx = 0f; it.hy = 0f; it.hz = 1f }; LuaValue.NONE }
        def(t, "AttachToHeadAt") { a -> obj(a, 1)?.let { it.head = true; it.hx = a.optdouble(2, 0.0).toFloat(); it.hy = a.optdouble(3, 0.0).toFloat(); it.hz = a.optdouble(4, 1.0).toFloat() }; LuaValue.NONE }
        def(t, "DetachFromHead") { a -> obj(a, 1)?.head = false; LuaValue.NONE }
        for (nm in listOf("AddRigidbody", "AddBoxCollider", "AddSphereCollider")) def(t, nm) { unsup("Scene:$nm (física/colisão do EMR não é emulada)"); LuaValue.NONE }
        for (nm in listOf("AttachToHand", "AttachToHandSmooth", "DetachFromHand")) def(t, nm) { unsup("Scene:$nm"); LuaValue.NONE }
        return t
    }

    private fun inputLib(): LuaTable {
        val t = LuaTable()
        fun left(a: Varargs) = a.optjstring(1, "right").lowercase() == "left"
        def(t, "IsHandTracked") { LuaValue.valueOf(if (left(it)) input.lOk else input.rOk) }
        def(t, "GetHandPosition") { a -> val p = if (left(a)) input.lPos else input.rPos   // qualquer ponto = centro da mão
            LuaValue.varargsOf(arrayOf(n(p[0]), n(p[1]), n(p[2]))) }
        def(t, "GetHandPositionX") { n((if (left(it)) input.lPos else input.rPos)[0]) }
        def(t, "GetHandPositionY") { n((if (left(it)) input.lPos else input.rPos)[1]) }
        def(t, "GetHandPositionZ") { n((if (left(it)) input.lPos else input.rPos)[2]) }
        def(t, "GetHandRotation") { a -> val q = if (left(a)) input.lQuat else input.rQuat
            LuaValue.varargsOf(arrayOf(n(q[0]), n(q[1]), n(q[2]), n(q[3]))) }
        def(t, "GetHandGesture") { a -> val l = left(a); LuaValue.valueOf(if (!(if (l) input.lOk else input.rOk)) "None" else if (if (l) input.lGrab else input.rGrab) "Pinch" else "Five") }
        def(t, "GetPinchStrength") { a -> n(if (if (left(a)) input.lGrab else input.rGrab) 1f else 0f) }
        def(t, "IsGrabbing") { a -> LuaValue.valueOf(if (left(a)) input.lGrab else input.rGrab) }
        def(t, "GetHeadPositionX") { n(input.headPos[0]) }
        def(t, "GetHeadPositionY") { n(input.headPos[1]) }
        def(t, "GetHeadPositionZ") { n(input.headPos[2]) }
        def(t, "GetHeadRotationX") { n(input.headQuat[0]) }
        def(t, "GetHeadRotationY") { n(input.headQuat[1]) }
        def(t, "GetHeadRotationZ") { n(input.headQuat[2]) }
        def(t, "GetHeadRotationW") { n(input.headQuat[3]) }
        return t
    }

    private fun uiLib(): LuaTable {
        val t = LuaTable()
        def(t, "CreatePanel") { LuaValue.valueOf(0) }
        def(t, "CreateText") { a ->
            if (ui.size >= 100) throw LuaError("limite de 100 textos")
            val e = EUi(nextId++); e.text = a.optjstring(2, ""); ui.add(e); hudDirty = true; LuaValue.valueOf(e.id)
        }
        fun el(a: Varargs) = ui.firstOrNull { it.id == a.optint(1, -1) }
        def(t, "SetText") { a -> el(a)?.let { it.text = a.optjstring(2, ""); hudDirty = true }; LuaValue.NONE }
        def(t, "GetText") { a -> LuaValue.valueOf(el(a)?.text ?: "") }
        def(t, "SetPosition") { a -> el(a)?.let { it.x = a.optdouble(2, 0.0).toFloat(); it.y = a.optdouble(3, 0.0).toFloat(); hudDirty = true }; LuaValue.NONE }
        def(t, "SetSize") { a -> el(a)?.let { it.w = a.optdouble(2, 300.0).toFloat(); it.h = a.optdouble(3, 50.0).toFloat(); hudDirty = true }; LuaValue.NONE }
        def(t, "SetColor") { a -> el(a)?.let {
            it.color = Color.argb((a.optdouble(5, 1.0) * 255).toInt().coerceIn(0, 255), (a.optdouble(2, 1.0) * 255).toInt().coerceIn(0, 255),
                (a.optdouble(3, 1.0) * 255).toInt().coerceIn(0, 255), (a.optdouble(4, 1.0) * 255).toInt().coerceIn(0, 255)); hudDirty = true }; LuaValue.NONE }
        def(t, "SetActive") { a -> el(a)?.let { it.active = a.optboolean(2, true); hudDirty = true }; LuaValue.NONE }
        def(t, "Destroy") { a -> ui.removeAll { it.id == a.optint(1, -1) }; hudDirty = true; LuaValue.NONE }
        for (nm in listOf("CreateButton", "CreateImage", "CreateInputField", "CreateSlider", "CreateToggle", "CreateScrollView"))
            def(t, nm) { unsup("UI:$nm (só painel e texto são desenhados)"); LuaValue.valueOf(0) }
        return t
    }

    private fun timerLib(): LuaTable {
        val t = LuaTable()
        def(t, "Repeat") { a -> if (timers.size >= 100) throw LuaError("limite de 100 timers")
            val s = a.optdouble(1, 1.0).toFloat().coerceAtLeast(0.02f); val id = nextTimer++
            timers.add(Timer(id, s, s, a.checkfunction(2), true)); LuaValue.valueOf(id) }
        def(t, "Delay") { a -> if (timers.size >= 100) throw LuaError("limite de 100 timers")
            val s = a.optdouble(1, 1.0).toFloat().coerceAtLeast(0.0f); val id = nextTimer++
            timers.add(Timer(id, s, s, a.checkfunction(2), false)); LuaValue.valueOf(id) }
        def(t, "Cancel") { a -> timers.removeAll { it.id == a.optint(1, -1) }; LuaValue.NONE }
        return t
    }

    private fun mathLib(): LuaTable {
        val t = LuaTable()
        def(t, "Random") { a -> val lo = a.optdouble(1, 0.0); val hi = a.optdouble(2, 1.0); LuaValue.valueOf(lo + rng.nextDouble() * (hi - lo)) }
        def(t, "Lerp") { a -> val x = a.optdouble(1, 0.0); LuaValue.valueOf(x + (a.optdouble(2, 0.0) - x) * a.optdouble(3, 0.0).coerceIn(0.0, 1.0)) }
        def(t, "Clamp") { a -> LuaValue.valueOf(a.optdouble(1, 0.0).coerceIn(minOf(a.optdouble(2, 0.0), a.optdouble(3, 1.0)), maxOf(a.optdouble(2, 0.0), a.optdouble(3, 1.0)))) }
        def(t, "Distance") { a -> LuaValue.valueOf(Math.sqrt(Math.pow(a.optdouble(1, 0.0) - a.optdouble(4, 0.0), 2.0) + Math.pow(a.optdouble(2, 0.0) - a.optdouble(5, 0.0), 2.0) + Math.pow(a.optdouble(3, 0.0) - a.optdouble(6, 0.0), 2.0))) }
        return t
    }

    private fun systemLib(): LuaTable {
        val t = LuaTable()
        def(t, "GetTime") { LuaValue.valueOf((System.nanoTime() - startNs) / 1e9) }
        def(t, "GetDeltaTime") { n(lastDt) }
        def(t, "GetPlatform") { LuaValue.valueOf("android") }
        def(t, "GetTrackingMode") { LuaValue.valueOf("3dof") }   // o Dayly não rastreia a posição da cabeça
        return t
    }

    private fun storageLib(): LuaTable {
        val t = LuaTable()
        fun key(a: Varargs): String { val k = a.checkjstring(1); if (k.length > 100) throw LuaError("chave longa demais"); return k }
        fun put(k: String, f: (android.content.SharedPreferences.Editor) -> Unit) {
            if (prefs.all.size >= 200 && !prefs.contains(k)) throw LuaError("limite de 200 chaves")
            val e = prefs.edit(); f(e); e.apply()
        }
        def(t, "Set") { a -> val k = key(a); val v = a.optjstring(2, ""); if (v.length > 65536) throw LuaError("valor grande demais"); put(k) { it.putString(k, v) }; LuaValue.NONE }
        def(t, "SetString") { a -> val k = key(a); val v = a.optjstring(2, ""); if (v.length > 65536) throw LuaError("valor grande demais"); put(k) { it.putString(k, v) }; LuaValue.NONE }
        def(t, "GetString") { a -> LuaValue.valueOf(try { prefs.getString(key(a), null) } catch (_: ClassCastException) { null } ?: a.optjstring(2, "")) }
        def(t, "SetNumber") { a -> val k = key(a); put(k) { it.putString(k, a.optdouble(2, 0.0).toString()) }; LuaValue.NONE }
        def(t, "GetNumber") { a -> LuaValue.valueOf(prefs.getString(key(a), null)?.toDoubleOrNull() ?: a.optdouble(2, 0.0)) }
        def(t, "SetBool") { a -> val k = key(a); put(k) { it.putString(k, a.optboolean(2, false).toString()) }; LuaValue.NONE }
        def(t, "GetBool") { a -> LuaValue.valueOf(prefs.getString(key(a), null)?.let { it == "true" } ?: a.optboolean(2, false)) }
        def(t, "Remove") { a -> prefs.edit().remove(key(a)).apply(); LuaValue.NONE }
        def(t, "Save") { LuaValue.NONE }                       // já gravado a cada Set
        return t
    }

    private fun cameraLib(): LuaTable {
        val t = LuaTable()
        def(t, "SetBackground") { a -> hideBackground = a.optjstring(1, "show") == "hide"; LuaValue.NONE }
        return t
    }

    // ------------------------------------------------------------------ HUD e desenho (thread do GL)

    private fun drawHud() {
        val els = ui.filter { it.active && it.text.isNotEmpty() }
        hud.produce { c: Canvas ->
            for (e in els) {
                paint.color = e.color; paint.isFakeBoldText = true; paint.textSize = (e.h * 0.8f).coerceIn(18f, 90f)
                paint.textAlign = Paint.Align.CENTER
                val cx = 512f + e.x + (if (e.w > 0) 0f else 0f); val cy = 256f - e.y
                c.drawText(e.text.take(80), cx, cy - (paint.ascent() + paint.descent()) / 2f, paint)
            }
        }
    }

    private val m1 = FloatArray(16); private val m2 = FloatArray(16); private val m3 = FloatArray(16)
    private val rot = FloatArray(9)

    /** Matriz GL do objeto (sem escala da caixa-base). [head] = matriz da cabeça para objetos presos nela. */
    private fun modelOf(o: EObj, head: FloatArray, out: FloatArray, depth: Int = 0) {
        // rotação do Unity (Y*X*Z, ângulos em graus) convertida para o GL invertendo o eixo Z
        val ax = Math.toRadians(o.rx.toDouble()); val ay = Math.toRadians(o.ry.toDouble()); val az = Math.toRadians(o.rz.toDouble())
        val cx = Math.cos(ax).toFloat(); val sx = Math.sin(ax).toFloat(); val cy = Math.cos(ay).toFloat(); val sy = Math.sin(ay).toFloat()
        val cz = Math.cos(az).toFloat(); val sz = Math.sin(az).toFloat()
        // R = Ry * Rx * Rz
        val rx = floatArrayOf(1f, 0f, 0f, 0f, cx, -sx, 0f, sx, cx)
        val ry = floatArrayOf(cy, 0f, sy, 0f, 1f, 0f, -sy, 0f, cy)
        val rz = floatArrayOf(cz, -sz, 0f, sz, cz, 0f, 0f, 0f, 1f)
        val t1 = mul3(ry, rx); val r = mul3(t1, rz)
        r[2] = -r[2]; r[5] = -r[5]; r[6] = -r[6]; r[7] = -r[7]
        // colunas = eixos locais * escala
        val l = FloatArray(16)
        val s = floatArrayOf(o.sx, o.sy, o.sz)
        for (c in 0..2) for (rr in 0..2) l[c * 4 + rr] = r[rr * 3 + c] * s[c]
        l[12] = o.x; l[13] = o.y; l[14] = -o.z; l[15] = 1f
        val base = FloatArray(16)
        val p = if (depth < 8 && o.parent != 0) objects[o.parent] else null
        if (p != null) modelOf(p, head, base, depth + 1)
        else if (o.head) { Matrix.setIdentityM(base, 0); System.arraycopy(head, 0, base, 0, 16); Matrix.translateM(base, 0, o.hx, o.hy, -o.hz) }
        else Matrix.setIdentityM(base, 0)
        Matrix.multiplyMM(out, 0, base, 0, l, 0)
    }
    private fun mul3(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(9)
        for (i in 0..2) for (j in 0..2) o[i * 3 + j] = a[i * 3] * b[j] + a[i * 3 + 1] * b[3 + j] + a[i * 3 + 2] * b[6 + j]
        return o
    }

    fun draw(gl: GlDraw, vpW: FloatArray, vp: FloatArray, head: FloatArray) {
        if (state != "rodando") return
        val dims = HashMap<String, FloatArray>()
        for (o in objects.values) {
            if (o.shape == "none" || o.a <= 0.001f) continue
            val d = BASE[o.shape] ?: continue
            modelOf(o, head, m1)
            gl.box(if (o.head) vp else vpW, m1, d[0], d[1], d[2], o.r, o.g, o.b, o.a)
        }
        val any = ui.any { it.active && it.text.isNotEmpty() }
        if (any) {
            hud.consume { bmp -> if (hudTex == 0) hudTex = gl.createTexture(); gl.uploadTexture(hudTex, bmp) }
            if (hudTex != 0) {
                System.arraycopy(head, 0, m2, 0, 16); Matrix.translateM(m2, 0, 0f, 0.2f, -1.5f)
                gl.texturedQuad(vp, m2, 1.2f, 0.6f, hudTex, 1f)
            }
        }
    }

    /** Converte matriz de mão/cabeça (GL, espaço do mundo) para posição + quaternion do EMR (Unity). */
    fun feedPose(m: FloatArray, pos: FloatArray, q: FloatArray) {
        pos[0] = m[12]; pos[1] = m[13]; pos[2] = -m[14]
        // R_unity = M R_gl M (M = diag(1,1,-1)); colunas de m são eixos
        val r00 = m[0]; val r01 = m[4]; val r02 = -m[8]
        val r10 = m[1]; val r11 = m[5]; val r12 = -m[9]
        val r20 = -m[2]; val r21 = -m[6]; val r22 = m[10]
        val tr = r00 + r11 + r22
        val x: Float; val y: Float; val z: Float; val w: Float
        if (tr > 0f) { val s = Math.sqrt(tr + 1.0).toFloat() * 2f; w = 0.25f * s; x = (r21 - r12) / s; y = (r02 - r20) / s; z = (r10 - r01) / s }
        else if (r00 > r11 && r00 > r22) { val s = Math.sqrt(1.0 + r00 - r11 - r22).toFloat() * 2f; w = (r21 - r12) / s; x = 0.25f * s; y = (r01 + r10) / s; z = (r02 + r20) / s }
        else if (r11 > r22) { val s = Math.sqrt(1.0 + r11 - r00 - r22).toFloat() * 2f; w = (r02 - r20) / s; x = (r01 + r10) / s; y = 0.25f * s; z = (r12 + r21) / s }
        else { val s = Math.sqrt(1.0 + r22 - r00 - r11).toFloat() * 2f; w = (r10 - r01) / s; x = (r02 + r20) / s; y = (r12 + r21) / s; z = 0.25f * s }
        q[0] = x; q[1] = y; q[2] = z; q[3] = w
    }

    companion object {
        val SHAPES = setOf("cube", "sphere", "capsule", "cylinder", "plane", "quad")
        /** Tamanho da caixa que representa cada forma do Unity (esfera, cápsula e cilindro viram caixas). */
        val BASE = mapOf(
            "cube" to floatArrayOf(1f, 1f, 1f), "sphere" to floatArrayOf(1f, 1f, 1f), "capsule" to floatArrayOf(1f, 2f, 1f),
            "cylinder" to floatArrayOf(1f, 2f, 1f), "plane" to floatArrayOf(10f, 0.02f, 10f), "quad" to floatArrayOf(1f, 1f, 0.02f)
        )
    }
}

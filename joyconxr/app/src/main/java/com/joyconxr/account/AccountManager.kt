package com.joyconxr.account

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Contas LOCAIS (neste aparelho): e-mail + senha (guardada só como hash PBKDF2) e um perfil por conta com as
 * configurações do app. Não existe servidor, então nada é sincronizado com outros aparelhos nem recuperável
 * se a senha for esquecida ou o app for desinstalado.
 */
class AccountManager(ctx: Context, private val main: SharedPreferences) {

    private val store = ctx.getSharedPreferences("dayly_accounts", Context.MODE_PRIVATE)

    val current: String? get() = store.getString("current", null)

    private fun id(email: String) = Base64.encodeToString(
        MessageDigest.getInstance("SHA-256").digest(email.trim().lowercase().toByteArray()), Base64.NO_WRAP or Base64.URL_SAFE).take(16)

    private fun hash(pw: String, salt: ByteArray): String {
        val k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw.toCharArray(), salt, 120_000, 256))
        return Base64.encodeToString(k.encoded, Base64.NO_WRAP)
    }

    fun validEmail(e: String) = android.util.Patterns.EMAIL_ADDRESS.matcher(e.trim()).matches()

    /** Devolve mensagem de erro ou null se criou e entrou. */
    fun create(email: String, pw: String): String? {
        if (!validEmail(email)) return "E-mail inválido."
        if (pw.length < 6) return "A senha precisa de pelo menos 6 caracteres."
        val key = id(email)
        if (store.contains("a:$key")) return "Já existe uma conta com esse e-mail neste aparelho."
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val o = JSONObject().put("email", email.trim().lowercase())
            .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).put("hash", hash(pw, salt))
        store.edit().putString("a:$key", o.toString()).putString("current", key).apply()
        saveProfile()
        return null
    }

    /** Verifica a senha. Devolve true se entrou; o perfil salvo (se houver) NÃO é aplicado aqui. */
    fun login(email: String, pw: String): Boolean {
        val key = id(email)
        val s = store.getString("a:$key", null) ?: return false
        val o = JSONObject(s)
        val salt = Base64.decode(o.getString("salt"), Base64.NO_WRAP)
        val ok = MessageDigest.isEqual(hash(pw, salt).toByteArray(), o.getString("hash").toByteArray())
        if (ok) store.edit().putString("current", key).apply()
        return ok
    }

    fun email(): String? = current?.let { k -> store.getString("a:$k", null)?.let { JSONObject(it).optString("email") } }

    fun hasProfile(): Boolean = current?.let { store.contains("p:$it") } == true

    fun logout() { saveProfile(); store.edit().remove("current").apply() }

    fun delete() {
        val k = current ?: return
        store.edit().remove("a:$k").remove("p:$k").remove("current").apply()
    }

    private fun snapshotJson(): String {
        val o = JSONObject()
        for ((name, v) in main.all) {
            val e = JSONObject()
            when (v) {
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is String -> e.put("t", "s").put("v", v)
                is Set<*> -> e.put("t", "S").put("v", org.json.JSONArray(v.map { it.toString() }))
                else -> continue
            }
            o.put(name, e)
        }
        return o.toString()
    }

    private fun applyJson(s: String): Boolean = try {
        val o = JSONObject(s)
        val ed = main.edit().clear()
        for (name in o.keys()) {
            val e = o.getJSONObject(name)
            when (e.getString("t")) {
                "b" -> ed.putBoolean(name, e.getBoolean("v"))
                "i" -> ed.putInt(name, e.getInt("v"))
                "l" -> ed.putLong(name, e.getLong("v"))
                "f" -> ed.putFloat(name, e.getDouble("v").toFloat())
                "s" -> ed.putString(name, e.getString("v"))
                "S" -> { val a = e.getJSONArray("v"); ed.putStringSet(name, (0 until a.length()).map { a.getString(it) }.toSet()) }
            }
        }
        ed.commit()
    } catch (_: Exception) { false }

    /** Guarda as configurações atuais no perfil da conta. */
    fun saveProfile() {
        val k = current ?: return
        store.edit().putString("p:$k", snapshotJson()).apply()
    }

    /** Aplica o perfil salvo sobre as configurações. O app deve ser recriado depois. */
    fun restoreProfile(): Boolean {
        val k = current ?: return false
        val s = store.getString("p:$k", null) ?: return false
        return applyJson(s)
    }

    // ---- backup em arquivo (leva o perfil para outro aparelho): AES-256-GCM, chave PBKDF2 da senha escolhida

    private fun backupKey(pw: String, salt: ByteArray) = javax.crypto.spec.SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw.toCharArray(), salt, 150_000, 256)).encoded, "AES")

    fun exportBackup(pw: String): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, backupKey(pw, salt), javax.crypto.spec.GCMParameterSpec(128, iv))
        return MAGIC + salt + iv + c.doFinal(snapshotJson().toByteArray())
    }

    /** Falso se a senha estiver errada ou o arquivo não for um backup do Dayly. */
    fun importBackup(data: ByteArray, pw: String): Boolean = try {
        require(data.size > MAGIC.size + 28 && data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC))
        val salt = data.copyOfRange(MAGIC.size, MAGIC.size + 16)
        val iv = data.copyOfRange(MAGIC.size + 16, MAGIC.size + 28)
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.DECRYPT_MODE, backupKey(pw, salt), javax.crypto.spec.GCMParameterSpec(128, iv))
        applyJson(String(c.doFinal(data, MAGIC.size + 28, data.size - MAGIC.size - 28)))
    } catch (_: Exception) { false }

    companion object { private val MAGIC = "DAYLYBK1".toByteArray() }
}

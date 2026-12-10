package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "multiserver_prefs")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val SERVER_NAME = stringPreferencesKey("server_name")
        val PORT = intPreferencesKey("http_port")
        val ACTIVE_INTERFACE = stringPreferencesKey("active_interface")
        val PASSWORD_HASH = stringPreferencesKey("password_hash")
        val PASSWORD_SALT = stringPreferencesKey("password_salt")
        val IS_DEFAULT_PASSWORD = booleanPreferencesKey("is_default_password")
        val DEFAULT_WRITE_ALLOWED = booleanPreferencesKey("default_write_allowed")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AUTO_START = booleanPreferencesKey("auto_start")
        val NOTIFY_CONNECTIONS = booleanPreferencesKey("notify_connections")
        val PERSISTENT_NOTIFICATION = booleanPreferencesKey("persistent_notification")
        val BTS_CONFIG_JSON = stringPreferencesKey("bts_config_json")
    }

    companion object {
        const val INITIAL_DEFAULT_PASSWORD = "123456"
    }

    val settingsFlow: Flow<ServerSettings> = context.dataStore.data.map { prefs ->
        val storedSalt = prefs[Keys.PASSWORD_SALT]
        val storedHash = prefs[Keys.PASSWORD_HASH]
        val isDefault = prefs[Keys.IS_DEFAULT_PASSWORD] ?: (storedHash == null)

        val (salt, hash) = if (storedSalt != null && storedHash != null) {
            storedSalt to storedHash
        } else {
            val defaultSalt = "ms_default_salt_v1"
            defaultSalt to hashPassword(INITIAL_DEFAULT_PASSWORD, defaultSalt)
        }

        ServerSettings(
            serverName = prefs[Keys.SERVER_NAME] ?: "MultiServer Android",
            port = prefs[Keys.PORT] ?: 8080,
            activeInterface = WebInterfaceType.fromId(prefs[Keys.ACTIVE_INTERFACE]),
            passwordHash = hash,
            passwordSalt = salt,
            isDefaultPasswordActive = isDefault,
            defaultWriteAllowed = prefs[Keys.DEFAULT_WRITE_ALLOWED] ?: true,
            themeMode = AppThemeMode.fromId(prefs[Keys.THEME_MODE]),
            autoStartOnLaunch = prefs[Keys.AUTO_START] ?: false,
            notifyOnConnections = prefs[Keys.NOTIFY_CONNECTIONS] ?: true,
            showPersistentNotification = prefs[Keys.PERSISTENT_NOTIFICATION] ?: true,
            remoteAccessConfig = RemoteAccessConfig()
        )
    }

    val btsConfigFlow: Flow<BtsWorldConfig> = context.dataStore.data.map { prefs ->
        parseBtsConfig(prefs[Keys.BTS_CONFIG_JSON])
    }

    suspend fun getCurrentSettings(): ServerSettings = settingsFlow.first()

    suspend fun getCurrentBtsConfig(): BtsWorldConfig = btsConfigFlow.first()

    suspend fun updateServerName(name: String) {
        val clean = name.trim().ifEmpty { "MultiServer Android" }
        context.dataStore.edit { it[Keys.SERVER_NAME] = clean }
    }

    suspend fun updatePort(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        context.dataStore.edit { it[Keys.PORT] = safePort }
    }

    suspend fun updateActiveInterface(type: WebInterfaceType) {
        context.dataStore.edit { it[Keys.ACTIVE_INTERFACE] = type.id }
    }

    suspend fun updatePassword(newPassword: String) {
        val salt = generateSalt()
        val hash = hashPassword(newPassword, salt)
        context.dataStore.edit {
            it[Keys.PASSWORD_SALT] = salt
            it[Keys.PASSWORD_HASH] = hash
            it[Keys.IS_DEFAULT_PASSWORD] = false
        }
    }

    suspend fun verifyPassword(candidate: String): Boolean {
        val settings = getCurrentSettings()
        val candidateHash = hashPassword(candidate, settings.passwordSalt)
        return MessageDigest.isEqual(
            candidateHash.toByteArray(Charsets.UTF_8),
            settings.passwordHash.toByteArray(Charsets.UTF_8)
        )
    }

    suspend fun updateDefaultWriteAllowed(allowed: Boolean) {
        context.dataStore.edit { it[Keys.DEFAULT_WRITE_ALLOWED] = allowed }
    }

    suspend fun updateThemeMode(mode: AppThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.id }
    }

    suspend fun updateAutoStart(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_START] = enabled }
    }

    suspend fun updateNotifyConnections(enabled: Boolean) {
        context.dataStore.edit { it[Keys.NOTIFY_CONNECTIONS] = enabled }
    }

    suspend fun updatePersistentNotification(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PERSISTENT_NOTIFICATION] = enabled }
    }

    suspend fun saveBtsConfig(config: BtsWorldConfig) {
        context.dataStore.edit { prefs ->
            prefs[Keys.BTS_CONFIG_JSON] = serializeBtsConfig(config)
        }
    }

    private fun generateSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hashPassword(password: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val bytes = md.digest("$salt:$password".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun parseBtsConfig(json: String?): BtsWorldConfig {
        if (json.isNullOrBlank()) return BtsWorldConfig()
        return try {
            val obj = JSONObject(json)
            val tracksArr = obj.optJSONArray("tracks") ?: JSONArray()
            val tracks = mutableListOf<BtsTrackItem>()
            for (i in 0 until tracksArr.length()) {
                val t = tracksArr.getJSONObject(i)
                tracks.add(
                    BtsTrackItem(
                        id = t.optString("id", "track_$i"),
                        title = t.optString("title", "Faixa"),
                        artist = t.optString("artist", "Biblioteca"),
                        sourceUrl = t.optString("sourceUrl", ""),
                        isExternalLink = t.optBoolean("isExternalLink", false)
                    )
                )
            }
            BtsWorldConfig(
                heroTitle = obj.optString("heroTitle", "Borahae Universe"),
                heroMessage = obj.optString("heroMessage", BtsWorldConfig().heroMessage),
                surpriseMessage = obj.optString("surpriseMessage", BtsWorldConfig().surpriseMessage),
                customTracks = tracks
            )
        } catch (_: Throwable) {
            BtsWorldConfig()
        }
    }

    private fun serializeBtsConfig(config: BtsWorldConfig): String {
        val arr = JSONArray()
        config.customTracks.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("artist", t.artist)
                put("sourceUrl", t.sourceUrl)
                put("isExternalLink", t.isExternalLink)
            })
        }
        return JSONObject().apply {
            put("heroTitle", config.heroTitle)
            put("heroMessage", config.heroMessage)
            put("surpriseMessage", config.surpriseMessage)
            put("tracks", arr)
        }.toString()
    }
}

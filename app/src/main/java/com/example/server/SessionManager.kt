package com.example.server

import com.example.data.ConnectedSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

class SessionManager {
    private val random = SecureRandom()
    private val sessions = ConcurrentHashMap<String, ConnectedSession>()

    private val _sessionsFlow = MutableStateFlow<List<ConnectedSession>>(emptyList())
    val sessionsFlow: StateFlow<List<ConnectedSession>> = _sessionsFlow.asStateFlow()

    fun createSession(ipAddress: String, userAgent: String): ConnectedSession {
        val bytes = ByteArray(24)
        random.nextBytes(bytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        val now = System.currentTimeMillis()
        val session = ConnectedSession(
            token = token,
            deviceName = parseDeviceName(userAgent),
            ipAddress = ipAddress,
            userAgent = userAgent,
            connectedAtMillis = now,
            lastSeenMillis = now,
            requestCount = 1
        )
        sessions[token] = session
        publish()
        return session
    }

    fun validateAndTouch(token: String?, ipAddress: String? = null): ConnectedSession? {
        if (token.isNullOrBlank()) return null
        val existing = sessions[token] ?: return null
        val updated = existing.copy(
            lastSeenMillis = System.currentTimeMillis(),
            requestCount = existing.requestCount + 1,
            ipAddress = ipAddress ?: existing.ipAddress
        )
        sessions[token] = updated
        publish()
        return updated
    }

    fun revokeSession(token: String) {
        if (sessions.remove(token) != null) {
            publish()
        }
    }

    fun revokeAllSessions() {
        if (sessions.isNotEmpty()) {
            sessions.clear()
            publish()
        }
    }

    private fun publish() {
        _sessionsFlow.value = sessions.values.sortedByDescending { it.lastSeenMillis }
    }

    private fun parseDeviceName(ua: String): String {
        val lower = ua.lowercase()
        val os = when {
            lower.contains("windows") -> "Windows PC"
            lower.contains("macintosh") || lower.contains("mac os") -> "Mac"
            lower.contains("iphone") -> "iPhone"
            lower.contains("ipad") -> "iPad"
            lower.contains("android") -> "Android"
            lower.contains("linux") -> "Linux"
            lower.contains("xbox") -> "Xbox"
            else -> "Dispositivo Web"
        }
        val browser = when {
            lower.contains("edg/") -> "Edge"
            lower.contains("opr/") || lower.contains("opera") -> "Opera"
            lower.contains("chrome") -> "Chrome"
            lower.contains("firefox") -> "Firefox"
            lower.contains("safari") -> "Safari"
            else -> "Navegador"
        }
        return "$os • $browser"
    }
}

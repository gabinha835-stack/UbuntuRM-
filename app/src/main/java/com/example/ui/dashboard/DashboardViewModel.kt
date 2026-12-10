package com.example.ui.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ConnectedSession
import com.example.data.NetworkSnapshot
import com.example.data.ServerRuntimeState
import com.example.data.ServerSettings
import com.example.server.ServerController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val settings: ServerSettings = ServerSettings(),
    val runtime: ServerRuntimeState = ServerRuntimeState(),
    val network: NetworkSnapshot = NetworkSnapshot(),
    val sessions: List<ConnectedSession> = emptyList()
) {
    val fullAddress: String
        get() = "http://${network.localIp}:${if (runtime.isOnline) runtime.activePort else settings.port}"
}

class DashboardViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = ServerController.get(application)

    val uiState: StateFlow<DashboardUiState> = combine(
        controller.settingsRepository.settingsFlow,
        controller.runtimeState,
        controller.networkState,
        controller.sessionManager.sessionsFlow
    ) { settings, runtime, network, sessions ->
        DashboardUiState(
            settings = settings,
            runtime = runtime,
            network = network,
            sessions = sessions
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DashboardUiState()
    )

    val connectionAlert: StateFlow<String?> = controller.lastConnectionAlert

    fun startServer() {
        controller.startServer()
    }

    fun stopServer() {
        controller.stopServer()
    }

    fun refreshNetwork() {
        controller.refreshNetwork()
    }

    fun disconnectSession(token: String) {
        controller.sessionManager.revokeSession(token)
    }

    fun disconnectAllSessions() {
        controller.sessionManager.revokeAllSessions()
    }

    fun updatePassword(newPassword: String) {
        if (newPassword.isBlank()) return
        viewModelScope.launch {
            controller.settingsRepository.updatePassword(newPassword.trim())
            controller.sessionManager.revokeAllSessions()
        }
    }

    fun clearConnectionAlert() {
        controller.clearConnectionAlert()
    }
}

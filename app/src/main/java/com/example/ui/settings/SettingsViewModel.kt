package com.example.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppThemeMode
import com.example.data.ServerSettings
import com.example.data.WebInterfaceType
import com.example.server.ServerController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: ServerSettings = ServerSettings(),
    val isServerOnline: Boolean = false
)

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = ServerController.get(application)

    val uiState: StateFlow<SettingsUiState> = combine(
        controller.settingsRepository.settingsFlow,
        controller.runtimeState
    ) { settings, runtime ->
        SettingsUiState(
            settings = settings,
            isServerOnline = runtime.isOnline
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun saveServerName(name: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            controller.settingsRepository.updateServerName(name)
            onDone("Nome do servidor atualizado.")
        }
    }

    fun savePort(portText: String, onDone: (String) -> Unit) {
        val port = portText.toIntOrNull()
        if (port == null || port !in 1024..65535) {
            onDone("Informe uma porta válida entre 1024 e 65535.")
            return
        }
        viewModelScope.launch {
            controller.settingsRepository.updatePort(port)
            if (controller.runtimeState.value.isOnline) {
                controller.restartIfRunning()
                onDone("Porta alterada para $port e servidor reiniciado.")
            } else {
                onDone("Porta HTTP configurada para $port.")
            }
        }
    }

    fun updateInterface(type: WebInterfaceType) {
        viewModelScope.launch {
            controller.settingsRepository.updateActiveInterface(type)
        }
    }

    fun updatePassword(newPass: String, onDone: (String) -> Unit) {
        if (newPass.trim().length < 4) {
            onDone("A senha deve ter ao menos 4 caracteres.")
            return
        }
        viewModelScope.launch {
            controller.settingsRepository.updatePassword(newPass.trim())
            controller.sessionManager.revokeAllSessions()
            onDone("Senha atualizada e sessões anteriores encerradas.")
        }
    }

    fun updateDefaultWrite(allowed: Boolean) {
        viewModelScope.launch {
            controller.settingsRepository.updateDefaultWriteAllowed(allowed)
        }
    }

    fun updateThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            controller.settingsRepository.updateThemeMode(mode)
        }
    }

    fun updateAutoStart(enabled: Boolean) {
        viewModelScope.launch {
            controller.settingsRepository.updateAutoStart(enabled)
        }
    }

    fun updateNotifyConnections(enabled: Boolean) {
        viewModelScope.launch {
            controller.settingsRepository.updateNotifyConnections(enabled)
        }
    }

    fun updatePersistentNotification(enabled: Boolean) {
        viewModelScope.launch {
            controller.settingsRepository.updatePersistentNotification(enabled)
        }
    }
}

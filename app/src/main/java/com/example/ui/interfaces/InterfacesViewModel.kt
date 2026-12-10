package com.example.ui.interfaces

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BtsTrackItem
import com.example.data.BtsWorldConfig
import com.example.data.ServerRuntimeState
import com.example.data.WebInterfaceType
import com.example.server.ServerController
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class InterfacesUiState(
    val activeInterface: WebInterfaceType = WebInterfaceType.DEFAULT,
    val runtime: ServerRuntimeState = ServerRuntimeState(),
    val port: Int = 8080,
    val btsConfig: BtsWorldConfig = BtsWorldConfig()
)

class InterfacesViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = ServerController.get(application)

    val uiState: StateFlow<InterfacesUiState> = combine(
        controller.settingsRepository.settingsFlow,
        controller.runtimeState,
        controller.settingsRepository.btsConfigFlow
    ) { settings, runtime, bts ->
        InterfacesUiState(
            activeInterface = settings.activeInterface,
            runtime = runtime,
            port = settings.port,
            btsConfig = bts
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = InterfacesUiState()
    )

    fun selectInterface(type: WebInterfaceType, onDone: (String) -> Unit) {
        viewModelScope.launch {
            controller.settingsRepository.updateActiveInterface(type)
            onDone("Interface \"${type.displayName}\" ativada para o navegador.")
        }
    }

    fun startServer() {
        controller.startServer()
    }

    fun saveBtsConfig(
        heroTitle: String,
        heroMessage: String,
        surpriseMessage: String,
        externalTrackTitle: String,
        externalTrackUrl: String,
        onDone: (String) -> Unit
    ) {
        viewModelScope.launch {
            val current = controller.settingsRepository.getCurrentBtsConfig()
            val tracks = current.customTracks.filter { it.sourceUrl.isNotBlank() }.toMutableList()
            if (externalTrackTitle.isNotBlank() && externalTrackUrl.isNotBlank()) {
                tracks.add(
                    BtsTrackItem(
                        id = "app_ext_${System.currentTimeMillis()}",
                        title = externalTrackTitle.trim(),
                        artist = "Link Adicionado no App",
                        sourceUrl = externalTrackUrl.trim(),
                        isExternalLink = true
                    )
                )
            }
            controller.settingsRepository.saveBtsConfig(
                BtsWorldConfig(
                    heroTitle = heroTitle.ifBlank { "Borahae Universe" },
                    heroMessage = heroMessage.ifBlank { current.heroMessage },
                    surpriseMessage = surpriseMessage.ifBlank { current.surpriseMessage },
                    customTracks = tracks
                )
            )
            onDone("Conteúdo do BTS World atualizado.")
        }
    }
}

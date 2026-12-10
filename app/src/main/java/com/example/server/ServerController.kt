package com.example.server

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import com.example.data.LocalStorageManager
import com.example.data.NetworkHelper
import com.example.data.NetworkSnapshot
import com.example.data.ServerRuntimeState
import com.example.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class ServerController private constructor(private val appContext: Context) {

    val settingsRepository = SettingsRepository(appContext)
    val storageManager = LocalStorageManager(appContext)
    val sessionManager = SessionManager()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _runtimeState = MutableStateFlow(ServerRuntimeState())
    val runtimeState: StateFlow<ServerRuntimeState> = _runtimeState.asStateFlow()

    private val _networkState = MutableStateFlow(NetworkHelper.inspectNetwork(appContext))
    val networkState: StateFlow<NetworkSnapshot> = _networkState.asStateFlow()

    private val _lastConnectionAlert = MutableStateFlow<String?>(null)
    val lastConnectionAlert: StateFlow<String?> = _lastConnectionAlert.asStateFlow()

    private val engine = HttpServerEngine(
        context = appContext,
        settingsRepository = settingsRepository,
        storageManager = storageManager,
        sessionManager = sessionManager,
        onConnectionEvent = { msg ->
            _lastConnectionAlert.value = msg
        }
    )

    private var tickerJob: Job? = null
    private var autoStartAttempted = false

    init {
        refreshNetwork()
        registerNetworkCallback()
        scope.launch {
            val settings = settingsRepository.settingsFlow.first()
            if (settings.autoStartOnLaunch && !autoStartAttempted) {
                autoStartAttempted = true
                startServer()
            }
        }
    }

    private fun registerNetworkCallback() {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    refreshNetwork()
                }

                override fun onLost(network: Network) {
                    refreshNetwork()
                }
            })
        } catch (_: Throwable) {
        }
    }

    fun startServer() {
        if (_runtimeState.value.isOnline || _runtimeState.value.isStarting) return
        _runtimeState.value = _runtimeState.value.copy(isStarting = true, lastError = null)
        HttpServerService.startService(appContext)
    }

    fun stopServer() {
        HttpServerService.stopService(appContext)
        stopServerInternal()
    }

    internal fun startServerInternal() {
        scope.launch(Dispatchers.IO) {
            val settings = settingsRepository.getCurrentSettings()
            val net = NetworkHelper.inspectNetwork(appContext)
            _networkState.value = net

            if (engine.isRunning) {
                _runtimeState.value = _runtimeState.value.copy(
                    isOnline = true,
                    isStarting = false,
                    activePort = settings.port,
                    lastError = null
                )
                return@launch
            }

            val result = engine.start(settings.port)
            result.fold(
                onSuccess = {
                    val now = System.currentTimeMillis()
                    _runtimeState.value = ServerRuntimeState(
                        isOnline = true,
                        isStarting = false,
                        startedAtMillis = now,
                        uptimeSeconds = 0L,
                        activePort = settings.port,
                        lastError = null
                    )
                    startTicker()
                    refreshNotification()
                },
                onFailure = { err ->
                    _runtimeState.value = ServerRuntimeState(
                        isOnline = false,
                        isStarting = false,
                        startedAtMillis = 0L,
                        uptimeSeconds = 0L,
                        activePort = settings.port,
                        lastError = "Falha ao iniciar na porta ${settings.port}: ${err.message}"
                    )
                    appContext.stopService(Intent(appContext, HttpServerService::class.java))
                }
            )
        }
    }

    internal fun stopServerInternal() {
        tickerJob?.cancel()
        tickerJob = null
        engine.stop()
        sessionManager.revokeAllSessions()
        _runtimeState.value = _runtimeState.value.copy(
            isOnline = false,
            isStarting = false,
            startedAtMillis = 0L,
            uptimeSeconds = 0L
        )
    }

    fun restartIfRunning() {
        if (_runtimeState.value.isOnline) {
            stopServerInternal()
            startServerInternal()
        }
    }

    fun refreshNetwork() {
        _networkState.value = NetworkHelper.inspectNetwork(appContext)
    }

    fun clearConnectionAlert() {
        _lastConnectionAlert.value = null
    }

    fun currentFullUrl(): String {
        val ip = _networkState.value.localIp
        val port = _runtimeState.value.activePort
        return "http://$ip:$port"
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (engine.isRunning) {
                val start = _runtimeState.value.startedAtMillis
                val elapsed = if (start > 0) (System.currentTimeMillis() - start) / 1000L else 0L
                _runtimeState.value = _runtimeState.value.copy(uptimeSeconds = elapsed)
                if (elapsed % 5L == 0L) {
                    refreshNetwork()
                    refreshNotification()
                }
                delay(1000L)
            }
        }
    }

    private fun refreshNotification() {
        if (engine.isRunning) {
            try {
                val intent = Intent(appContext, HttpServerService::class.java).apply {
                    action = HttpServerService.ACTION_REFRESH_NOTIFICATION
                }
                appContext.startService(intent)
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        @Volatile
        private var instance: ServerController? = null

        fun get(context: Context): ServerController {
            return instance ?: synchronized(this) {
                instance ?: ServerController(context.applicationContext).also { instance = it }
            }
        }
    }
}

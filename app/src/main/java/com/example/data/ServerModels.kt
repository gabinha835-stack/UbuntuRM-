package com.example.data

enum class WebInterfaceType(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val highlights: List<String>
) {
    BTS_WORLD(
        id = "bts_world",
        displayName = "BTS WORLD",
        subtitle = "Universo roxo e lilás com galeria, álbuns, integrantes, player e surpresas",
        highlights = listOf("Tema Roxo & Lilás", "Galeria & Álbuns", "Player de Música", "Página de Surpresas")
    ),
    WINDOWS_11(
        id = "windows_11",
        displayName = "WINDOWS 11",
        subtitle = "Área de trabalho moderna com Menu Iniciar, Explorador de Arquivos e Barra de Tarefas",
        highlights = listOf("Menu Iniciar", "Explorador de Arquivos", "Barra de Tarefas", "Área Compartilhada")
    ),
    XBOX_360(
        id = "xbox_360",
        displayName = "XBOX 360",
        subtitle = "Dashboard clássico com fundo cinza, blocos verdes e abas animadas",
        highlights = listOf("Blocos Verdes", "Abas Home/Games/Apps", "Media & Settings", "Navegação Horizontal")
    ),
    GOOGLE_STYLE(
        id = "google_style",
        displayName = "GOOGLE STYLE",
        subtitle = "Interface minimalista com barra de pesquisa, grade de aplicativos e recentes",
        highlights = listOf("Barra de Pesquisa", "Ícones de Apps", "Arquivos Recentes", "Área de Compartilhamento")
    ),
    DEFAULT(
        id = "default",
        displayName = "DEFAULT",
        subtitle = "Painel original do MultiServer com navegação direta e métricas do servidor",
        highlights = listOf("Painel de Arquivos", "Info do Servidor", "Navegação Simples", "Configurações Web")
    );

    companion object {
        fun fromId(id: String?): WebInterfaceType =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

enum class AppThemeMode(val id: String, val label: String) {
    SYSTEM("system", "Sistema"),
    DARK("dark", "Escuro"),
    LIGHT("light", "Claro");

    companion object {
        fun fromId(id: String?): AppThemeMode =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class FolderCategory(val id: String, val label: String, val folderName: String) {
    DOWNLOADS("downloads", "Downloads", "Downloads"),
    DOCUMENTS("documents", "Documentos", "Documentos"),
    IMAGES("images", "Imagens", "Imagens"),
    VIDEOS("videos", "Vídeos", "Vídeos"),
    AUDIO("audio", "Áudios", "Áudios"),
    ALL("all", "Todos", "");

    companion object {
        fun fromId(id: String?): FolderCategory =
            entries.firstOrNull { it.id == id } ?: ALL
    }
}

data class ServerFileEntry(
    val relativePath: String,
    val name: String,
    val mimeType: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val canWrite: Boolean,
    val categoryHint: FolderCategory
)

data class ConnectedSession(
    val token: String,
    val deviceName: String,
    val ipAddress: String,
    val userAgent: String,
    val connectedAtMillis: Long,
    val lastSeenMillis: Long,
    val requestCount: Int
)

data class RemoteAccessConfig(
    val isRemoteEnabled: Boolean = false,
    val bindAddress: String = "0.0.0.0",
    val modeLabel: String = "Apenas Rede Wi-Fi Local"
)

data class ServerSettings(
    val serverName: String = "MultiServer Android",
    val port: Int = 8080,
    val activeInterface: WebInterfaceType = WebInterfaceType.DEFAULT,
    val passwordHash: String = "",
    val passwordSalt: String = "",
    val isDefaultPasswordActive: Boolean = true,
    val defaultWriteAllowed: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val autoStartOnLaunch: Boolean = false,
    val notifyOnConnections: Boolean = true,
    val showPersistentNotification: Boolean = true,
    val remoteAccessConfig: RemoteAccessConfig = RemoteAccessConfig()
)

data class NetworkSnapshot(
    val localIp: String = "127.0.0.1",
    val isWifiConnected: Boolean = false,
    val isPublicOrOpenWifi: Boolean = false,
    val networkSummary: String = "Verificando rede..."
)

data class ServerRuntimeState(
    val isOnline: Boolean = false,
    val isStarting: Boolean = false,
    val startedAtMillis: Long = 0L,
    val uptimeSeconds: Long = 0L,
    val activePort: Int = 8080,
    val lastError: String? = null
)

data class BtsTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val sourceUrl: String,
    val isExternalLink: Boolean
)

data class BtsWorldConfig(
    val heroTitle: String = "Borahae Universe",
    val heroMessage: String = "Bem-vindo ao seu espaço roxo pessoal no MultiServer Android. Adicione fotos, músicas e mensagens especiais.",
    val surpriseMessage: String = "Você desbloqueou a cápsula roxa do MultiServer! Personalize esta mensagem e adicione faixas ou links no app Android.",
    val customTracks: List<BtsTrackItem> = emptyList()
)

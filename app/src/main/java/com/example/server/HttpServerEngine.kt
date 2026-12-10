package com.example.server

import android.content.Context
import com.example.data.BtsTrackItem
import com.example.data.BtsWorldConfig
import com.example.data.FolderCategory
import com.example.data.LocalStorageManager
import com.example.data.NetworkHelper
import com.example.data.ServerFileEntry
import com.example.data.SettingsRepository
import com.example.data.WebInterfaceType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Executors

class HttpServerEngine(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val storageManager: LocalStorageManager,
    private val sessionManager: SessionManager,
    private val onConnectionEvent: ((String) -> Unit)? = null
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var engineScope: CoroutineScope? = null
    private var executorDispatcher = Executors.newFixedThreadPool(8).asCoroutineDispatcher()
    @Volatile
    private var startedAtMillis: Long = 0L

    @Volatile
    var isRunning: Boolean = false
        private set

    fun start(port: Int): Result<Unit> {
        if (isRunning) return Result.success(Unit)
        return try {
            val socket = ServerSocket()
            socket.reuseAddress = true
            socket.bind(InetSocketAddress("0.0.0.0", port), 32)
            serverSocket = socket
            startedAtMillis = System.currentTimeMillis()
            isRunning = true

            executorDispatcher = Executors.newFixedThreadPool(8).asCoroutineDispatcher()
            val scope = CoroutineScope(SupervisorJob() + executorDispatcher)
            engineScope = scope

            acceptJob = scope.launch(Dispatchers.IO) {
                while (isActive && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        scope.launch {
                            handleClient(client)
                        }
                    } catch (_: SocketException) {
                        break
                    } catch (_: Throwable) {
                        if (socket.isClosed) break
                    }
                }
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            stop()
            Result.failure(t)
        }
    }

    fun stop() {
        isRunning = false
        try {
            serverSocket?.close()
        } catch (_: Throwable) {
        }
        serverSocket = null
        acceptJob?.cancel()
        acceptJob = null
        engineScope?.cancel()
        engineScope = null
        try {
            executorDispatcher.close()
        } catch (_: Throwable) {
        }
        startedAtMillis = 0L
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 120_000
                val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
                val output = java.io.BufferedOutputStream(client.getOutputStream(), 64 * 1024)

                val request = parseHttpRequestHeader(input) ?: return
                if (request.headers["expect"]?.equals("100-continue", ignoreCase = true) == true) {
                    output.write("HTTP/1.1 100 Continue\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    output.flush()
                }
                val remoteIp = client.inetAddress?.hostAddress ?: "desconhecido"

                runBlocking {
                    routeRequest(request, input, output, remoteIp)
                }
                output.flush()
            } catch (_: Throwable) {
                // Ignore client disconnects
            }
        }
    }

    internal data class HttpRequest(
        val method: String,
        val path: String,
        val queryParams: Map<String, String>,
        val headers: Map<String, String>,
        val cookies: Map<String, String>
    )

    internal fun parseHttpRequestHeader(input: BufferedInputStream): HttpRequest? {
        val requestLine = readAsciiLine(input) ?: return null
        if (requestLine.isBlank()) return null
        val parts = requestLine.split(" ")
        if (parts.size < 2) return null

        val method = parts[0].uppercase()
        val rawTarget = parts[1]
        val qIdx = rawTarget.indexOf('?')
        val rawPath = if (qIdx >= 0) rawTarget.substring(0, qIdx) else rawTarget
        val path = decodeUrlComponent(rawPath)
        val queryString = if (qIdx >= 0) rawTarget.substring(qIdx + 1) else ""
        val queryParams = parseQueryString(queryString)

        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                val key = line.substring(0, colon).trim().lowercase()
                val valStr = line.substring(colon + 1).trim()
                headers[key] = valStr
            }
        }

        val cookies = LinkedHashMap<String, String>()
        headers["cookie"]?.split(";")?.forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = pair.substring(0, eq).trim()
                val v = pair.substring(eq + 1).trim()
                cookies[k] = v
            }
        }

        return HttpRequest(method, path, queryParams, headers, cookies)
    }

    private suspend fun routeRequest(
        req: HttpRequest,
        input: BufferedInputStream,
        output: OutputStream,
        remoteIp: String
    ) {
        val settings = settingsRepository.getCurrentSettings()
        val token = req.headers["x-session-token"]
            ?: req.cookies["ms_session"]
            ?: req.queryParams["token"]
        val session = sessionManager.validateAndTouch(token, remoteIp)

        // 1. Static interface files & shared web assets
        if (req.method == "GET") {
            if (req.path == "/" || req.path == "/index.html") {
                val iface = req.queryParams["ui"]?.let { WebInterfaceType.fromId(it) }
                    ?: settings.activeInterface
                serveAssetFile("web/${iface.id}/index.html", "text/html; charset=utf-8", output)
                return
            }
            if (req.path == "/styles.css" || req.path == "/app.js") {
                val iface = req.queryParams["ui"]?.let { WebInterfaceType.fromId(it) }
                    ?: settings.activeInterface
                val fileName = req.path.removePrefix("/")
                val mime = if (fileName.endsWith(".css")) "text/css; charset=utf-8" else "application/javascript; charset=utf-8"
                serveAssetFile("web/${iface.id}/$fileName", mime, output)
                return
            }
            if (req.path.startsWith("/ui/")) {
                val rel = req.path.removePrefix("/ui/").replace("..", "")
                val ifaceId = rel.substringBefore("/")
                val assetName = rel.substringAfter("/", "")
                val validIface = WebInterfaceType.entries.any { it.id == ifaceId }
                if (validIface && (assetName == "styles.css" || assetName == "app.js" || assetName == "index.html")) {
                    serveAssetFile("web/$ifaceId/$assetName", guessWebAssetMime(assetName), output)
                    return
                }
            }
            if (req.path.startsWith("/shared/")) {
                val rel = req.path.removePrefix("/shared/").replace("..", "")
                serveAssetFile("web/shared/$rel", guessWebAssetMime(rel), output)
                return
            }
        }

        // 2. Public auth & theme status endpoint
        if (req.method == "GET" && req.path == "/api/public/status") {
            val net = NetworkHelper.inspectNetwork(context)
            val json = JSONObject().apply {
                put("serverName", settings.serverName)
                put("activeInterface", settings.activeInterface.id)
                put("requiresAuth", true)
                put("authenticated", session != null)
                put("publicWifiWarning", net.isPublicOrOpenWifi)
                put("remoteMode", settings.remoteAccessConfig.modeLabel)
            }
            sendJson(output, 200, "OK", json.toString())
            return
        }

        // 3. Login / Logout
        if (req.method == "POST" && req.path == "/api/login") {
            val body = readJsonBody(input, req.headers["content-length"]?.toLongOrNull() ?: 0L)
            val password = body?.optString("password", "") ?: ""
            if (settingsRepository.verifyPassword(password)) {
                val ua = req.headers["user-agent"] ?: "Navegador"
                val newSession = sessionManager.createSession(remoteIp, ua)
                if (settings.notifyOnConnections) {
                    onConnectionEvent?.invoke("Novo acesso: ${newSession.deviceName} ($remoteIp)")
                }
                val json = JSONObject().apply {
                    put("ok", true)
                    put("token", newSession.token)
                    put("deviceName", newSession.deviceName)
                }
                val extraHeaders = mapOf(
                    "Set-Cookie" to "ms_session=${newSession.token}; Path=/; HttpOnly; SameSite=Lax"
                )
                sendJson(output, 200, "OK", json.toString(), extraHeaders)
            } else {
                sendJson(output, 401, "Unauthorized", """{"ok":false,"error":"Senha incorreta"}""")
            }
            return
        }

        if (req.method == "POST" && req.path == "/api/logout") {
            if (token != null) sessionManager.revokeSession(token)
            val extraHeaders = mapOf(
                "Set-Cookie" to "ms_session=; Path=/; Max-Age=0; HttpOnly; SameSite=Lax"
            )
            sendJson(output, 200, "OK", """{"ok":true}""", extraHeaders)
            return
        }

        // 4. STRICT AUTHENTICATION GATE
        if (session == null) {
            sendJson(
                output,
                401,
                "Unauthorized",
                """{"ok":false,"error":"Autenticação obrigatória para acessar arquivos."}"""
            )
            return
        }

        // 5. Authenticated Endpoints
        when {
            req.method == "GET" && req.path == "/api/info" -> {
                val net = NetworkHelper.inspectNetwork(context)
                val uptimeSec = if (startedAtMillis > 0) (System.currentTimeMillis() - startedAtMillis) / 1000L else 0L
                val json = JSONObject().apply {
                    put("serverName", settings.serverName)
                    put("activeInterface", settings.activeInterface.id)
                    put("localIp", net.localIp)
                    put("port", settings.port)
                    put("uptimeSeconds", uptimeSec)
                    put("connectedCount", sessionManager.sessionsFlow.value.size)
                    put("writeAllowed", settings.defaultWriteAllowed)
                    put("publicWifiWarning", net.isPublicOrOpenWifi)
                    put("remoteMode", settings.remoteAccessConfig.modeLabel)
                }
                sendJson(output, 200, "OK", json.toString())
            }

            req.method == "GET" && req.path == "/api/files" -> {
                handleListFiles(req, settings.defaultWriteAllowed, output)
            }

            req.method == "GET" && req.path == "/api/download" -> {
                handleServeFile(req, inline = false, output = output)
            }

            req.method == "GET" && req.path == "/api/stream" -> {
                handleServeFile(req, inline = true, output = output)
            }

            req.method == "POST" && req.path == "/api/upload" -> {
                handleUpload(req, input, settings.defaultWriteAllowed, output)
            }

            req.method == "POST" && req.path == "/api/mkdir" -> {
                if (!settings.defaultWriteAllowed) {
                    sendJson(output, 403, "Forbidden", """{"error":"Modo somente leitura ativo"}""")
                    return
                }
                val body = readJsonBody(input, req.headers["content-length"]?.toLongOrNull() ?: 0L)
                val parentPath = body?.optString("path", "") ?: ""
                val name = body?.optString("name", "") ?: ""
                storageManager.createFolder(parentPath, name).fold(
                    onSuccess = { entry ->
                        sendJson(output, 200, "OK", JSONObject().apply {
                            put("ok", true)
                            put("item", entryToJson(entry))
                        }.toString())
                    },
                    onFailure = { err ->
                        sendJson(output, 400, "Bad Request", JSONObject().put("error", err.message ?: "Erro").toString())
                    }
                )
            }

            req.method == "POST" && req.path == "/api/rename" -> {
                if (!settings.defaultWriteAllowed) {
                    sendJson(output, 403, "Forbidden", """{"error":"Modo somente leitura ativo"}""")
                    return
                }
                val body = readJsonBody(input, req.headers["content-length"]?.toLongOrNull() ?: 0L)
                val path = body?.optString("path", "") ?: ""
                val newName = body?.optString("newName", "") ?: ""
                storageManager.renameEntry(path, newName).fold(
                    onSuccess = { entry ->
                        sendJson(output, 200, "OK", JSONObject().apply {
                            put("ok", true)
                            put("item", entryToJson(entry))
                        }.toString())
                    },
                    onFailure = { err ->
                        sendJson(output, 400, "Bad Request", JSONObject().put("error", err.message ?: "Erro").toString())
                    }
                )
            }

            req.method == "POST" && req.path == "/api/delete" -> {
                if (!settings.defaultWriteAllowed) {
                    sendJson(output, 403, "Forbidden", """{"error":"Modo somente leitura ativo"}""")
                    return
                }
                val body = readJsonBody(input, req.headers["content-length"]?.toLongOrNull() ?: 0L)
                val confirmed = body?.optBoolean("confirmed", false) ?: false
                if (!confirmed) {
                    sendJson(output, 400, "Bad Request", """{"error":"Confirmação explícita necessária para excluir."}""")
                    return
                }
                val path = body?.optString("path", "") ?: ""
                storageManager.deleteEntry(path).fold(
                    onSuccess = { sendJson(output, 200, "OK", """{"ok":true}""") },
                    onFailure = { err ->
                        sendJson(output, 400, "Bad Request", JSONObject().put("error", err.message ?: "Erro").toString())
                    }
                )
            }

            req.method == "GET" && req.path == "/api/bts/content" -> {
                val cfg = settingsRepository.getCurrentBtsConfig()
                val tracksArr = JSONArray()
                cfg.customTracks.forEach { t ->
                    tracksArr.put(JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("sourceUrl", t.sourceUrl)
                        put("isExternalLink", t.isExternalLink)
                    })
                }
                val json = JSONObject().apply {
                    put("heroTitle", cfg.heroTitle)
                    put("heroMessage", cfg.heroMessage)
                    put("surpriseMessage", cfg.surpriseMessage)
                    put("tracks", tracksArr)
                }
                sendJson(output, 200, "OK", json.toString())
            }

            req.method == "POST" && req.path == "/api/bts/content" -> {
                val body = readJsonBody(input, req.headers["content-length"]?.toLongOrNull() ?: 0L)
                if (body == null) {
                    sendJson(output, 400, "Bad Request", """{"error":"JSON inválido"}""")
                    return
                }
                val current = settingsRepository.getCurrentBtsConfig()
                val tracksArr = body.optJSONArray("tracks")
                val tracks = if (tracksArr != null) {
                    (0 until tracksArr.length()).map { idx ->
                        val o = tracksArr.getJSONObject(idx)
                        BtsTrackItem(
                            id = o.optString("id", "track_$idx"),
                            title = o.optString("title", "Faixa"),
                            artist = o.optString("artist", "Biblioteca"),
                            sourceUrl = o.optString("sourceUrl", ""),
                            isExternalLink = o.optBoolean("isExternalLink", false)
                        )
                    }
                } else current.customTracks

                val updated = BtsWorldConfig(
                    heroTitle = body.optString("heroTitle", current.heroTitle),
                    heroMessage = body.optString("heroMessage", current.heroMessage),
                    surpriseMessage = body.optString("surpriseMessage", current.surpriseMessage),
                    customTracks = tracks
                )
                settingsRepository.saveBtsConfig(updated)
                sendJson(output, 200, "OK", """{"ok":true}""")
            }

            else -> {
                sendJson(output, 404, "Not Found", """{"error":"Rota não encontrada"}""")
            }
        }
    }

    private suspend fun handleListFiles(
        req: HttpRequest,
        writeAllowed: Boolean,
        output: OutputStream
    ) {
        val path = req.queryParams["path"] ?: ""
        val categoryParam = req.queryParams["category"]
        val query = req.queryParams["q"] ?: ""

        if (!categoryParam.isNullOrBlank()) {
            val cat = FolderCategory.fromId(categoryParam)
            val entries = storageManager.listByCategory(cat, writeAllowed, query)
            val arr = JSONArray()
            entries.forEach { arr.put(entryToJson(it)) }
            sendJson(output, 200, "OK", JSONObject().apply {
                put("mode", "category")
                put("category", cat.id)
                put("path", "")
                put("items", arr)
            }.toString())
            return
        }

        storageManager.listDirectory(path, writeAllowed, query).fold(
            onSuccess = { list ->
                val arr = JSONArray()
                list.forEach { arr.put(entryToJson(it)) }
                sendJson(output, 200, "OK", JSONObject().apply {
                    put("mode", "directory")
                    put("path", path)
                    put("items", arr)
                }.toString())
            },
            onFailure = { err ->
                sendJson(output, 400, "Bad Request", JSONObject().put("error", err.message ?: "Erro ao listar pasta").toString())
            }
        )
    }

    private fun handleServeFile(req: HttpRequest, inline: Boolean, output: OutputStream) {
        val path = req.queryParams["path"] ?: ""
        if (path.isBlank()) {
            sendJson(output, 400, "Bad Request", """{"error":"Parâmetro path obrigatório"}""")
            return
        }
        val file = storageManager.getFile(path)
        if (file == null || file.isDirectory) {
            sendJson(output, 404, "Not Found", """{"error":"Arquivo não encontrado"}""")
            return
        }

        val mime = storageManager.guessMimeType(file.name)
        val totalSize = file.length()
        val rangeHeader = req.headers["range"]
        val encodedName = URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")
        val asciiFallback = file.name.replace(Regex("""[^\x20-\x7E]|["\\;]"""), "_")
        val dispType = if (inline) "inline" else "attachment"
        val disposition = "$dispType; filename=\"$asciiFallback\"; filename*=UTF-8''$encodedName"

        if (rangeHeader != null) {
            val range = parseByteRange(rangeHeader, totalSize)
            if (range == null) {
                val headers416 = buildString {
                    append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                    append("Content-Range: bytes */$totalSize\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    append("Content-Length: 0\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(headers416.toByteArray(Charsets.US_ASCII))
                output.flush()
                return
            }
            val (start, end) = range
            val length = end - start + 1
            val headers = buildString {
                append("HTTP/1.1 206 Partial Content\r\n")
                append("Content-Type: $mime\r\n")
                append("Content-Length: $length\r\n")
                append("Content-Range: bytes $start-$end/$totalSize\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Disposition: $disposition\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(headers.toByteArray(Charsets.US_ASCII))
            streamFileRange(file, start, length, output)
            output.flush()
            return
        }

        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: $totalSize\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Disposition: $disposition\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(Charsets.US_ASCII))
        storageManager.openInputStream(file).use { stream ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
            }
        }
        output.flush()
    }

    private fun handleUpload(
        req: HttpRequest,
        input: BufferedInputStream,
        globalWriteAllowed: Boolean,
        output: OutputStream
    ) {
        if (!globalWriteAllowed) {
            sendJson(output, 403, "Forbidden", """{"error":"Upload bloqueado: modo somente leitura ativo"}""")
            return
        }
        val targetPath = req.queryParams["path"] ?: ""
        val contentLength = req.headers["content-length"]?.toLongOrNull() ?: -1L
        if (contentLength <= 0L) {
            sendJson(output, 400, "Bad Request", """{"error":"Tamanho do upload inválido"}""")
            return
        }

        val contentType = req.headers["content-type"] ?: ""
        val boundary = MultipartStreamParser.extractBoundary(contentType)
        if (boundary != null) {
            val result = MultipartStreamParser.parseAndStreamAtomic(input, contentLength, boundary) { meta ->
                val rawName = meta.fileName ?: return@parseAndStreamAtomic null
                storageManager.prepareUploadSink(targetPath, rawName)
            }
            if (!result.completedCleanly) {
                sendJson(
                    output,
                    400,
                    "Bad Request",
                    """{"ok":false,"error":"Upload interrompido antes da conclusão. Nenhum arquivo corrompido foi salvo.","uploadedCount":${result.savedCount}}"""
                )
                return
            }
            sendJson(output, 200, "OK", """{"ok":true,"uploadedCount":${result.savedCount}}""")
        } else {
            val fileName = req.headers["x-file-name"]?.let { decodeUrlComponent(it) }
                ?: req.queryParams["filename"]
                ?: "upload_${System.currentTimeMillis()}.bin"
            val sink = storageManager.prepareUploadSink(targetPath, fileName)
            if (sink == null) {
                sendJson(output, 400, "Bad Request", """{"error":"Caminho ou nome inválido"}""")
                return
            }
            var remaining = contentLength
            try {
                val buf = ByteArray(64 * 1024)
                while (remaining > 0) {
                    val toRead = minOf(buf.size.toLong(), remaining).toInt()
                    val r = input.read(buf, 0, toRead)
                    if (r <= 0) break
                    sink.outputStream.write(buf, 0, r)
                    remaining -= r
                }
                if (remaining == 0L) {
                    sink.commit()
                    sendJson(output, 200, "OK", """{"ok":true,"uploadedCount":1}""")
                } else {
                    sink.abort()
                    sendJson(output, 400, "Bad Request", """{"ok":false,"error":"Upload incompleto"}""")
                }
            } catch (_: Throwable) {
                sink.abort()
                sendJson(output, 500, "Internal Server Error", """{"ok":false,"error":"Erro ao gravar arquivo"}""")
            }
        }
    }

    private fun streamFileRange(file: File, start: Long, length: Long, output: OutputStream) {
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buf = ByteArray(64 * 1024)
            var remaining = length
            while (remaining > 0) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = raf.read(buf, 0, toRead)
                if (read <= 0) break
                output.write(buf, 0, read)
                remaining -= read
            }
        }
    }

    internal fun parseByteRange(rangeHeader: String, totalSize: Long): Pair<Long, Long>? {
        if (!rangeHeader.startsWith("bytes=", ignoreCase = true) || totalSize <= 0L) return null
        val spec = rangeHeader.substringAfter("=").substringBefore(",").trim()
        val parts = spec.split("-")
        if (parts.size != 2) return null
        val startStr = parts[0].trim()
        val endStr = parts[1].trim()
        return try {
            if (startStr.isEmpty()) {
                val suffix = endStr.toLong()
                if (suffix <= 0L) return null
                val start = (totalSize - suffix).coerceAtLeast(0L)
                start to (totalSize - 1L)
            } else {
                val start = startStr.toLong()
                if (start < 0L || start >= totalSize) return null
                val end = if (endStr.isEmpty()) {
                    totalSize - 1L
                } else {
                    val parsedEnd = endStr.toLong()
                    if (parsedEnd < start) return null
                    parsedEnd.coerceAtMost(totalSize - 1L)
                }
                start to end
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private fun serveAssetFile(assetPath: String, contentType: String, output: OutputStream) {
        try {
            context.assets.open(assetPath).use { assetStream ->
                val bytes = assetStream.readBytes()
                val header = buildString {
                    append("HTTP/1.1 200 OK\r\n")
                    append("Content-Type: $contentType\r\n")
                    append("Content-Length: ${bytes.size}\r\n")
                    append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                    append("Pragma: no-cache\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(header.toByteArray(Charsets.US_ASCII))
                output.write(bytes)
                output.flush()
            }
        } catch (_: FileNotFoundException) {
            sendJson(output, 404, "Not Found", """{"error":"Recurso web não encontrado"}""")
        }
    }

    private fun sendJson(
        output: OutputStream,
        code: Int,
        reason: String,
        body: String,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun readJsonBody(input: InputStream, contentLength: Long): JSONObject? {
        if (contentLength <= 0 || contentLength > 512 * 1024) return null
        val buf = ByteArray(contentLength.toInt())
        var offset = 0
        while (offset < buf.size) {
            val read = input.read(buf, offset, buf.size - offset)
            if (read <= 0) break
            offset += read
        }
        return try {
            JSONObject(String(buf, 0, offset, Charsets.UTF_8))
        } catch (_: Throwable) {
            null
        }
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        var gotByte = false
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (gotByte) baos.toString(Charsets.UTF_8.name()).trimEnd('\r') else null
            }
            gotByte = true
            if (b == '\n'.code) {
                return baos.toString(Charsets.UTF_8.name()).trimEnd('\r')
            }
            baos.write(b)
            if (baos.size() > 16 * 1024) break
        }
        return baos.toString(Charsets.UTF_8.name()).trimEnd('\r')
    }

    private fun parseQueryString(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        query.split("&").forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = decodeUrlComponent(pair.substring(0, eq))
                val v = decodeUrlComponent(pair.substring(eq + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun decodeUrlComponent(s: String): String {
        return try {
            URLDecoder.decode(s, "UTF-8")
        } catch (_: Throwable) {
            s
        }
    }

    private fun entryToJson(entry: ServerFileEntry): JSONObject {
        return JSONObject().apply {
            put("path", entry.relativePath)
            put("name", entry.name)
            put("mimeType", entry.mimeType)
            put("isDirectory", entry.isDirectory)
            put("sizeBytes", entry.sizeBytes)
            put("lastModifiedMillis", entry.lastModifiedMillis)
            put("canWrite", entry.canWrite)
            put("category", entry.categoryHint.id)
        }
    }

    private fun guessWebAssetMime(path: String): String {
        val lower = path.lowercase()
        return when {
            lower.endsWith(".html") -> "text/html; charset=utf-8"
            lower.endsWith(".css") -> "text/css; charset=utf-8"
            lower.endsWith(".js") -> "application/javascript; charset=utf-8"
            lower.endsWith(".svg") -> "image/svg+xml"
            lower.endsWith(".png") -> "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
            lower.endsWith(".webp") -> "image/webp"
            lower.endsWith(".json") -> "application/json; charset=utf-8"
            else -> "application/octet-stream"
        }
    }
}

package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

class LocalStorageManager(private val context: Context) {

    val rootDir: File by lazy {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        File(base, "MultiServerRoot").apply {
            if (!exists()) mkdirs()
        }
    }

    init {
        ensureDefaultFolders()
    }

    fun ensureDefaultFolders() {
        listOf("Downloads", "Documentos", "Imagens", "Vídeos", "Áudios").forEach { name ->
            val dir = File(rootDir, name)
            if (!dir.exists()) dir.mkdirs()
        }
    }

    suspend fun listDirectory(
        relativePath: String = "",
        allowWrite: Boolean = true,
        searchQuery: String = ""
    ): Result<List<ServerFileEntry>> = withContext(Dispatchers.IO) {
        ensureDefaultFolders()
        val target = resolveSafeFile(relativePath)
            ?: return@withContext Result.failure(SecurityException("Caminho inválido"))
        if (!target.exists() || !target.isDirectory) {
            return@withContext Result.failure(IllegalArgumentException("Pasta não encontrada"))
        }

        val q = searchQuery.trim().lowercase()
        val children = target.listFiles()?.toList().orEmpty()
        val entries = children.mapNotNull { file ->
            if (file.name.startsWith(TEMP_UPLOAD_PREFIX)) return@mapNotNull null
            if (q.isNotEmpty() && !file.name.lowercase().contains(q)) return@mapNotNull null
            toEntry(file, allowWrite)
        }.sortedWith(compareByDescending<ServerFileEntry> { it.isDirectory }.thenBy { it.name.lowercase() })

        Result.success(entries)
    }

    suspend fun listByCategory(
        category: FolderCategory,
        allowWrite: Boolean = true,
        searchQuery: String = "",
        limit: Int = 200
    ): List<ServerFileEntry> = withContext(Dispatchers.IO) {
        ensureDefaultFolders()
        val q = searchQuery.trim().lowercase()
        val results = mutableListOf<ServerFileEntry>()

        fun walk(dir: File, depth: Int) {
            if (results.size >= limit || depth > 4) return
            val files = dir.listFiles() ?: return
            for (f in files) {
                if (results.size >= limit) break
                if (f.name.startsWith(TEMP_UPLOAD_PREFIX)) continue
                if (f.isDirectory) {
                    walk(f, depth + 1)
                } else {
                    val entry = toEntry(f, allowWrite)
                    val matchesCat = category == FolderCategory.ALL || entry.categoryHint == category ||
                        entry.relativePath.startsWith(category.folderName, ignoreCase = true)
                    val matchesQuery = q.isEmpty() || entry.name.lowercase().contains(q)
                    if (matchesCat && matchesQuery) {
                        results.add(entry)
                    }
                }
            }
        }

        walk(rootDir, 0)
        results.sortedByDescending { it.lastModifiedMillis }
    }

    suspend fun createFolder(parentRelativePath: String, name: String): Result<ServerFileEntry> =
        withContext(Dispatchers.IO) {
            val clean = sanitizeName(name)
                ?: return@withContext Result.failure(IllegalArgumentException("Nome de pasta inválido"))
            val parent = resolveSafeFile(parentRelativePath)
                ?: return@withContext Result.failure(SecurityException("Caminho inválido"))
            if (!parent.exists()) parent.mkdirs()
            val target = File(parent, clean)
            if (target.exists()) {
                return@withContext Result.failure(IllegalStateException("Já existe um item com esse nome"))
            }
            if (target.mkdirs()) {
                Result.success(toEntry(target, true))
            } else {
                Result.failure(IllegalStateException("Não foi possível criar a pasta"))
            }
        }

    suspend fun renameEntry(relativePath: String, newName: String): Result<ServerFileEntry> =
        withContext(Dispatchers.IO) {
            val clean = sanitizeName(newName)
                ?: return@withContext Result.failure(IllegalArgumentException("Nome inválido"))
            val target = resolveSafeFile(relativePath)
                ?: return@withContext Result.failure(SecurityException("Caminho inválido"))
            if (!target.exists() || target == rootDir) {
                return@withContext Result.failure(IllegalArgumentException("Item não encontrado"))
            }
            val dest = File(target.parentFile ?: rootDir, clean)
            if (dest.exists()) {
                return@withContext Result.failure(IllegalStateException("Já existe um item com esse nome"))
            }
            if (target.renameTo(dest)) {
                Result.success(toEntry(dest, true))
            } else {
                Result.failure(IllegalStateException("Falha ao renomear"))
            }
        }

    suspend fun deleteEntry(relativePath: String): Result<Unit> = withContext(Dispatchers.IO) {
        val target = resolveSafeFile(relativePath)
            ?: return@withContext Result.failure(SecurityException("Caminho inválido"))
        if (!target.exists() || target == rootDir) {
            return@withContext Result.failure(IllegalArgumentException("Item não pode ser excluído"))
        }
        val ok = if (target.isDirectory) target.deleteRecursively() else target.delete()
        if (ok) Result.success(Unit) else Result.failure(IllegalStateException("Falha ao excluir"))
    }

    suspend fun importDocumentUris(targetFolderPath: String, uris: List<Uri>): Result<Int> =
        withContext(Dispatchers.IO) {
            val destDir = resolveSafeFile(targetFolderPath)
                ?: return@withContext Result.failure(SecurityException("Pasta destino inválida"))
            if (!destDir.exists()) destDir.mkdirs()
            var imported = 0
            for (uri in uris) {
                val tempFile = File(destDir, "$TEMP_UPLOAD_PREFIX${java.util.UUID.randomUUID()}.part")
                try {
                    val rawName = queryDisplayName(uri) ?: buildFallbackName(uri)
                    val cleanName = ensureExtension(sanitizeName(rawName) ?: "arquivo", uri)
                    val copied = context.contentResolver.openInputStream(uri)?.use { input ->
                        java.io.BufferedOutputStream(FileOutputStream(tempFile), 64 * 1024).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                            output.flush()
                        }
                        true
                    } ?: false
                    if (copied) {
                        val destFile = uniqueTargetFile(destDir, cleanName)
                        if (tempFile.renameTo(destFile)) {
                            imported++
                        } else {
                            tempFile.delete()
                        }
                    } else {
                        tempFile.delete()
                    }
                } catch (_: Throwable) {
                    tempFile.delete()
                }
            }
            Result.success(imported)
        }

    fun prepareUploadSink(
        parentRelativePath: String,
        rawFileName: String
    ): com.example.server.MultipartStreamParser.PartSink? {
        val baseName = rawFileName.substringAfterLast('/').substringAfterLast('\\')
        val clean = sanitizeName(baseName) ?: return null
        val parent = resolveSafeFile(parentRelativePath) ?: return null
        if (!parent.exists()) parent.mkdirs()
        val tempFile = File(parent, "$TEMP_UPLOAD_PREFIX${java.util.UUID.randomUUID()}.part")
        val bufferedOut = java.io.BufferedOutputStream(FileOutputStream(tempFile), 64 * 1024)
        var finalized = false
        return object : com.example.server.MultipartStreamParser.PartSink {
            override val outputStream: OutputStream = bufferedOut

            override fun commit() {
                if (finalized) return
                finalized = true
                bufferedOut.flush()
                bufferedOut.close()
                synchronized(uploadLock) {
                    val destFile = uniqueTargetFile(parent, clean)
                    if (!tempFile.renameTo(destFile)) {
                        tempFile.delete()
                        throw java.io.IOException("Não foi possível salvar ${destFile.name}")
                    }
                }
            }

            override fun abort() {
                if (finalized) return
                finalized = true
                try {
                    bufferedOut.close()
                } catch (_: Throwable) {
                }
                tempFile.delete()
            }
        }
    }

    fun prepareUploadOutputStream(parentRelativePath: String, rawFileName: String): Pair<File, OutputStream>? {
        val baseName = rawFileName.substringAfterLast('/').substringAfterLast('\\')
        val clean = sanitizeName(baseName) ?: return null
        val parent = resolveSafeFile(parentRelativePath) ?: return null
        if (!parent.exists()) parent.mkdirs()
        val destFile = uniqueTargetFile(parent, clean)
        return destFile to FileOutputStream(destFile)
    }

    fun getFile(relativePath: String): File? {
        val f = resolveSafeFile(relativePath) ?: return null
        return if (f.exists() && f != rootDir && !f.name.startsWith(TEMP_UPLOAD_PREFIX)) f else null
    }

    fun getEntry(relativePath: String, allowWrite: Boolean = true): ServerFileEntry? {
        val f = getFile(relativePath) ?: return null
        return toEntry(f, allowWrite)
    }

    fun openInputStream(file: File): InputStream = FileInputStream(file)

    fun resolveSafeFile(relativePath: String): File? {
        val cleanRel = relativePath.trim().trimStart('/').replace('\\', '/')
        val rootCanon = rootDir.canonicalPath
        val target = if (cleanRel.isEmpty()) rootDir else File(rootDir, cleanRel)
        val targetCanon = target.canonicalPath
        if (targetCanon != rootCanon && !targetCanon.startsWith(rootCanon + File.separator)) {
            return null
        }
        return target
    }

    private fun uniqueTargetFile(dir: File, cleanName: String): File {
        var candidate = File(dir, cleanName)
        if (!candidate.exists()) return candidate
        val dot = cleanName.lastIndexOf('.')
        val stem = if (dot > 0) cleanName.substring(0, dot) else cleanName
        val ext = if (dot > 0) cleanName.substring(dot) else ""
        var counter = 1
        while (candidate.exists() && counter < 500) {
            candidate = File(dir, "${stem}_$counter$ext")
            counter++
        }
        return candidate
    }

    private fun toEntry(file: File, allowWrite: Boolean): ServerFileEntry {
        val rootCanon = rootDir.canonicalPath
        val rel = file.canonicalPath.removePrefix(rootCanon).trimStart(File.separatorChar).replace(File.separatorChar, '/')
        val mime = if (file.isDirectory) "inode/directory" else guessMimeType(file.name)
        return ServerFileEntry(
            relativePath = rel,
            name = file.name,
            mimeType = mime,
            isDirectory = file.isDirectory,
            sizeBytes = if (file.isDirectory) 0L else file.length(),
            lastModifiedMillis = file.lastModified(),
            canWrite = allowWrite,
            categoryHint = inferCategory(mime, file.name, rel)
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun sanitizeName(raw: String): String? {
        val trimmed = raw.trim().replace("/", "_").replace("\\", "_")
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return null
        return trimmed
    }

    private fun inferCategory(mime: String, name: String, relPath: String): FolderCategory {
        val lowerName = name.lowercase()
        val ext = lowerName.substringAfterLast('.', "")
        val top = relPath.substringBefore('/').lowercase()
        return when {
            mime.startsWith("image/") || ext in listOf("jpg", "jpeg", "png", "webp", "gif", "svg") -> FolderCategory.IMAGES
            mime.startsWith("video/") || ext in listOf("mp4", "mkv", "webm", "avi", "mov") -> FolderCategory.VIDEOS
            mime.startsWith("audio/") || ext in listOf("mp3", "wav", "ogg", "m4a", "flac", "aac") -> FolderCategory.AUDIO
            mime.startsWith("text/") || mime == "application/pdf" || ext in listOf("pdf", "txt", "md", "json", "xml", "csv", "doc", "docx") -> FolderCategory.DOCUMENTS
            top == "downloads" -> FolderCategory.DOWNLOADS
            top == "documentos" -> FolderCategory.DOCUMENTS
            top == "imagens" -> FolderCategory.IMAGES
            top == "vídeos" || top == "videos" -> FolderCategory.VIDEOS
            top == "áudios" || top == "audios" -> FolderCategory.AUDIO
            else -> FolderCategory.DOWNLOADS
        }
    }

    private fun buildFallbackName(uri: Uri): String {
        val ext = context.contentResolver.getType(uri)
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?.takeIf { it.isNotBlank() }
        return if (ext != null) "arquivo_${System.currentTimeMillis()}.$ext" else "arquivo_${System.currentTimeMillis()}"
    }

    private fun ensureExtension(cleanName: String, uri: Uri): String {
        if (cleanName.contains('.') && cleanName.substringAfterLast('.').isNotBlank()) return cleanName
        val ext = context.contentResolver.getType(uri)
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?.takeIf { it.isNotBlank() }
        return if (ext != null) "$cleanName.$ext" else cleanName
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return "application/octet-stream"
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "json" -> "application/json"
            "md" -> "text/markdown"
            "webp" -> "image/webp"
            "mp3" -> "audio/mpeg"
            "mp4" -> "video/mp4"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "log" -> "text/plain"
            else -> "application/octet-stream"
        }
    }

    companion object {
        private const val TEMP_UPLOAD_PREFIX = ".ms_tmp_"
        private val uploadLock = Any()
    }
}

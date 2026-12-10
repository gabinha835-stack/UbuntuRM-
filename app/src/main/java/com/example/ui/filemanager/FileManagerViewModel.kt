package com.example.ui.filemanager

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FolderCategory
import com.example.data.ServerFileEntry
import com.example.server.ServerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class FileManagerUiState(
    val selectedCategory: FolderCategory? = null,
    val currentPath: String = "",
    val entries: List<ServerFileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = ServerController.get(application)
    private val storage = controller.storageManager

    private val _uiState = MutableStateFlow(FileManagerUiState())
    val uiState: StateFlow<FileManagerUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        val cat = _uiState.value.selectedCategory
        if (cat != null) {
            loadCategory(cat)
        } else {
            loadDirectory(_uiState.value.currentPath)
        }
    }

    fun openFolder(entry: ServerFileEntry) {
        if (!entry.isDirectory) return
        _uiState.value = _uiState.value.copy(
            selectedCategory = null,
            currentPath = entry.relativePath
        )
        loadDirectory(entry.relativePath)
    }

    fun navigateUp(): Boolean {
        if (_uiState.value.selectedCategory != null) {
            _uiState.value = _uiState.value.copy(selectedCategory = null, currentPath = "")
            loadDirectory("")
            return true
        }
        val path = _uiState.value.currentPath
        if (path.isNotEmpty()) {
            val parent = path.substringBeforeLast('/', "")
            _uiState.value = _uiState.value.copy(currentPath = parent)
            loadDirectory(parent)
            return true
        }
        return false
    }

    fun selectCategory(category: FolderCategory?) {
        if (category == null) {
            _uiState.value = _uiState.value.copy(selectedCategory = null, currentPath = "")
            loadDirectory("")
        } else {
            _uiState.value = _uiState.value.copy(selectedCategory = category, currentPath = "")
            loadCategory(category)
        }
    }

    fun createFolder(name: String, onDone: (String) -> Unit) {
        val parentPath = _uiState.value.currentPath
        viewModelScope.launch {
            storage.createFolder(parentPath, name).fold(
                onSuccess = {
                    refresh()
                    onDone("Pasta \"$name\" criada.")
                },
                onFailure = { err ->
                    onDone("Erro: ${err.message}")
                }
            )
        }
    }

    fun renameEntry(entry: ServerFileEntry, newName: String, onDone: (String) -> Unit) {
        viewModelScope.launch {
            storage.renameEntry(entry.relativePath, newName).fold(
                onSuccess = {
                    refresh()
                    onDone("Renomeado para \"$newName\".")
                },
                onFailure = { err ->
                    onDone("Erro ao renomear: ${err.message}")
                }
            )
        }
    }

    fun deleteEntry(entry: ServerFileEntry, onDone: (String) -> Unit) {
        viewModelScope.launch {
            storage.deleteEntry(entry.relativePath).fold(
                onSuccess = {
                    refresh()
                    onDone("\"${entry.name}\" excluído.")
                },
                onFailure = { err ->
                    onDone("Erro ao excluir: ${err.message}")
                }
            )
        }
    }

    fun importFiles(uris: List<Uri>, onDone: (String) -> Unit) {
        if (uris.isEmpty()) return
        val targetPath = when {
            _uiState.value.currentPath.isNotBlank() -> _uiState.value.currentPath
            _uiState.value.selectedCategory != null && _uiState.value.selectedCategory != FolderCategory.ALL ->
                _uiState.value.selectedCategory!!.folderName
            else -> "Downloads"
        }
        viewModelScope.launch {
            storage.importDocumentUris(targetPath, uris).fold(
                onSuccess = { count ->
                    refresh()
                    onDone("$count arquivo(s) importado(s) para $targetPath.")
                },
                onFailure = { err ->
                    onDone("Erro ao importar: ${err.message}")
                }
            )
        }
    }

    fun getLocalFile(entry: ServerFileEntry): File? = storage.getFile(entry.relativePath)

    suspend fun readTextPreview(file: File): String = withContext(Dispatchers.IO) {
        try {
            file.bufferedReader().use { reader ->
                val buf = CharArray(32768)
                val count = reader.read(buf)
                if (count > 0) String(buf, 0, count) else "(Arquivo vazio)"
            }
        } catch (t: Throwable) {
            "Erro ao ler arquivo: ${t.message}"
        }
    }

    private fun loadDirectory(path: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            storage.listDirectory(path, allowWrite = true).fold(
                onSuccess = { list ->
                    _uiState.value = _uiState.value.copy(entries = list, isLoading = false)
                },
                onFailure = { err ->
                    _uiState.value = _uiState.value.copy(
                        entries = emptyList(),
                        isLoading = false,
                        errorMessage = err.message
                    )
                }
            )
        }
    }

    private fun loadCategory(category: FolderCategory) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            val list = storage.listByCategory(category, allowWrite = true)
            _uiState.value = _uiState.value.copy(entries = list, isLoading = false)
        }
    }
}

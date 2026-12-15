package com.webapp.manager.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.webapp.manager.WebAppManagerApplication
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.model.UserAgentPreset
import com.webapp.manager.script.ScriptDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class EditorState(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val url: String = "",
    val userAgent: String = UserAgentPreset.ANDROID_CHROME.value,
    val zoom: Int = 100,
    val immersive: Boolean = false,
    val statusBarColor: String = "#3F51B5",
    val navigationBarColor: String = "#000000",
    val scripts: List<ScriptConfig> = emptyList(),
    val scriptMenuEnabled: Boolean = true,
    val isolatedProfile: Boolean = false,
    val icon: String = "",
    val createdTime: Long = System.currentTimeMillis(),
    val isNew: Boolean = true,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val downloadingScript: Boolean = false,
    val error: String? = null,
    val scriptError: String? = null,
    val saved: Boolean = false,
)

class WebAppEditorViewModel(
    application: Application,
    private val webAppId: String?,
) : AndroidViewModel(application) {
    private val repository = (application as WebAppManagerApplication).repository
    private val _state = MutableStateFlow(EditorState(loading = webAppId != null))
    val state: StateFlow<EditorState> = _state.asStateFlow()

    init {
        if (webAppId != null) viewModelScope.launch {
            val app = repository.observe(webAppId).first()
            _state.value = app?.toEditorState() ?: EditorState(error = "找不到网页应用")
        }
    }

    fun updateName(value: String) = edit { copy(name = value) }
    fun updateUrl(value: String) = edit { copy(url = value) }
    fun updateUserAgent(value: String) = edit { copy(userAgent = value) }
    fun updateZoom(value: Int) = edit { copy(zoom = value) }
    fun updateImmersive(value: Boolean) = edit { copy(immersive = value) }
    fun updateStatusColor(value: String) = edit { copy(statusBarColor = value) }
    fun updateNavigationColor(value: String) = edit { copy(navigationBarColor = value) }
    fun updateIsolation(value: Boolean) = edit { copy(isolatedProfile = value) }
    fun updateIcon(value: String) = edit { copy(icon = value) }
    fun updateScriptMenuEnabled(value: Boolean) = edit { copy(scriptMenuEnabled = value) }

    fun addScript(name: String, content: String, sourceUrl: String = "") = edit {
        val next = ScriptConfig(UUID.randomUUID().toString(), name, content, order = scripts.size, sourceUrl = sourceUrl)
        copy(scripts = scripts + next)
    }

    fun clearScriptError() = _state.update { it.copy(scriptError = null) }

    fun addScriptFromUrl(url: String, onComplete: (Boolean) -> Unit) {
        if (_state.value.downloadingScript) return
        val sourceUrl = url.trim()
        viewModelScope.launch {
            _state.update { it.copy(downloadingScript = true, scriptError = null) }
            runCatching { withContext(Dispatchers.IO) { ScriptDownloader.download(sourceUrl) } }
                .onSuccess { downloaded ->
                    _state.update {
                        it.copy(
                            scripts = it.scripts + ScriptConfig(
                                UUID.randomUUID().toString(),
                                downloaded.name,
                                downloaded.content,
                                order = it.scripts.size,
                                sourceUrl = sourceUrl,
                            ),
                            downloadingScript = false,
                            scriptError = null,
                            error = null,
                            saved = false,
                        )
                    }
                    onComplete(true)
                }
                .onFailure { failure ->
                    _state.update {
                        it.copy(downloadingScript = false, scriptError = failure.message ?: "脚本下载失败")
                    }
                    onComplete(false)
                }
        }
    }

    fun updateScriptFromUrl(script: ScriptConfig, onComplete: (Boolean) -> Unit) {
        if (_state.value.downloadingScript || script.sourceUrl.isBlank()) return
        val sourceUrl = script.sourceUrl.trim()
        viewModelScope.launch {
            _state.update { it.copy(downloadingScript = true, scriptError = null) }
            runCatching { withContext(Dispatchers.IO) { ScriptDownloader.download(sourceUrl) } }
                .onSuccess { downloaded ->
                    _state.update { current ->
                        current.copy(
                            scripts = current.scripts.map {
                                if (it.id == script.id) it.copy(content = downloaded.content, sourceUrl = sourceUrl) else it
                            },
                            downloadingScript = false,
                            scriptError = null,
                            error = null,
                            saved = false,
                        )
                    }
                    onComplete(true)
                }
                .onFailure { failure ->
                    _state.update {
                        it.copy(downloadingScript = false, scriptError = failure.message ?: "脚本更新失败")
                    }
                    onComplete(false)
                }
        }
    }

    fun editScript(script: ScriptConfig) = edit {
        copy(scripts = scripts.map { if (it.id == script.id) script else it }.reindex())
    }

    fun deleteScript(id: String) = edit { copy(scripts = scripts.filterNot { it.id == id }.reindex()) }
    fun moveScript(id: String, offset: Int) = edit {
        val mutable = scripts.sortedBy { it.order }.toMutableList()
        val from = mutable.indexOfFirst { it.id == id }
        val to = (from + offset).coerceIn(0, mutable.lastIndex)
        if (from >= 0 && from != to) mutable.add(to, mutable.removeAt(from))
        copy(scripts = mutable.reindex())
    }

    fun save() {
        val current = _state.value
        if (current.saving || current.loading) return
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null) }
            runCatching { repository.save(current.toEntity()) }
                .onSuccess { _state.update { it.copy(saving = false, saved = true) } }
                .onFailure { error -> _state.update { it.copy(saving = false, error = error.message ?: "保存失败") } }
        }
    }

    private fun edit(block: EditorState.() -> EditorState) = _state.update {
        it.block().copy(error = null, scriptError = null, saved = false)
    }

}

private fun List<ScriptConfig>.reindex() = mapIndexed { index, script -> script.copy(order = index) }

private fun WebAppEntity.toEditorState() = EditorState(
    id = id,
    name = name,
    url = url,
    userAgent = userAgent,
    zoom = zoom,
    immersive = immersive,
    statusBarColor = statusBarColor,
    navigationBarColor = navigationBarColor,
    scripts = scripts.sortedBy { it.order },
    scriptMenuEnabled = scriptMenuEnabled,
    isolatedProfile = isolatedProfile,
    icon = icon,
    createdTime = createdTime,
    isNew = false,
)

private fun EditorState.toEntity() = WebAppEntity(
    id, name.trim(), url.trim(), userAgent, zoom, immersive, statusBarColor,
    navigationBarColor, scripts.reindex(), icon, createdTime, scriptMenuEnabled, isolatedProfile,
)

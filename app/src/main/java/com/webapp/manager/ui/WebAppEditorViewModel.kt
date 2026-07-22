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
    val icon: String = "",
    val createdTime: Long = System.currentTimeMillis(),
    val isNew: Boolean = true,
    val loading: Boolean = false,
    val saving: Boolean = false,
    val downloadingScript: Boolean = false,
    val error: String? = null,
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
    fun updateIcon(value: String) = edit { copy(icon = value) }
    fun updateScriptMenuEnabled(value: Boolean) = edit { copy(scriptMenuEnabled = value) }

    fun addScript(name: String, content: String) = edit {
        val next = ScriptConfig(UUID.randomUUID().toString(), name, content, order = scripts.size)
        copy(scripts = scripts + next)
    }

    fun addScriptFromUrl(url: String, onComplete: (Boolean) -> Unit) {
        if (_state.value.downloadingScript) return
        viewModelScope.launch {
            _state.update { it.copy(downloadingScript = true, error = null) }
            runCatching { withContext(Dispatchers.IO) { ScriptDownloader.download(url) } }
                .onSuccess { downloaded ->
                    addScript(downloaded.name, downloaded.content)
                    _state.update { it.copy(downloadingScript = false) }
                    onComplete(true)
                }
                .onFailure { failure ->
                    _state.update {
                        it.copy(downloadingScript = false, error = failure.message ?: "脚本下载失败")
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
        val normalizedUrl = current.url.trim().let {
            if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it"
        }
        if (current.name.isBlank()) {
            _state.update { it.copy(error = "名称不能为空") }
            return
        }
        if (!android.util.Patterns.WEB_URL.matcher(normalizedUrl).matches()) {
            _state.update { it.copy(error = "请输入有效网址") }
            return
        }
        if (!COLOR_REGEX.matches(current.statusBarColor) || !COLOR_REGEX.matches(current.navigationBarColor)) {
            _state.update { it.copy(error = "颜色格式应为 #RRGGBB") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(saving = true, error = null, url = normalizedUrl) }
            runCatching { repository.save(_state.value.toEntity()) }
                .onSuccess { _state.update { it.copy(saving = false, saved = true) } }
                .onFailure { error -> _state.update { it.copy(saving = false, error = error.message ?: "保存失败") } }
        }
    }

    private fun edit(block: EditorState.() -> EditorState) = _state.update {
        it.block().copy(error = null, saved = false)
    }

    companion object { private val COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$") }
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
    icon = icon,
    createdTime = createdTime,
    isNew = false,
)

private fun EditorState.toEntity() = WebAppEntity(
    id, name.trim(), url.trim(), userAgent, zoom, immersive, statusBarColor,
    navigationBarColor, scripts.reindex(), icon, createdTime, scriptMenuEnabled,
)

package com.webapp.manager.ui

import android.app.Application
import android.net.Uri
import com.webapp.manager.webview.BrowserProfiles
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.webapp.manager.WebAppManagerApplication
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.data.WebAppConfigTransfer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class WebAppListViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as WebAppManagerApplication).repository
    private val transfer = WebAppConfigTransfer(application.contentResolver)
    val webApps = repository.webApps.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    init {
        BrowserProfiles.retryPending(application)
        viewModelScope.launch { repository.refreshMissingIcons() }
    }

    fun delete(webApp: WebAppEntity) {
        viewModelScope.launch {
            runCatching { repository.delete(webApp) }
                .onSuccess { BrowserProfiles.remove(getApplication(), webApp.id) }
                .onFailure { _message.value = it.message ?: "删除失败" }
        }
    }

    fun export(webApp: WebAppEntity, destination: Uri) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { transfer.export(webApp, destination) } }
                .onSuccess { _message.value = "已导出 ${webApp.name}" }
                .onFailure { _message.value = it.message ?: "导出失败" }
        }
    }

    fun import(source: Uri) {
        viewModelScope.launch {
            runCatching {
                val app = withContext(Dispatchers.IO) { transfer.import(source) }
                repository.save(app)
                app
            }.onSuccess {
                _message.value = "已导入 ${it.name}" + if (it.scripts.isEmpty()) "" else "，脚本已关闭，请检查后启用"
            }
                .onFailure { _message.value = it.message ?: "导入失败" }
        }
    }

    fun consumeMessage() { _message.value = null }
}

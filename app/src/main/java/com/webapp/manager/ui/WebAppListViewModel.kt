package com.webapp.manager.ui

import android.app.Application
import android.net.Uri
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

class WebAppListViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as WebAppManagerApplication).repository
    private val transfer = WebAppConfigTransfer(application.contentResolver)
    val webApps = repository.webApps.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    init {
        viewModelScope.launch { repository.refreshMissingIcons() }
    }

    fun delete(webApp: WebAppEntity) {
        viewModelScope.launch { repository.delete(webApp) }
    }

    fun export(webApp: WebAppEntity, destination: Uri) {
        viewModelScope.launch {
            runCatching { transfer.export(webApp, destination) }
                .onSuccess { _message.value = "已导出 ${webApp.name}" }
                .onFailure { _message.value = it.message ?: "导出失败" }
        }
    }

    fun import(source: Uri) {
        viewModelScope.launch {
            runCatching { transfer.import(source) }
                .onSuccess { repository.save(it); _message.value = "已导入 ${it.name}" }
                .onFailure { _message.value = it.message ?: "导入失败" }
        }
    }

    fun consumeMessage() { _message.value = null }
}

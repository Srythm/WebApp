package com.webapp.manager.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider

class WebAppEditorViewModelFactory(
    private val application: Application,
    private val id: String?,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        WebAppEditorViewModel(application, id) as T
}

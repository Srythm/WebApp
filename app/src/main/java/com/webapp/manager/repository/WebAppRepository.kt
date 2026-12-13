package com.webapp.manager.repository

import com.webapp.manager.data.WebAppDao
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.data.validated
import com.webapp.manager.script.ScriptManager
import com.webapp.manager.icon.WebAppIconManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class WebAppRepository(
    private val dao: WebAppDao,
    private val scriptManager: ScriptManager,
    private val iconManager: WebAppIconManager,
) {
    private val iconScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val webApps: Flow<List<WebAppEntity>> = dao.observeAll()
    fun observe(id: String): Flow<WebAppEntity?> = dao.observeById(id)
    suspend fun get(id: String): WebAppEntity? = dao.getById(id)

    suspend fun save(input: WebAppEntity) = withContext(Dispatchers.IO) {
        val webApp = input.validated()
        val previous = dao.getById(webApp.id)
        val saved = if (previous != null && previous.url != webApp.url && previous.icon == webApp.icon) {
            webApp.copy(icon = "")
        } else webApp
        dao.upsert(saved)
        if (previous != null && previous.icon != saved.icon) iconManager.delete(previous)
        // Room is the source of truth. Remove legacy file mirrors on edit.
        scriptManager.deleteAll(saved.id)
        iconScope.launch { refreshIcon(saved) }
        Unit
    }

    suspend fun delete(webApp: WebAppEntity) = withContext(Dispatchers.IO) {
        dao.delete(webApp)
        scriptManager.deleteAll(webApp.id)
        iconManager.delete(webApp)
    }

    suspend fun refreshMissingIcons() = withContext(Dispatchers.IO) {
        dao.getAll().forEach { refreshIcon(it) }
    }

    private suspend fun refreshIcon(app: WebAppEntity) {
        try {
            val refreshed = iconManager.ensureIcon(app)
            if (refreshed.icon == app.icon) return
            if (dao.updateIconIfUnchanged(app.id, app.url, app.icon, refreshed.icon) == 0) {
                iconManager.delete(refreshed)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("WebAppIcons", "Failed to refresh icon", error)
        }
    }
}

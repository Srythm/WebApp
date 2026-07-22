package com.webapp.manager.repository

import com.webapp.manager.data.WebAppDao
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.script.ScriptManager
import com.webapp.manager.icon.WebAppIconManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class WebAppRepository(
    private val dao: WebAppDao,
    private val scriptManager: ScriptManager,
    private val iconManager: WebAppIconManager,
) {
    val webApps: Flow<List<WebAppEntity>> = dao.observeAll()
    fun observe(id: String): Flow<WebAppEntity?> = dao.observeById(id)
    suspend fun get(id: String): WebAppEntity? = dao.getById(id)

    suspend fun save(webApp: WebAppEntity) = withContext(Dispatchers.IO) {
        val savedApp = iconManager.ensureIcon(webApp)
        dao.upsert(savedApp)
        scriptManager.sync(savedApp.id, savedApp.scripts)
    }

    suspend fun delete(webApp: WebAppEntity) = withContext(Dispatchers.IO) {
        dao.delete(webApp)
        scriptManager.deleteAll(webApp.id)
        iconManager.delete(webApp)
    }

    suspend fun refreshMissingIcons() = withContext(Dispatchers.IO) {
        dao.getAll().forEach { webApp ->
            val refreshed = iconManager.ensureIcon(webApp)
            if (refreshed.icon != webApp.icon) dao.upsert(refreshed)
        }
    }
}

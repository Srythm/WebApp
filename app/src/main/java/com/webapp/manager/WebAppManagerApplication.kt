package com.webapp.manager

import android.app.Application
import com.webapp.manager.data.AppDatabase
import com.webapp.manager.repository.WebAppRepository
import com.webapp.manager.script.ScriptManager
import com.webapp.manager.icon.WebAppIconManager

class WebAppManagerApplication : Application() {
    val repository: WebAppRepository by lazy {
        WebAppRepository(
            AppDatabase.getInstance(this).webAppDao(),
            ScriptManager(this),
            WebAppIconManager(this),
        )
    }
}

package com.webapp.manager.script

import android.content.Context
import java.io.File

class ScriptManager(context: Context) {
    private val scriptsRoot = File(context.filesDir, "scripts")

    fun deleteAll(appId: String) {
        if (appId.matches(Regex("[A-Za-z0-9_-]+"))) File(scriptsRoot, "app_$appId").deleteRecursively()
    }
}

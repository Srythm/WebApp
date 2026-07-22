package com.webapp.manager.script

import android.content.Context
import com.webapp.manager.model.ScriptConfig
import java.io.File

class ScriptManager(context: Context) {
    private val scriptsRoot = File(context.filesDir, "scripts")

    fun sync(appId: String, scripts: List<ScriptConfig>) {
        val appDirectory = File(scriptsRoot, "app_$appId").apply { mkdirs() }
        val activeFiles = scripts.map { "${it.order}_${safeName(it.id)}.js" }.toSet()
        appDirectory.listFiles()?.filter { it.name !in activeFiles }?.forEach { it.delete() }
        scripts.forEach { script ->
            File(appDirectory, "${script.order}_${safeName(script.id)}.js").writeText(script.content)
        }
    }

    fun deleteAll(appId: String) {
        File(scriptsRoot, "app_$appId").deleteRecursively()
    }

    private fun safeName(value: String): String = value.replace(Regex("[^A-Za-z0-9_-]"), "_")
}

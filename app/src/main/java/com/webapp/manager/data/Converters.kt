package com.webapp.manager.data

import androidx.room.TypeConverter
import com.webapp.manager.model.ScriptConfig
import org.json.JSONArray
import org.json.JSONObject

class Converters {
    @TypeConverter
    fun scriptsToJson(scripts: List<ScriptConfig>): String = JSONArray().apply {
        scripts.sortedBy { it.order }.forEach { script ->
            put(JSONObject().apply {
                put("id", script.id)
                put("name", script.name)
                put("content", script.content)
                put("enabled", script.enabled)
                put("order", script.order)
                if (script.sourceUrl.isNotEmpty()) put("sourceUrl", script.sourceUrl)
            })
        }
    }.toString()

    @TypeConverter
    fun jsonToScripts(json: String): List<ScriptConfig> = runCatching { parseScripts(json) }.getOrDefault(emptyList())

    fun parseScripts(json: String): List<ScriptConfig> {
        val array = JSONArray(json)
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            ScriptConfig(
                id = item.getString("id"),
                name = item.getString("name"),
                content = item.getString("content"),
                enabled = item.optBoolean("enabled", true),
                order = item.optInt("order", index),
                sourceUrl = item.optString("sourceUrl", ""),
            )
        }.sortedBy { it.order }
    }
}

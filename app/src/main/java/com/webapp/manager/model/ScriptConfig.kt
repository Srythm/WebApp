package com.webapp.manager.model

data class ScriptConfig(
    val id: String,
    val name: String,
    val content: String,
    val enabled: Boolean = true,
    val order: Int = 0,
    val sourceUrl: String = "",
)

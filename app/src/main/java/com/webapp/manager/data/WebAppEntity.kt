package com.webapp.manager.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.model.ScreenMode

@Entity(tableName = "web_apps")
data class WebAppEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    @ColumnInfo(name = "ua") val userAgent: String,
    val zoom: Int,
    val immersive: Boolean,
    @ColumnInfo(name = "status_color") val statusBarColor: String,
    @ColumnInfo(name = "navigation_color") val navigationBarColor: String,
    val scripts: List<ScriptConfig>,
    val icon: String,
    @ColumnInfo(name = "created_time") val createdTime: Long,
    @ColumnInfo(name = "script_menu_enabled", defaultValue = "1") val scriptMenuEnabled: Boolean = true,
    @ColumnInfo(name = "isolated_profile", defaultValue = "0") val isolatedProfile: Boolean = false,
    @ColumnInfo(name = "screen_mode", defaultValue = "'FULLSCREEN'") val screenMode: ScreenMode = ScreenMode.FULLSCREEN,
)

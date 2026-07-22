package com.webapp.manager.model

enum class UserAgentPreset(val label: String, val value: String) {
    ANDROID_CHROME(
        "Android Chrome",
        "Mozilla/5.0 (Linux; Android 16) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0 Mobile Safari/537.36",
    ),
    WINDOWS_CHROME(
        "Windows Chrome",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/138.0 Safari/537.36",
    ),
    IPHONE_SAFARI(
        "iPhone Safari",
        "Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1",
    ),
    CUSTOM("自定义 UA", "");

    companion object {
        fun fromValue(value: String): UserAgentPreset = entries.firstOrNull {
            it != CUSTOM && it.value == value
        } ?: CUSTOM
    }
}

package com.webapp.manager.model

enum class ScreenMode(val label: String, val description: String) {
    SYSTEM("跟随系统", "应用不额外请求常亮。"),
    SMART("智能常亮", "全屏视频暂停 30 秒或缓冲 60 秒后恢复系统息屏，结束时立即恢复。无法识别视频的全屏页面保持常亮。"),
    FULLSCREEN("全屏常亮", "网页进入全屏后保持常亮，退出时恢复系统息屏。"),
    ALWAYS("始终常亮", "此应用可见时保持常亮，包括画中画。长时间使用会增加耗电。"),
}

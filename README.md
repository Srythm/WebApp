# WebApp Manager

WebApp Manager 是一个面向 Android 的本地 Web 应用管理器。它可以把网站保存为相互独立的 Web 应用，分别配置显示方式、浏览器标识和用户脚本，并为每个应用创建带网站图标的桌面快捷方式。

## 主要功能

- 创建、编辑、删除和导入导出 Web 应用配置
- 自动获取并缓存网站图标，在管理列表、桌面快捷方式和系统最近任务中使用
- 各 Web 应用以独立文档任务运行，与管理器及其他应用分别显示
- 自定义 User-Agent、页面缩放比例、状态栏颜色和导航栏颜色
- 支持沉浸模式，并保留系统返回导航和 WebView 页面状态
- 手动填写用户脚本，或通过 HTTP(S) 链接下载脚本
- 调整脚本顺序、启用或禁用单个脚本
- 单独控制 Web 应用中的“脚本”悬浮菜单
- 支持 `document-start`、`document-end`、`@require` 及常用 `GM_*` 接口

## 环境要求

- Android Studio 或命令行 Android SDK
- JDK 17
- Android SDK 36
- 最低支持 Android 8.0（API 26）

首次构建前，在项目根目录创建 `local.properties` 并配置 Android SDK 路径。该文件只属于本机环境，不会提交到 Git。

```properties
sdk.dir=C\:\\Users\\your-name\\AppData\\Local\\Android\\Sdk
```

## 构建与安装

在 PowerShell 中执行：

```powershell
.\gradlew.bat assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

## 使用方法

1. 在管理器首页新建 Web 应用，填写名称和网址。
2. 根据需要设置 User-Agent、缩放、沉浸模式和系统栏颜色。
3. 在脚本区域直接粘贴脚本内容，或输入脚本链接下载。
4. 保存后从列表启动应用；需要桌面入口时，使用对应条目的快捷方式功能。
5. 如果不希望应用内显示“脚本”悬浮菜单，可在编辑页面关闭相应开关。

## 项目结构

```text
app/src/main/java/com/webapp/manager/
├── data/        Room 数据库、实体、迁移和配置传输
├── icon/        网站图标获取与缓存
├── model/       用户脚本与 User-Agent 模型
├── repository/  数据访问封装
├── script/      脚本下载、解析、依赖处理和运行环境
├── shortcut/    Android 桌面快捷方式
├── ui/          Jetpack Compose 管理界面与 ViewModel
└── webview/     WebView 配置、缩放和脚本注入
```

应用使用 Kotlin、Jetpack Compose、AndroidX WebKit、Room、Coroutines 和 Material 3 构建。Room schema 保存在 `app/schemas`，用于记录和校验数据库版本变化。

## 安全说明

下载的用户脚本会在目标网页中执行，并可访问页面内容。请只添加来源可信且内容经过检查的脚本。脚本链接和 `@require` 依赖目前仅接受 HTTP(S) 地址。

## 测试

运行本地单元测试：

```powershell
.\gradlew.bat testDebugUnitTest
```

## 许可证

本项目采用 [GNU General Public License v3.0](LICENSE)（仅限第 3 版）授权。

# WebApp Manager

WebApp Manager 是一个面向 Android 的本地 Web 应用管理器。它可以把网站保存为相互独立的 Web 应用，分别配置显示方式、浏览器标识和用户脚本，并为每个应用创建带网站图标的桌面快捷方式。

## 1.2.1 脚本编辑与图标

- 较长脚本在编辑弹窗中分段显示和编辑，优先在换行处切分，保存时按原样拼接且不插入额外换行；粘贴大段内容会自动重新分段。弹窗提供上一段、下一段和滑块跳转。
- 通过链接添加的脚本会记住来源地址，并可在编辑弹窗中点击“更新”重新下载正文。更新保留自定义名称、启用状态、顺序和脚本标识；请求不使用缓存，失败原因显示在弹窗内。
- 启动器图标改为自适应分层图标，保留原有蓝底白色浏览器窗口设计。背景层、前景层与单色主题层分别提供，适配系统裁切形状，并在支持的系统中提供单色主题图标。

## 1.2.0 网页操作

- 网页请求全屏时临时隐藏系统栏。可通过网页控件或系统返回键退出，恢复原先的普通或沉浸布局。全屏横向视频会请求横屏，系统和设备可限制旋转。
- 长按网页空白处或按菜单键，可分享链接、打印、保存 PDF、刷新页面、开启本页后台播放，支持的设备还可进入画中画。后台播放选项仅对当前页面有效，网页暂停策略和系统进程回收仍可能中断播放。
- 文件上传支持单选、多选及图片拍照。普通下载通过 HTTP(S) GET 获取，使用对应浏览环境的 Cookie。Blob 和内嵌数据由当前页面读取并分块保存。请保持页面打开，下载失败时检查目标位置是否留有不完整的文件。POST 生成的附件、已撤销的 Blob 地址及跨域框架中的文件可能无法下载。
- 用户点击可以打开一个子窗口，沿用原应用的 WebView Profile。窗口可自行关闭，也可使用顶部关闭按钮。电话、短信、邮件、地图和已支持的第三方应用协议会先请求确认。自动弹窗和未识别协议会被拦截。
- 网站请求摄像头、录音或大致位置时，仅接受当前 HTTPS 页面同源的申请。应用会显示来源并请求本次许可，必要时还会显示系统授权弹窗。
- 在兼容的内核上为应用起始 HTTPS 来源提供基础网页通知。页面可在用户点击后调用 `Notification.requestPermission()`，获准后在前台用 `new Notification(title, {body})` 发送。权限不跨文档保存，不提供后台 Web Push。
- 加载失败时点击提示重试，长按关闭提示。渲染进程异常后可重新打开应用首页，无法保证恢复未保存的数据。
- 单页应用路由变化会重新检查尚未执行的脚本，每个脚本在同一文档内最多启动一次。已执行脚本不会在离开匹配路径后自动卸载。`GM_addValueChangeListener` 和 `GM_removeValueChangeListener` 支持监听和移除监听。

## 1.1.0 升级说明

- 首页支持按名称或网址搜索，管理界面跟随系统深色模式。快捷方式、导出和删除位于每张卡片的更多菜单。
- 编辑页可选“独立登录环境”。启用后重新打开应用，每个应用使用独立 WebView Profile。旧配置默认继续使用共享环境。切换环境不会迁移或删除原会话。设备不支持独立环境时，已启用隔离的应用会提示并停止启动。
- 删除应用时会尝试清理独立环境。如果该环境仍在使用，下次冷启动管理器时重试。共享环境的数据保留。
- 图标在后台下载，下载结果只更新对应记录的图标字段。Room 保存脚本正文，编辑保存时清理旧版重复的脚本文件。
- 旧版 GM 设置可能由多个脚本共用。新版按应用和脚本分别存储，保留旧键但不自动复制，部分脚本需要重新设置。

## 主要功能

- 创建、编辑、删除和导入导出 Web 应用配置
- 自动获取并缓存网站图标，在管理列表、桌面快捷方式和系统最近任务中使用
- 各 Web 应用以独立文档任务运行，与管理器及其他应用分别显示
- 自定义 User-Agent、页面缩放比例、状态栏颜色和导航栏颜色
- 沉浸模式让网页延伸至透明的状态栏和导航栏下方，两栏保持可见。关闭后恢复系统栏背景色和网页边距。
- 手动填写用户脚本，或通过 HTTP(S) 链接下载脚本
- 链接添加的脚本会记住来源地址，可在编辑弹窗中从原链接更新
- 较长脚本在编辑弹窗中分段显示和编辑，保存时按原样拼接且不插入额外换行
- 启动器使用自适应分层图标，并在支持的系统中提供单色主题图标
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
3. 在脚本区域直接粘贴脚本内容，或输入脚本链接下载；链接添加的脚本可在编辑弹窗中点击“更新”重新下载正文。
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

## 配置和脚本

- 配置仍使用版本 1 的 JSON 格式，新增可选的 `isolated_profile`，脚本条目可带可选的 `sourceUrl` 记录来源链接（仅接受 HTTP(S)）。导出不包含登录数据、本机图标路径、GM 设置和下载的依赖。导入后重新获取网站图标，所有导入脚本默认关闭。
- 配置文件最大 8 MiB。每个应用的脚本 JSON 合计上限为 1.5 MiB，名称、网址、UA 和图标路径合计上限为 64 KiB。超过限制时会提示错误，不会截断保存。
- 未声明 `@match` 或 `@include` 的脚本仅在与起始网址同源的 HTTP(S) 页面运行。支持常见的 `@match` 和 `@exclude-match` 主机与路径模式、`@include` 和 `@exclude` 的星号通配符，以及 `@noframes`。排除规则优先，不支持正则表达式规则。
- 每个脚本最多 16 个 `@require` 依赖，依赖内容合计上限 10 MiB。依赖加载失败会跳过该脚本并提示。旧 WebView 若无法提前注入，将延至页面加载完成后执行脚本和缩放。
- GM 接口属于兼容实现。存储使用当前来源的 localStorage，脚本与网页共享 JavaScript 环境。网络请求受页面的跨域限制。

## 安全说明

下载的用户脚本会在目标网页中执行，并可访问页面内容。请只添加来源可信且内容经过检查的脚本。脚本链接和 `@require` 依赖目前仅接受 HTTP(S) 地址。

## 测试

运行本地单元测试：

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
node --test tools/*.test.mjs
```

完整测试建议使用 Node.js 24。没有 Node.js 时，JUnit 会跳过生成脚本的运行测试。单独的 Node 测试使用 SQLite 执行项目的实际迁移和图标更新语句。设备验收时应覆盖两个同站账号、独立与共享模式切换、屏幕旋转、软键盘和系统栏。

## 设备测试和签名

调试包使用 `com.webapp.manager.debug`，可以和正式包 `com.webapp.manager` 同时安装。连接测试设备后执行 `.\gradlew.bat connectedDebugAndroidTest`，可验证配置管理、网页启动、脚本运行和独立登录保护。

在 Windows PowerShell 7 中配置 `JAVA_HOME` 和 `ANDROID_HOME`，安装 SDK 36 和 Build Tools 36.0.0 后，可按以下步骤构建和签名。

```powershell
.\gradlew.bat testReleaseUnitTest lintRelease assembleRelease
.\tools\Sign-Release.ps1
```

首次创建独立签名身份时才使用 `-CreateKey`。脚本从用户目录下的 `.android/WebAppManager` 读取 PKCS#12 密钥和当前 Windows 用户的 DPAPI 加密口令。正式更新必须使用原密钥。请将密钥及可恢复的口令分别做加密备份，单独复制 DPAPI 文件到另一台电脑无法保证恢复。切勿将密钥、口令或其备份提交到仓库。

## 许可证

本项目采用 [GNU General Public License v3.0](LICENSE)（仅限第 3 版）授权。

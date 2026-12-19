package com.webapp.manager

import android.app.ActivityManager
import android.app.AlertDialog
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Message
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.icon.WebAppIconManager
import com.webapp.manager.script.PreparedScripts
import com.webapp.manager.script.UserScriptEngine
import com.webapp.manager.webview.BrowserNavigation
import com.webapp.manager.webview.BrowserProfiles
import com.webapp.manager.webview.FullscreenSession
import com.webapp.manager.webview.PageActions
import com.webapp.manager.webview.PageNotifications
import com.webapp.manager.webview.SitePermissions
import com.webapp.manager.webview.WebDownloads
import com.webapp.manager.webview.WebUploads
import com.webapp.manager.webview.WebViewManager
import kotlinx.coroutines.launch

class WebAppActivity : ComponentActivity() {
    private var webView: WebView? = null
    private var cookies: CookieManager? = null
    private val downloads = WebDownloads(this)
    private lateinit var root: FrameLayout
    private var popup: WebView? = null
    private var popupPanel: LinearLayout? = null
    private var popupOrigin: TextView? = null
    private var retry: Button? = null
    private val actions by lazy { PageActions(this) }
    private val sites = SitePermissions(this)
    private val uploads = WebUploads(this)
    private var fullscreen: FullscreenSession? = null
    private var isolated = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appId = intent.getStringExtra(EXTRA_APP_ID)
        if (appId.isNullOrBlank()) {
            finishWithError("缺少 app_id")
            return
        }
        setContentView(FrameLayout(this).apply {
            addView(ProgressBar(context), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        })
        lifecycleScope.launch {
            val app = (application as WebAppManagerApplication).repository.get(appId)
            if (app == null) {
                finishWithError("网页应用不存在")
            } else if (app.isolatedProfile && !BrowserProfiles.supported()) {
                finishWithError("当前 WebView 不支持独立登录，请更新后重试或在编辑页关闭独立登录")
            } else {
                val scripts = UserScriptEngine(this@WebAppActivity).prepare(app.id, app.url, app.scripts, app.scriptMenuEnabled)
                launch(app, scripts, savedInstanceState)
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (fullscreen?.exit() == true) return
                val view = popup ?: webView
                when {
                    view?.canGoBack() == true -> view.goBack()
                    popup != null -> closePopup()
                    else -> finish()
                }
            }
        })
    }

    private fun launch(app: WebAppEntity, scripts: PreparedScripts, savedInstanceState: Bundle?) {
        title = app.name
        configureTaskDescription(app)
        val view = WebView(this).also { webView = it }
        isolated = app.isolatedProfile
        val manager = if (isolated) {
            try {
                BrowserProfiles.attach(view, app.id)
            } catch (_: RuntimeException) {
                finishWithError("独立登录环境初始化失败，请更新系统 WebView")
                return
            }
        } else CookieManager.getInstance()
        cookies = manager
        root = FrameLayout(this)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        fullscreen = FullscreenSession(window, root, actions)
        configureBrowser(view, app, scripts, manager)
        configureWindow(root, app)
        setContentView(root)
        if (savedInstanceState == null || savedInstanceState.getBoolean("isolated") != isolated ||
            view.restoreState(savedInstanceState) == null
        ) view.loadUrl(app.url)
        if (scripts.warnings.isNotEmpty()) {
            Toast.makeText(this, scripts.warnings.joinToString("\n"), Toast.LENGTH_LONG).show()
        }
    }

    private fun configureBrowser(web: WebView, app: WebAppEntity, scripts: PreparedScripts, manager: CookieManager) {
        val notifications = PageNotifications(sites)
        notifications.install(web, app.url)
        val navigation = BrowserNavigation(this, { view ->
            notifications.reset()
            uploads.cancel(view)
            sites.cancel(view)
            fullscreen?.reset(view)
            actions.reset(view)
            clearRetry()
            if (view === popup) popupOrigin?.text = "正在加载…"
        }, ::showRetry, ::rendererLost)
        WebViewManager().configure(web, app, scripts, manager, navigation)
        web.webChromeClient = chromeClient(web, app, scripts)
        downloads.attach(web, manager)
        actions.install(web)
    }

    private fun clearRetry() {
        retry?.let { root.removeView(it) }
        retry = null
    }

    private fun showRetry(web: WebView, reason: String) {
        if (web !== (popup ?: webView)) return
        clearRetry()
        retry = Button(this).apply {
            text = getString(R.string.retry_page, reason)
            setOnClickListener { clearRetry(); web.reload() }
            setOnLongClickListener { clearRetry(); true }
            root.addView(this, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = (resources.displayMetrics.density * 64).toInt()
            })
        }
    }

    private fun rendererLost(web: WebView) {
        if (web === popup) {
            closePopup()
            return
        }
        if (web !== webView) return
        webView = null
        fullscreen?.hide()
        closePopup()
        release(web)
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this).setTitle("网页进程已结束")
            .setMessage("可以重新打开应用首页。未保存的页面内容可能已丢失。")
            .setPositiveButton("重新打开") { _, _ -> recreate() }
            .setNegativeButton("关闭") { _, _ -> finish() }
            .setOnCancelListener { finish() }.show()
    }

    private fun openPopup(app: WebAppEntity, scripts: PreparedScripts, message: Message): Boolean {
        val transport = message.obj as? WebView.WebViewTransport ?: return false
        if (popup != null || fullscreen?.active == true) return false
        val child = WebView(this)
        try {
            val manager = if (isolated) BrowserProfiles.attach(child, app.id) else CookieManager.getInstance()
            configureBrowser(child, app, scripts, manager)
        } catch (_: RuntimeException) {
            child.destroy()
            return false
        }
        clearRetry()
        webView?.let { parent ->
            sites.cancel(parent)
            parent.visibility = View.INVISIBLE
        }
        popup = child
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        popupPanel = panel
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        popupOrigin = TextView(this).apply {
            setTextColor(Color.BLACK)
            setSingleLine()
            text = "新窗口"
            setPadding(24, 0, 0, 0)
            header.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
        }
        header.addView(Button(this).apply { text = "关闭"; setOnClickListener { closePopup() } })
        panel.addView(header)
        panel.addView(child, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(panel, FrameLayout.LayoutParams(-1, -1))
        root.requestApplyInsets()
        transport.webView = child
        message.sendToTarget()
        return true
    }

    private fun closePopup() {
        val child = popup ?: return
        popup = null
        fullscreen?.exit()
        clearRetry()
        popupPanel?.let { root.removeView(it) }
        popupPanel = null
        popupOrigin = null
        release(child)
        webView?.visibility = View.VISIBLE
        webView?.requestFocus()
    }

    private fun release(web: WebView) {
        fullscreen?.reset(web)
        actions.reset(web)
        sites.cancel(web)
        uploads.cancel(web)
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }

    private fun chromeClient(web: WebView, app: WebAppEntity, scripts: PreparedScripts) = object : WebChromeClient() {
        override fun onCreateWindow(view: WebView, dialog: Boolean, gesture: Boolean, message: Message): Boolean =
            gesture && view === webView && openPopup(app, scripts, message)

        override fun onCloseWindow(window: WebView) {
            if (window === popup) closePopup()
        }

        override fun onProgressChanged(view: WebView, progress: Int) {
            if (view === popup) popupOrigin?.text = view.url?.toUri()?.host ?: "新窗口"
        }

        override fun onPermissionRequest(request: PermissionRequest) = sites.media(web, request)
        override fun onPermissionRequestCanceled(request: PermissionRequest) = sites.canceled(request)
        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) =
            sites.location(web, origin, callback)
        override fun onGeolocationPermissionsHidePrompt() = sites.cancelLocation(web)

        override fun onReceivedTitle(view: WebView?, pageTitle: String?) {
            if (view === webView) title = pageTitle ?: app.name
        }

        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams) =
            uploads.choose(view, callback, params)

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (web !== (popup ?: webView) || fullscreen?.active != false) {
                callback.onCustomViewHidden()
                return
            }
            fullscreen?.show(web, view, callback)
        }

        override fun onHideCustomView() {
            fullscreen?.hide(web)
        }
    }

    @Suppress("DEPRECATION")
    private fun configureTaskDescription(app: WebAppEntity) {
        val icon = WebAppIconManager.loadBitmap(app)
            ?: ContextCompat.getDrawable(this, R.drawable.ic_launcher)?.toBitmap(192, 192)
        setTaskDescription(
            ActivityManager.TaskDescription(
                app.name,
                icon,
                parseColor(app.statusBarColor, Color.rgb(63, 81, 181)),
            ),
        )
    }

    @Suppress("DEPRECATION")
    private fun configureWindow(root: FrameLayout, app: WebAppEntity) {
        val status = parseColor(app.statusBarColor, Color.rgb(63, 81, 181))
        val navigation = parseColor(app.navigationBarColor, Color.BLACK)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (app.immersive && Build.VERSION.SDK_INT >= 29) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT < 35) {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = ColorUtils.calculateLuminance(status) > 0.5
        controller.isAppearanceLightNavigationBars = ColorUtils.calculateLuminance(navigation) > 0.5
        val content = root.getChildAt(0)
        root.setBackgroundColor(navigation)
        val statusArea = View(this).apply { setBackgroundColor(status) }
        root.addView(statusArea, FrameLayout.LayoutParams(-1, 0))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val top = if (app.immersive) 0 else bars.top
            statusArea.layoutParams = statusArea.layoutParams.apply { height = top }
            content.layoutParams = (content.layoutParams as FrameLayout.LayoutParams).apply {
                if (app.immersive) setMargins(0, 0, 0, keyboard)
                else setMargins(bars.left, top, bars.right, maxOf(bars.bottom, keyboard))
            }
            popupPanel?.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard))
            WindowInsetsCompat.CONSUMED
        }
        // Immersive mode changes content margins only. Both bars stay visible.
        controller.show(WindowInsetsCompat.Type.systemBars())
    }

    private fun parseColor(value: String, fallback: Int): Int = runCatching { value.toColorInt() }.getOrDefault(fallback)

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("isolated", isolated)
        webView?.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        actions.onLeave()
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            (popup ?: webView)?.let(actions::show)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onStart() {
        super.onStart()
        fullscreen?.setVisible(true)
    }

    override fun onStop() {
        fullscreen?.setVisible(false)
        super.onStop()
    }

    override fun onPause() {
        popup?.let(actions::pause)
        webView?.let(actions::pause)
        cookies?.flush()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        popup?.onResume()
        webView?.onResume()
    }

    override fun onDestroy() {
        fullscreen?.setVisible(false)
        fullscreen?.exit()
        fullscreen = null
        closePopup()
        webView?.let(::release)
        webView = null
        super.onDestroy()
    }

    private fun finishWithError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object { const val EXTRA_APP_ID = "app_id" }
}

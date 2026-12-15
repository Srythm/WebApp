package com.webapp.manager

import android.app.ActivityManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.ValueCallback
import android.net.Uri
import com.webapp.manager.webview.WebUploads
import com.webapp.manager.webview.WebDownloads
import com.webapp.manager.webview.FullscreenSession
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.ProgressBar
import android.view.Gravity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.toColorInt
import com.webapp.manager.webview.BrowserProfiles
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.webapp.manager.data.WebAppEntity
import com.webapp.manager.script.PreparedScripts
import com.webapp.manager.script.UserScriptEngine
import com.webapp.manager.webview.WebViewManager
import com.webapp.manager.icon.WebAppIconManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.launch

class WebAppActivity : ComponentActivity() {
    private var webView: WebView? = null
    private var cookies: CookieManager? = null
    private val downloads = WebDownloads(this)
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
                val view = webView
                if (view?.canGoBack() == true) view.goBack() else finish()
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
        val root = FrameLayout(this)
        root.addView(view, FrameLayout.LayoutParams(-1, -1))
        fullscreen = FullscreenSession(window, root)
        WebViewManager().configure(view, app, scripts, manager)
        view.webChromeClient = chromeClient(view, app)
        downloads.attach(view, manager)
        configureWindow(root, app)
        setContentView(root)
        if (savedInstanceState == null || savedInstanceState.getBoolean("isolated") != isolated ||
            view.restoreState(savedInstanceState) == null
        ) view.loadUrl(app.url)
        if (scripts.warnings.isNotEmpty()) {
            Toast.makeText(this, scripts.warnings.joinToString("\n"), Toast.LENGTH_LONG).show()
        }
    }

    private fun chromeClient(web: WebView, app: WebAppEntity) = object : WebChromeClient() {
        override fun onReceivedTitle(view: WebView?, pageTitle: String?) {
            title = pageTitle ?: app.name
        }

        override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams) =
            uploads.choose(view, callback, params)

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            fullscreen?.show(web, view, callback) ?: callback.onCustomViewHidden()
        }

        override fun onHideCustomView() { fullscreen?.hide() }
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

    override fun onPause() {
        webView?.onPause()
        cookies?.flush()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
    }

    override fun onDestroy() {
        fullscreen?.exit()
        fullscreen = null
        webView?.apply {
            uploads.cancel(this)
            (parent as? ViewGroup)?.removeView(this)
            stopLoading()
            clearHistory()
            removeAllViews()
            destroy()
        }
        webView = null
        super.onDestroy()
    }

    private fun finishWithError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
    }

    companion object { const val EXTRA_APP_ID = "app_id" }
}

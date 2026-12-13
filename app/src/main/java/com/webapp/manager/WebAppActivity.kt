package com.webapp.manager

import android.app.ActivityManager
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.Toast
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appId = intent.getStringExtra(EXTRA_APP_ID)
        if (appId.isNullOrBlank()) {
            finishWithError("缺少 app_id")
            return
        }
        lifecycleScope.launch {
            val app = (application as WebAppManagerApplication).repository.get(appId)
            if (app == null) {
                finishWithError("网页应用不存在")
            } else {
                val scripts = UserScriptEngine(this@WebAppActivity).prepare(app.id, app.url, app.scripts, app.scriptMenuEnabled)
                launch(app, scripts, savedInstanceState)
            }
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val view = webView
                if (view?.canGoBack() == true) view.goBack() else finish()
            }
        })
    }

    private fun launch(app: WebAppEntity, scripts: PreparedScripts, savedInstanceState: Bundle?) {
        title = app.name
        configureTaskDescription(app)
        configureWindow(app)
        val view = WebView(this).also { webView = it }
        WebViewManager().configure(view, app, scripts) { pageTitle -> title = pageTitle ?: app.name }
        setContentView(FrameLayout(this).apply {
            addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        })
        if (savedInstanceState == null) view.loadUrl(app.url) else view.restoreState(savedInstanceState)
        if (scripts.warnings.isNotEmpty()) {
            Toast.makeText(this, scripts.warnings.joinToString("\n"), Toast.LENGTH_LONG).show()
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

    private fun configureWindow(app: WebAppEntity) {
        window.statusBarColor = parseColor(app.statusBarColor, Color.rgb(63, 81, 181))
        window.navigationBarColor = parseColor(app.navigationBarColor, Color.BLACK)
        WindowCompat.setDecorFitsSystemWindows(window, !app.immersive)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (app.immersive) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun parseColor(value: String, fallback: Int): Int = runCatching { Color.parseColor(value) }.getOrDefault(fallback)

    override fun onSaveInstanceState(outState: Bundle) {
        webView?.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onPause() {
        webView?.onPause()
        CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        webView?.onResume()
    }

    override fun onDestroy() {
        webView?.apply {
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

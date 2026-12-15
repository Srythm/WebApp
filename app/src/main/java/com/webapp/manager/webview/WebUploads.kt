package com.webapp.manager.webview

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.FileProvider
import java.io.File

internal class WebUploads(private val activity: ComponentActivity) {
    private var result: ValueCallback<Array<Uri>>? = null
    private var source: WebView? = null
    private var page: String? = null
    private var photo: Uri? = null
    private var multiple = false
    private var dialog: AlertDialog? = null
    private var awaitingSystem = false

    private val picker = activity.registerForActivityResult(StartActivityForResult()) { response ->
        awaitingSystem = false
        val data = response.data
        val items = buildList {
            data?.data?.let(::add)
            data?.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(::add)
            }
        }.distinct().filter { it.scheme == "content" && it.authority != activity.packageName + ".captures" }
        finish(if (response.resultCode == android.app.Activity.RESULT_OK && items.isNotEmpty())
            (if (multiple) items else items.take(1)).toTypedArray() else null)
    }
    private val camera = activity.registerForActivityResult(TakePicture()) { success ->
        awaitingSystem = false
        finish(if (success) photo?.let { arrayOf(it) } else null)
    }
    private val permission = activity.registerForActivityResult(RequestPermission()) { granted ->
        awaitingSystem = false
        if (!granted || result == null) finish(null)
        else start {
            val dir = File(activity.cacheDir, "web-photos").apply { mkdirs() }
            dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }?.forEach { it.delete() }
            val file = File.createTempFile("photo-", ".jpg", dir)
            val uri = FileProvider.getUriForFile(activity, activity.packageName + ".captures", file)
            photo = uri
            camera.launch(uri)
        }
    }

    fun choose(web: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
        if (result != null || awaitingSystem || params.mode !in listOf(
                FileChooserParams.MODE_OPEN, FileChooserParams.MODE_OPEN_MULTIPLE)) {
            callback.onReceiveValue(null)
            return true
        }
        source = web
        page = web.url
        result = callback
        multiple = params.mode == FileChooserParams.MODE_OPEN_MULTIPLE
        val types = params.acceptTypes.flatMap { it.split(',') }.mapNotNull {
            val type = it.trim().lowercase()
            if (type.startsWith('.')) MimeTypeMap.getSingleton().getMimeTypeFromExtension(type.drop(1))
            else type.takeIf { '/' in it }
        }.distinct()
        fun browse() = start {
            picker.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = types.singleOrNull() ?: "*/*"
                if (types.size > 1) putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
            })
        }
        if (types.any { it == "image/*" || it == "image/jpeg" } || (params.isCaptureEnabled && types.isEmpty())) {
            dialog = AlertDialog.Builder(activity).setTitle("上传图片")
                .setItems(arrayOf("拍照", "从设备选择")) { _, index ->
                    if (index == 0) start { permission.launch(Manifest.permission.CAMERA) } else browse()
                }.setOnCancelListener { finish(null) }.show()
        } else browse()
        return true
    }

    private fun start(action: () -> Unit) {
        try {
            awaitingSystem = true
            action()
        } catch (_: Exception) {
            awaitingSystem = false
            Toast.makeText(activity, "无法打开文件选择器或相机", Toast.LENGTH_SHORT).show()
            finish(null)
        }
    }

    fun cancel(web: WebView) {
        if (source === web) finish(null)
    }

    private fun finish(value: Array<Uri>?) {
        val callback = result ?: return
        val valid = value != null && source?.url == page
        result = null
        source = null
        photo = null
        dialog?.dismiss()
        dialog = null
        callback.onReceiveValue(if (valid) value else null)
    }
}

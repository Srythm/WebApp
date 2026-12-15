package com.webapp.manager.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.webapp.manager.webview.BrowserProfiles
import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.model.UserAgentPreset

private val zoomOptions = listOf(50, 75, 90, 100, 110, 125, 150, 200)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateScreen(
    state: EditorState,
    viewModel: WebAppEditorViewModel,
    onBack: () -> Unit,
) {
    var uaExpanded by remember { mutableStateOf(false) }
    var zoomExpanded by remember { mutableStateOf(false) }
    var scriptDialog by remember { mutableStateOf<ScriptConfig?>(null) }
    var creatingScript by remember { mutableStateOf(false) }
    val supportsProfiles = remember { BrowserProfiles.supported() }
    val preset = UserAgentPreset.fromValue(state.userAgent)

    LaunchedEffect(state.saved) { if (state.saved) onBack() }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (state.isNew) "创建网页应用" else "网页应用配置") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
        )
    }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                OutlinedTextField(state.name, viewModel::updateName, label = { Text("名称") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(state.url, viewModel::updateUrl, label = { Text("网址") }, placeholder = { Text("https://example.com") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                ExposedDropdownMenuBox(expanded = uaExpanded, onExpandedChange = { uaExpanded = it }) {
                    OutlinedTextField(
                        value = preset.label, onValueChange = {}, readOnly = true, label = { Text("UA") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(uaExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = uaExpanded, onDismissRequest = { uaExpanded = false }) {
                        UserAgentPreset.entries.forEach { item ->
                            DropdownMenuItem(text = { Text(item.label) }, onClick = {
                                viewModel.updateUserAgent(item.value)
                                uaExpanded = false
                            })
                        }
                    }
                }
            }
            if (preset == UserAgentPreset.CUSTOM) item {
                OutlinedTextField(state.userAgent, viewModel::updateUserAgent, label = { Text("自定义 UA") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
            }
            item {
                ExposedDropdownMenuBox(expanded = zoomExpanded, onExpandedChange = { zoomExpanded = it }) {
                    OutlinedTextField(
                        value = "${state.zoom}%", onValueChange = {}, readOnly = true, label = { Text("缩放") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(zoomExpanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    ExposedDropdownMenu(expanded = zoomExpanded, onDismissRequest = { zoomExpanded = false }) {
                        zoomOptions.forEach { zoom -> DropdownMenuItem(text = { Text("$zoom%") }, onClick = {
                            viewModel.updateZoom(zoom); zoomExpanded = false
                        }) }
                    }
                }
            }
            item {
                Column {
                    if (supportsProfiles || state.isolatedProfile) {
                        ToggleRow("独立登录环境", state.isolatedProfile, viewModel::updateIsolation)
                    }
                    Text(
                        when {
                            !supportsProfiles -> "当前 WebView 不支持独立登录。请更新系统 WebView 或关闭此选项。"
                            state.isolatedProfile -> "单独保存 Cookie 和网站数据。切换后需重新打开应用。"
                            else -> "与其他使用默认环境的应用共享同一网站的登录状态。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                Column {
                    ToggleRow("沉浸模式", state.immersive, viewModel::updateImmersive)
                    Text(
                        "开启后网页延伸至透明的状态栏和导航栏下方。系统栏保持可见，下方颜色仅决定图标明暗。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item {
                OutlinedTextField(state.statusBarColor, viewModel::updateStatusColor, label = { Text("状态栏颜色 (#RRGGBB)") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                OutlinedTextField(state.navigationBarColor, viewModel::updateNavigationColor, label = { Text("导航栏颜色 (#RRGGBB)") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                Text("打开网页后，长按空白处可分享、打印或设置后台播放。", style = MaterialTheme.typography.bodySmall)
            }
            item {
                OutlinedTextField(state.icon, viewModel::updateIcon, label = { Text("图标标识（可选）") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("脚本管理", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { creatingScript = true }) { Icon(Icons.Default.Add, null); Text("添加脚本") }
                }
            }
            item {
                ToggleRow(
                    "显示网页中的“脚本”悬浮按钮",
                    state.scriptMenuEnabled,
                    viewModel::updateScriptMenuEnabled,
                )
            }
            items(state.scripts.sortedBy { it.order }, key = { it.id }) { script ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Switch(script.enabled, { viewModel.editScript(script.copy(enabled = it)) })
                    Text(script.name, modifier = Modifier.weight(1f).padding(start = 8.dp), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    IconButton(onClick = { viewModel.moveScript(script.id, -1) }, enabled = script.order > 0) { Icon(Icons.Default.ArrowUpward, "上移") }
                    IconButton(onClick = { viewModel.moveScript(script.id, 1) }, enabled = script.order < state.scripts.lastIndex) { Icon(Icons.Default.ArrowDownward, "下移") }
                    IconButton(onClick = { scriptDialog = script }) { Icon(Icons.Default.Edit, "编辑") }
                    IconButton(onClick = { viewModel.deleteScript(script.id) }) { Icon(Icons.Default.Delete, "删除") }
                }
            }
            state.error?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
            item {
                Button(onClick = viewModel::save, enabled = !state.loading && !state.saving, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.saving) "保存中…" else "保存")
                }
            }
            item { Column(Modifier.padding(bottom = 24.dp)) {} }
        }
    }

    if (creatingScript) ScriptEditorDialog(
        script = null,
        downloading = state.downloadingScript,
        downloadError = state.error,
        onDismiss = { if (!state.downloadingScript) creatingScript = false },
        onDownload = { url ->
            viewModel.addScriptFromUrl(url) { success -> if (success) creatingScript = false }
        },
        onSave = { name, content -> viewModel.addScript(name, content); creatingScript = false },
    )
    scriptDialog?.let { script ->
        ScriptEditorDialog(
            script = script,
            onDismiss = { scriptDialog = null },
            onSave = { name, content ->
                viewModel.editScript(script.copy(name = name, content = content))
                scriptDialog = null
            },
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f)); Switch(checked, onChecked)
    }
}

@Composable
private fun ScriptEditorDialog(
    script: ScriptConfig?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onDownload: ((String) -> Unit)? = null,
    downloading: Boolean = false,
    downloadError: String? = null,
) {
    var name by remember(script) { mutableStateOf(script?.name.orEmpty()) }
    var content by remember(script) { mutableStateOf(TextFieldValue(script?.content.orEmpty())) }
    var url by remember { mutableStateOf("") }
    var linkMode by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (script == null) "添加脚本" else "编辑脚本") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (script == null && onDownload != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { linkMode = false }, enabled = linkMode && !downloading, modifier = Modifier.weight(1f)) {
                        Text("手动填写")
                    }
                    OutlinedButton(onClick = { linkMode = true }, enabled = !linkMode && !downloading, modifier = Modifier.weight(1f)) {
                        Text("链接下载")
                    }
                }
            }
            if (linkMode && script == null) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("脚本链接") },
                    placeholder = { Text("https://example.com/script.user.js") },
                    enabled = !downloading,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("下载后自动读取 @name。每个应用的脚本数据合计最多 1.5 MB。", style = MaterialTheme.typography.bodySmall)
                downloadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } else {
                OutlinedTextField(name, { name = it }, label = { Text("脚本名称") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(content, { content = it }, label = { Text("JavaScript") }, modifier = Modifier.fillMaxWidth(), minLines = 8)
            }
        } },
        confirmButton = {
            if (linkMode && script == null && onDownload != null) {
                TextButton(onClick = { onDownload(url.trim()) }, enabled = url.isNotBlank() && !downloading) {
                    Text(if (downloading) "下载中…" else "下载并添加")
                }
            } else {
                TextButton(onClick = { onSave(name.trim(), content.text) }, enabled = name.isNotBlank()) { Text("保存") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !downloading) { Text("取消") } },
    )
}

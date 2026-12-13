package com.webapp.manager.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import com.webapp.manager.icon.WebAppIconManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Language
import com.webapp.manager.data.WebAppEntity

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    webApps: List<WebAppEntity>,
    onCreate: () -> Unit,
    onEdit: (String) -> Unit,
    onLaunch: (String) -> Unit,
    onShortcut: (WebAppEntity) -> Unit,
    onImport: () -> Unit,
    onExport: (WebAppEntity) -> Unit,
    onDelete: (WebAppEntity) -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<WebAppEntity?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(webApps, query) {
        val term = query.trim()
        webApps.filter { it.name.contains(term, true) || it.url.contains(term, true) }
    }
    Scaffold(
        topBar = { TopAppBar(
            title = { Text("网页应用") },
            actions = { IconButton(onClick = onImport) { Icon(Icons.Default.UploadFile, "导入配置") } },
        ) },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreate) {
                Icon(Icons.Default.Add, contentDescription = "创建网页应用")
            }
        },
    ) { padding ->
        if (webApps.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("还没有网页应用", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onCreate) { Text("+ 创建网页应用") }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 96.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        placeholder = { Text("搜索名称或网址") },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                                Icon(Icons.Default.Close, "清空搜索")
                            }
                        },
                    )
                }
                if (filtered.isEmpty()) item {
                    Text("没有匹配的应用", modifier = Modifier.padding(20.dp))
                }
                items(filtered, key = { it.id }) { app ->
                    WebAppCard(
                        app = app,
                        onLaunch = { onLaunch(app.id) },
                        onEdit = { onEdit(app.id) },
                        onShortcut = { onShortcut(app) },
                        onExport = { onExport(app) },
                        onDelete = { pendingDelete = app },
                    )
                }
            }
        }
    }
    pendingDelete?.let { app ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除 ${app.name}？") },
            text = { Text("将删除应用配置和脚本，并清理独立登录数据。共享登录数据将保留。") },
            confirmButton = {
                TextButton(onClick = { onDelete(app); pendingDelete = null }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun WebAppCard(
    app: WebAppEntity,
    onLaunch: () -> Unit,
    onEdit: () -> Unit,
    onShortcut: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).clickable(onClick = onLaunch),
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val iconBitmap by produceState<Bitmap?>(null, app.icon) {
                value = null
                value = withContext(Dispatchers.IO) { WebAppIconManager.loadBitmap(app) }
            }
            val bitmap = iconBitmap
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "${app.name} 图标",
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Icon(
                    Icons.Default.Language,
                    contentDescription = "默认网页图标",
                    modifier = Modifier.size(48.dp).padding(8.dp),
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(app.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.url, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("缩放 ${app.zoom}% · 脚本 ${app.scripts.count { it.enabled }}" + if (app.isolatedProfile) " · 独立" else "", style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "编辑") }
            Box {
                var expanded by remember { mutableStateOf(false) }
                IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, "更多操作") }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(
                        text = { Text("添加桌面快捷方式") },
                        leadingIcon = { Icon(Icons.Default.Home, null) },
                        onClick = { expanded = false; onShortcut() },
                    )
                    DropdownMenuItem(
                        text = { Text("导出配置") },
                        leadingIcon = { Icon(Icons.Default.Download, null) },
                        onClick = { expanded = false; onExport() },
                    )
                    DropdownMenuItem(
                        text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { expanded = false; onDelete() },
                    )
                }
            }
        }
    }
}

package com.webapp.manager.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.webapp.manager.model.ScriptConfig
import com.webapp.manager.script.ScriptDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ScriptEditorDialog(
    script: ScriptConfig?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDownload: ((String) -> Unit)? = null,
    fetch: (String) -> String = { ScriptDownloader.download(it).content },
    downloading: Boolean = false,
    downloadError: String? = null,
) {
    var name by remember { mutableStateOf(script?.name.orEmpty()) }
    var pages by remember { mutableStateOf(ScriptPages(script?.content.orEmpty())) }
    var page by remember { mutableIntStateOf(0) }
    var field by remember { mutableStateOf(TextFieldValue(pages[0])) }
    var url by remember { mutableStateOf("") }
    var linkMode by remember { mutableStateOf(false) }
    var sourceUrl by remember { mutableStateOf(script?.sourceUrl.orEmpty()) }
    var checking by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(pages.count) }

    if (checking) {
        ScriptUpdateDialog(sourceUrl, fetch, { pages.content(page, field.text) }, { checking = false }) { link, text ->
            sourceUrl = link
            if (text != null) {
                pages = ScriptPages(text)
                count = pages.count
                page = 0
                field = TextFieldValue(pages[0])
            }
            checking = false
        }
    }

    fun goTo(target: Int) {
        if (target == page) return
        pages.store(page, field.text)
        page = target
        field = TextFieldValue(pages[target])
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.imePadding().padding(12.dp).widthIn(max = 840.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss, enabled = !downloading) { Text("取消") }
                    Spacer(Modifier.weight(1f))
                    if (script == null) {
                        TextButton(onClick = { linkMode = !linkMode }, enabled = !downloading) {
                            Text(if (linkMode) "手动填写" else "链接下载")
                        }
                    }
                    if (linkMode) {
                        TextButton(onClick = { onDownload?.invoke(url.trim()) }, enabled = url.isNotBlank() && !downloading) {
                            Text(if (downloading) "下载中…" else "下载并添加")
                        }
                    } else {
                        if (script != null) {
                            TextButton(onClick = { checking = true }, enabled = !downloading) {
                                Text(if (downloading) "更新中…" else "更新")
                            }
                        }
                        Button(
                            onClick = { onSave(name.trim(), pages.content(page, field.text), sourceUrl) },
                            enabled = name.isNotBlank() && !downloading,
                        ) {
                            Text("保存")
                        }
                    }
                }
                if (linkMode) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                        OutlinedTextField(url, { url = it }, label = { Text("脚本链接") },
                            placeholder = { Text("https://example.com/script.user.js") },
                            enabled = !downloading, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("下载后读取 @name 并记住链接。每个应用的脚本合计最多 1.5 MB。",
                            style = MaterialTheme.typography.bodySmall)
                        downloadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                } else {
                    OutlinedTextField(name, { name = it }, label = { Text("脚本名称") },
                        singleLine = true, enabled = !downloading, modifier = Modifier.fillMaxWidth())
                    if (sourceUrl.isNotBlank()) {
                        Text(
                            "来源：$sourceUrl",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    downloadError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (count > 1) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { goTo(page - 1) }, enabled = page > 0) { Text("上一段") }
                            Slider(value = page.toFloat(), onValueChange = { goTo(kotlin.math.round(it).toInt()) },
                                valueRange = 0f..count - 1f, modifier = Modifier.weight(1f))
                            Text("${page + 1}/$count", style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = { goTo(page + 1) }, enabled = page < count - 1) { Text("下一段") }
                        }
                    }
                    OutlinedTextField(
                        value = field,
                        onValueChange = { next ->
                            // Repartition large pastes before Compose lays out the new text.
                            if (next.text.length <= ScriptPages.REPARTITION_AT) field = next
                            else {
                                val (target, cursor) = pages.replace(page, next.text, next.selection.end)
                                count = pages.count
                                page = target
                                field = TextFieldValue(pages[page], TextRange(cursor))
                            }
                        },
                        enabled = !downloading,
                        label = { Text("JavaScript") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ScriptUpdateDialog(
    source: String,
    fetch: (String) -> String,
    current: () -> String,
    dismiss: () -> Unit,
    apply: (String, String?) -> Unit,
) {
    var link by remember { mutableStateOf(source) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    var same by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun check() {
        val address = link.trim()
        val original = current()
        busy = true
        error = null
        scope.launch {
            try {
                val (body, unchanged) = withContext(Dispatchers.IO) {
                    val body = fetch(address)
                    body to (body == original)
                }
                same = unchanged
                result = body
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "下载失败，请检查链接"
            } finally {
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("更新脚本") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(link, { link = it; result = null; error = null },
                    label = { Text("脚本来源链接") }, enabled = !busy, maxLines = 3)
                Text(when {
                    result == null -> "请填写可信的脚本直链。来源链接会随配置一起导出。"
                    same -> "脚本内容一致，无需替换。"
                    else -> "下载到的正文与当前内容不同。替换会覆盖本地修改，确认后可在编辑器检查并保存。"
                })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (result == null) {
                TextButton(onClick = ::check, enabled = !busy && link.isNotBlank()) {
                    Text(if (busy) "检查中…" else "检查更新")
                }
            } else {
                TextButton(onClick = { apply(link.trim(), if (same) null else result) }) {
                    Text(if (same) "记住链接" else "替换正文")
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}

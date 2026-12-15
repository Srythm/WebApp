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

@Composable
internal fun ScriptEditorDialog(
    script: ScriptConfig?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onDownload: ((String) -> Unit)? = null,
    onUpdate: (() -> Unit)? = null,
    downloading: Boolean = false,
    downloadError: String? = null,
) {
    var name by remember { mutableStateOf(script?.name.orEmpty()) }
    val pages = remember { ScriptPages(script?.content.orEmpty()) }
    var page by remember { mutableIntStateOf(0) }
    var field by remember { mutableStateOf(TextFieldValue(pages[0])) }
    var url by remember { mutableStateOf("") }
    var linkMode by remember { mutableStateOf(false) }
    val sourceUrl = script?.sourceUrl.orEmpty()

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
                        if (onUpdate != null) {
                            TextButton(onClick = onUpdate, enabled = !downloading) {
                                Text(if (downloading) "更新中…" else "更新")
                            }
                        }
                        Button(
                            onClick = { onSave(name.trim(), pages.content(page, field.text)) },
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
                    if (pages.count > 1) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { goTo(page - 1) }, enabled = page > 0) { Text("上一段") }
                            Slider(value = page.toFloat(), onValueChange = { goTo(kotlin.math.round(it).toInt()) },
                                valueRange = 0f..pages.count - 1f, modifier = Modifier.weight(1f))
                            Text("${page + 1}/${pages.count}", style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = { goTo(page + 1) }, enabled = page < pages.count - 1) { Text("下一段") }
                        }
                    }
                    OutlinedTextField(
                        value = field,
                        onValueChange = { next ->
                            // Repartition large pastes before Compose lays out the new text.
                            if (next.text.length <= ScriptPages.REPARTITION_AT) field = next
                            else {
                                val (target, cursor) = pages.replace(page, next.text, next.selection.end)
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

package com.webapp.manager

import android.content.Intent
import androidx.core.net.toUri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.webapp.manager.shortcut.WebAppShortcutManager
import com.webapp.manager.ui.CreateScreen
import com.webapp.manager.ui.HomeScreen
import com.webapp.manager.ui.WebAppEditorViewModel
import com.webapp.manager.ui.WebAppEditorViewModelFactory
import com.webapp.manager.ui.WebAppListViewModel
import com.webapp.manager.ui.theme.WebAppManagerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WebAppManagerTheme {
                val navController = rememberNavController()
                NavHost(navController, startDestination = "home") {
                    composable("home") {
                        val listViewModel: WebAppListViewModel = viewModel()
                        val apps by listViewModel.webApps.collectAsState()
                        val message by listViewModel.message.collectAsState()
                        var pendingExport by remember { mutableStateOf<com.webapp.manager.data.WebAppEntity?>(null) }
                        val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                            uri?.let(listViewModel::import)
                        }
                        val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                            val app = pendingExport
                            if (uri != null && app != null) listViewModel.export(app, uri)
                            pendingExport = null
                        }
                        LaunchedEffect(message) {
                            message?.let {
                                Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                                listViewModel.consumeMessage()
                            }
                        }
                        HomeScreen(
                            apps,
                            onCreate = { navController.navigate("editor/new") },
                            onEdit = { navController.navigate("editor/$it") },
                            onLaunch = ::launchWebApp,
                            onShortcut = {
                                val accepted = WebAppShortcutManager(this@MainActivity).requestPin(it)
                                Toast.makeText(this@MainActivity, if (accepted) "已请求添加桌面快捷方式" else "启动器不支持固定快捷方式", Toast.LENGTH_SHORT).show()
                            },
                            onImport = { importLauncher.launch(arrayOf("application/json", "text/json")) },
                            onExport = {
                                pendingExport = it
                                exportLauncher.launch("${it.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}.webapp.json")
                            },
                            onDelete = listViewModel::delete,
                        )
                    }
                    composable(
                        "editor/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.StringType }),
                    ) { entry ->
                        val id = entry.arguments?.getString("id").takeUnless { it == "new" }
                        val editor: WebAppEditorViewModel = viewModel(
                            key = "editor-${id ?: "new"}",
                            factory = WebAppEditorViewModelFactory(application, id),
                        )
                        val state by editor.state.collectAsState()
                        CreateScreen(state, editor) { navController.popBackStack() }
                    }
                }
            }
        }
    }

    private fun launchWebApp(id: String) {
        startActivity(Intent(this, WebAppActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = "webapp-manager://launch/$id".toUri()
            putExtra(WebAppActivity.EXTRA_APP_ID, id)
            flags = Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        })
    }
}

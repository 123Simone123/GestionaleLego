package com.leo01.matrixos

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.ui.*

class MainActivity : ComponentActivity() {
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { MatrixTheme { App() } }
    }
}

enum class Tab(val label: String) { RADAR("Radar & Voli"), MSG("Messaggi & Arte"), TIME("Tempo & Trasporti"), AMBIENT("Ambient & Giochi") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: BoardVm = viewModel()) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.RADAR) }
    var screen by rememberSaveable { mutableStateOf("main") }
    var menu by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    val toast by vm.toast.collectAsStateWithLifecycle()
    LaunchedEffect(toast) {
        toast?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.toast.value = null }
    }
    BackHandler(screen != "main" || fullscreen) { if (fullscreen) fullscreen = false else screen = "main" }

    Scaffold(
        containerColor = C.Bg,
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = C.Bg),
                navigationIcon = {
                    if (screen != "main") IconButton(onClick = { screen = "main" }) { Icon(Icons.Default.ArrowBack, null, tint = C.Text) }
                },
                title = {
                    MonoText(
                        when (screen) { "settings" -> "IMPOSTAZIONI"; "setup" -> "COLLEGA DISPLAY"; else -> "LEO-01 // MATRIX OS" },
                        C.Text, 15, FontWeight.Bold,
                    )
                },
                actions = {
                    if (screen == "main") IconButton(onClick = { fullscreen = !fullscreen }) {
                        Icon(if (fullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, null, tint = C.Text)
                    }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreHoriz, null, tint = C.Text) }
                        DropdownMenu(menu, { menu = false }, containerColor = C.Card) {
                            DropdownMenuItem({ Text("Impostazioni") }, { menu = false; screen = "settings" }, leadingIcon = { Icon(Icons.Default.Settings, null) })
                            DropdownMenuItem({ Text("Collega / nuovo display") }, { menu = false; screen = "setup" }, leadingIcon = { Icon(Icons.Default.Wifi, null) })
                            DropdownMenuItem({ Text("Aggiorna dati ora") }, { menu = false; vm.cmd("refresh") }, leadingIcon = { Icon(Icons.Default.Refresh, null) })
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (screen == "main" && !fullscreen) NavigationBar(containerColor = C.Panel, tonalElevation = 0.dp) {
                Tab.entries.forEach { t ->
                    val icon = when (t) {
                        Tab.RADAR -> Icons.Default.Flight
                        Tab.MSG -> Icons.Default.ChatBubbleOutline
                        Tab.TIME -> Icons.Default.Schedule
                        Tab.AMBIENT -> Icons.Default.AutoAwesome
                    }
                    NavigationBarItem(
                        selected = tab == t, onClick = { tab = t },
                        icon = { Icon(icon, null) },
                        label = { Text(t.label, fontSize = 10.sp, maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = C.Cyan, selectedTextColor = C.Cyan, indicatorColor = C.Cyan.copy(alpha = 0.12f),
                            unselectedIconColor = C.Sub, unselectedTextColor = C.Sub,
                        ),
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(C.Bg)) {
            when (screen) {
                "settings" -> SettingsScreen(vm)
                "setup" -> SetupScreen(vm) { screen = "main" }
                else -> Column(Modifier.fillMaxSize()) {
                    Header(vm, tab, onSettings = { screen = "settings" }, onSetup = { screen = "setup" })
                    if (!fullscreen) Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (tab) {
                            Tab.RADAR -> RadarTab(vm)
                            Tab.MSG -> MessagesTab(vm)
                            Tab.TIME -> TimeTab(vm)
                            Tab.AMBIENT -> AmbientTab(vm)
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

package com.leo01.matrixos

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.SpotifyAuth
import com.leo01.matrixos.i18n.I18n
import com.leo01.matrixos.i18n.Lang
import com.leo01.matrixos.i18n.S
import com.leo01.matrixos.ui.*
import kotlinx.coroutines.delay
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.init(this)
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        handleIntent(intent)
        setContent { MatrixTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Ritorno dal login Spotify: leo01matrixos://callback?code=… */
    private fun handleIntent(i: Intent?) {
        val uri = i?.data
        if (SpotifyAuth.isCallback(uri)) SpotifyAuth.pending.value = uri
    }
}

enum class Tab { RADAR, MSG, TIME, AMBIENT }

@Composable
private fun tabLabel(t: Tab) = when (t) {
    Tab.RADAR -> S.tabRadar.t
    Tab.MSG -> S.tabMessages.t
    Tab.TIME -> S.tabTime.t
    Tab.AMBIENT -> S.tabAmbient.t
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(vm: BoardVm = viewModel()) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(Tab.RADAR) }
    var screen by rememberSaveable { mutableStateOf("main") }
    var menu by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    val toast by vm.toast.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) {
        val t = toast ?: return@LaunchedEffect
        vm.toast.value = null
        notice = t
        delay(2600)
        if (notice == t) notice = null
    }
    // ritorno dal browser dopo il login Spotify
    val spReturn by SpotifyAuth.pending.collectAsStateWithLifecycle()
    LaunchedEffect(spReturn) {
        val u = spReturn ?: return@LaunchedEffect
        SpotifyAuth.pending.value = null
        try {
            val (clientId, rt) = SpotifyAuth.finish(ctx, u)
            vm.saveConfig(JSONObject().put("spClientId", clientId).put("spRefresh", rt).put("spotifyLinked", true), S.spotifyLinkedOk.now())
            tab = Tab.TIME
            screen = "main"
        } catch (e: Exception) {
            vm.toast.value = "Spotify: ${e.message}"
        }
    }
    BackHandler(screen != "main" || fullscreen) { if (fullscreen) fullscreen = false else screen = "main" }

    Scaffold(
        containerColor = C.Bg,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = C.Bg),
                navigationIcon = {
                    if (screen != "main") IconButton(onClick = { screen = "main" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = C.Text) }
                },
                title = {
                    MonoText(
                        when (screen) { "settings" -> S.settingsTitle.t.uppercase(); "setup" -> S.connectTitle.t.uppercase(); else -> "LEO-01 // MATRIX OS" },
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
                            DropdownMenuItem({ Text(S.settingsTitle.t) }, { menu = false; screen = "settings" }, leadingIcon = { Icon(Icons.Default.Settings, null) })
                            DropdownMenuItem({ Text(S.menuConnect.t) }, { menu = false; screen = "setup" }, leadingIcon = { Icon(Icons.Default.Wifi, null) })
                            DropdownMenuItem({ Text(S.menuRefresh.t) }, { menu = false; vm.cmd("refresh") }, leadingIcon = { Icon(Icons.Default.Refresh, null) })
                            HorizontalDivider(color = C.Border)
                            Lang.entries.forEach { l ->
                                DropdownMenuItem(
                                    { Text(l.label, color = if (I18n.lang.value == l) C.Cyan else C.Text) },
                                    { menu = false; I18n.set(ctx, l) },
                                    leadingIcon = { Icon(Icons.Default.Translate, null, tint = if (I18n.lang.value == l) C.Cyan else C.Sub) },
                                )
                            }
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
                        label = { Text(tabLabel(t), fontSize = 11.sp, maxLines = 1, softWrap = false) },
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
                    Header(vm, fullscreen, onSetup = { screen = "setup" })
                    if (!fullscreen) Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        when (tab) {
                            Tab.RADAR -> RadarTab(vm)
                            Tab.MSG -> MessagesTab(vm)
                            Tab.TIME -> TimeTab(vm, onSettings = { screen = "settings" })
                            Tab.AMBIENT -> AmbientTab(vm)
                        }
                        // margine per non finire sotto la barra in basso
                        Spacer(Modifier.height(72.dp))
                    }
                }
            }
            // avviso in-app (sostituisce i Toast di sistema, niente ombra residua)
            AnimatedVisibility(
                visible = notice != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
            ) {
                Text(
                    notice ?: "", color = C.Text, fontSize = 13.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(C.Card2).border(1.dp, C.Border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}

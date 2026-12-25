package com.leo01.matrixos

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.Conn
import com.leo01.matrixos.data.SpotifyAuth
import com.leo01.matrixos.i18n.I18n
import com.leo01.matrixos.i18n.Lang
import com.leo01.matrixos.i18n.S
import com.leo01.matrixos.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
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
    var notice by remember { mutableStateOf<String?>(null) }
    // Un solo avviso alla volta. Il conto alla rovescia NON dipende dal valore di vm.toast: prima, azzerandolo,
    // l'effetto si riavviava e annullava da sé il proprio timer, così l'avviso restava a schermo per sempre.
    LaunchedEffect(Unit) {
        vm.toast.filterNotNull().collectLatest { t ->
            vm.toast.value = null
            notice = t
            delay(if (t == S.toastSavedLater.now()) 1900 else 2600)
            notice = null
        }
    }
    val conn by vm.conn.collectAsStateWithLifecycle()
    val linked = conn == Conn.ONLINE || conn == Conn.CLOUD
    val searching by vm.discovering.collectAsStateWithLifecycle()
    val host by vm.host.collectAsStateWithLifecycle()
    // all'avvio si lasciano 3 s al collegamento prima di dire che il display non c'è
    var offline by remember { mutableStateOf(false) }
    LaunchedEffect(linked) { offline = false; if (!linked) { delay(3000); offline = true } }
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

    CompositionLocalProvider(LocalLinked provides linked) { Scaffold(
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
            val nav = screen == "main" && !fullscreen
            val status = if (!offline) null else if (searching) S.searching.t else if (host.isBlank()) S.displayNotFound.t else S.toastUnreachable.t
            // vuota quando non serve: così lo Scaffold tiene da sé il margine di sistema
            if (nav || notice != null || status != null) Column(Modifier.background(C.Panel)) {
            StatusStrip(notice, status, if (nav) Modifier else Modifier.navigationBarsPadding()) { screen = "setup" }
            if (nav) NavigationBar(containerColor = C.Panel, tonalElevation = 0.dp) {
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
        }
    } }
}

/**
 * Fascia sottile con spazio proprio nel layout: non copre mai schede e pulsanti.
 * Mostra l'ultimo avviso finché dura, altrimenti lo stato del display quando non è collegato.
 */
@Composable
private fun StatusStrip(notice: String?, offline: String?, modifier: Modifier, onOffline: () -> Unit) {
    val text = notice ?: offline ?: return
    val tint = if (notice != null) C.Text else C.Amber
    Row(
        Modifier.fillMaxWidth().background(C.Card2).clickable(enabled = notice == null, onClick = onOffline)
            .then(modifier).heightIn(min = 42.dp).padding(horizontal = 14.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (notice != null) C.Cyan else C.Amber))
        Spacer(Modifier.width(8.dp))
        Text(text, color = tint, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2)
    }
}

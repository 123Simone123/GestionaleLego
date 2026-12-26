package com.click.app

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.click.app.ui.CameraScreen
import com.click.app.ui.GalleryScreen
import com.click.app.ui.EditorScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // lo schermo resta acceso mentre si inquadra
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF4ADE80), background = Color.Black)) {
                // "camera", "gallery" oppure l'indirizzo della foto aperta
                var screen by rememberSaveable { mutableStateOf("camera") }
                // da dove si è aperto l'editor: dopo lo scatto si torna alla fotocamera
                var back by rememberSaveable { mutableStateOf("camera") }
                when (screen) {
                    "camera" -> CameraScreen(
                        onGallery = { screen = "gallery" },
                        onEdit = { back = "camera"; screen = it.toString() },
                    )
                    "gallery" -> GalleryScreen(onBack = { screen = "camera" }, onOpen = { back = "gallery"; screen = it.toString() })
                    else -> EditorScreen(Uri.parse(screen), onBack = { screen = back })
                }
            }
        }
    }
}

package de.fireremote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onStart() {
        super.onStart()
        vm.onAppForeground()   // beim Öffnen der App automatisch (wieder) verbinden
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFFF9900),
                    onPrimary = Color(0xFF1B1B1B),
                    background = Color(0xFF101418),
                    surface = Color(0xFF101418),
                    surfaceVariant = Color(0xFF1F2933),
                    onSurfaceVariant = Color(0xFFE3E8EC)
                )
            ) {
                AppRoot(vm)
            }
        }
    }
}

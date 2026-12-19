package de.fireremote.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import de.fireremote.app.FireTvController.Keys as K

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: RemoteViewModel) {
    var showKeyboard by remember { mutableStateOf(false) }
    val state = vm.state

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Fire Remote", fontWeight = FontWeight.Bold)
                        Text(
                            when (state) {
                                is ConnState.Connected -> "Verbunden: ${state.name}"
                                ConnState.Connecting -> "Verbinde …"
                                else -> "Nicht verbunden"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state is ConnState.Connected) MaterialTheme.colorScheme.primary
                            else Color.Gray
                        )
                    }
                },
                actions = {
                    if (state is ConnState.Connected) {
                        IconButton(onClick = { showKeyboard = true }) {
                            Icon(Icons.Filled.Keyboard, "Tastatur")
                        }
                        IconButton(onClick = { vm.disconnect() }) {
                            Icon(Icons.Filled.LinkOff, "Trennen")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            if (state is ConnState.Connected) RemoteContent(vm) else ConnectContent(vm)
        }
    }

    if (showKeyboard) KeyboardDialog(vm) { showKeyboard = false }
}

/* ---------------------------- Verbinden ---------------------------- */

@Composable
private fun ConnectContent(vm: RemoteViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            Icons.Filled.Tv, null,
            Modifier.size(56.dp).align(Alignment.CenterHorizontally),
            tint = MaterialTheme.colorScheme.primary
        )
        Text(
            "Mit Fire TV verbinden",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        OutlinedTextField(
            value = vm.host,
            onValueChange = { vm.host = it },
            label = { Text("IP-Adresse des Fire TV (z. B. 192.168.178.45)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { vm.connect() }),
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = { vm.connect() },
            enabled = vm.state != ConnState.Connecting,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Verbinden") }

        OutlinedButton(
            onClick = { vm.scan() },
            enabled = !vm.scanning,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (vm.scanning) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Suche im WLAN …")
            } else Text("Fire TV im WLAN suchen")
        }

        vm.found.forEach { ip ->
            Card(Modifier.fillMaxWidth().clickable { vm.connect(ip) }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tv, null)
                    Spacer(Modifier.width(12.dp))
                    Text(ip)
                }
            }
        }
        if (!vm.scanning && vm.found.isEmpty() && vm.state == ConnState.Disconnected) {
            Text("Tipp: Erst die Einrichtung unten am Fire TV erledigen, dann suchen.", color = Color.Gray)
        }

        when (val s = vm.state) {
            ConnState.Connecting -> Text(
                "Verbinde … Beim ersten Mal erscheint auf dem Fernseher „USB-Debugging zulassen?“ – " +
                    "„Immer von diesem Computer zulassen“ anhaken und OK drücken."
            )
            is ConnState.Error -> Text("Fehler: ${s.message}", color = MaterialTheme.colorScheme.error)
            else -> {}
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Einmalig am Fire TV einrichten", fontWeight = FontWeight.Bold)
                Text("1. Einstellungen → Mein Fire TV → Info → 7× auf den Gerätenamen klicken (Entwickleroptionen werden freigeschaltet).")
                Text("2. Einstellungen → Mein Fire TV → Entwickleroptionen → ADB-Debugging: EIN.")
                Text("3. IP-Adresse findest du unter Mein Fire TV → Info → Netzwerk.")
                Text("4. Handy und Fire TV müssen im selben WLAN sein.")
            }
        }
    }
}

/* ---------------------------- Fernbedienung ---------------------------- */

@Composable
private fun RemoteContent(vm: RemoteViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            listOf("Tasten", "Touchpad", "Apps").forEachIndexed { i, title ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
            }
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Obere Reihe: immer sichtbar
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                RoundKey(Icons.Filled.PowerSettingsNew, "Power", tint = Color(0xFFFF5252)) { vm.key(K.POWER) }
                RoundKey(Icons.Filled.Settings, "Einstellungen") { vm.openSettings() }
            }
            when (tab) {
                0 -> ButtonsPanel(vm)
                1 -> TouchpadPanel(vm, Modifier.weight(1f))
                else -> AppsPanel(vm, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NavRow(vm: RemoteViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") { vm.key(K.BACK) }
        RoundKey(Icons.Filled.Home, "Home") { vm.key(K.HOME) }
        RoundKey(Icons.Filled.Menu, "Menü") { vm.key(K.MENU) }
    }
}

@Composable
private fun MediaRows(vm: RemoteViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.Filled.FastRewind, "Zurückspulen", repeat = true) { vm.key(K.REWIND) }
        RoundKey(Icons.Filled.PlayArrow, "Play/Pause") { vm.key(K.PLAY_PAUSE) }
        RoundKey(Icons.Filled.FastForward, "Vorspulen", repeat = true) { vm.key(K.FAST_FORWARD) }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.AutoMirrored.Filled.VolumeDown, "Leiser", repeat = true) { vm.key(K.VOL_DOWN) }
        RoundKey(Icons.AutoMirrored.Filled.VolumeOff, "Stumm") { vm.key(K.MUTE) }
        RoundKey(Icons.AutoMirrored.Filled.VolumeUp, "Lauter", repeat = true) { vm.key(K.VOL_UP) }
    }
}

@Composable
private fun ButtonsPanel(vm: RemoteViewModel) {
    NavRow(vm)
    DPad(vm)
    MediaRows(vm)
}

@Composable
private fun DPad(vm: RemoteViewModel) {
    Box(
        Modifier.size(250.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val arrow = Modifier.size(72.dp)
        PressKey(arrow.align(Alignment.TopCenter), CircleShape, repeat = true, onAction = { vm.key(K.UP) }) {
            Icon(Icons.Filled.KeyboardArrowUp, "Hoch", Modifier.size(40.dp))
        }
        PressKey(arrow.align(Alignment.BottomCenter), CircleShape, repeat = true, onAction = { vm.key(K.DOWN) }) {
            Icon(Icons.Filled.KeyboardArrowDown, "Runter", Modifier.size(40.dp))
        }
        PressKey(arrow.align(Alignment.CenterStart), CircleShape, repeat = true, onAction = { vm.key(K.LEFT) }) {
            Icon(Icons.Filled.KeyboardArrowLeft, "Links", Modifier.size(40.dp))
        }
        PressKey(arrow.align(Alignment.CenterEnd), CircleShape, repeat = true, onAction = { vm.key(K.RIGHT) }) {
            Icon(Icons.Filled.KeyboardArrowRight, "Rechts", Modifier.size(40.dp))
        }
        PressKey(
            Modifier.size(96.dp), CircleShape,
            background = MaterialTheme.colorScheme.primary,
            onAction = { vm.key(K.OK) }
        ) {
            Text("OK", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TouchpadPanel(vm: RemoteViewModel, modifier: Modifier) {
    val haptic = LocalHapticFeedback.current
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    vm.key(K.OK)
                })
            }
            .pointerInput(Unit) {
                // Jede ~60dp Wischstrecke = ein Schritt in die jeweilige Richtung
                val step = 60.dp.toPx()
                var acc = Offset.Zero
                detectDragGestures(
                    onDragStart = { acc = Offset.Zero },
                    onDrag = { change, drag ->
                        change.consume()
                        acc += drag
                        val horizontal = abs(acc.x) > abs(acc.y)
                        val dist = if (horizontal) acc.x else acc.y
                        if (abs(dist) >= step) {
                            val code = when {
                                horizontal && dist > 0 -> K.RIGHT
                                horizontal -> K.LEFT
                                dist > 0 -> K.DOWN
                                else -> K.UP
                            }
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.key(code)
                            acc = Offset.Zero
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            "Wischen zum Navigieren\nTippen = OK",
            color = Color.Gray,
            style = MaterialTheme.typography.bodyLarge
        )
    }
    NavRow(vm)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.AutoMirrored.Filled.VolumeDown, "Leiser", repeat = true) { vm.key(K.VOL_DOWN) }
        RoundKey(Icons.Filled.PlayArrow, "Play/Pause") { vm.key(K.PLAY_PAUSE) }
        RoundKey(Icons.AutoMirrored.Filled.VolumeUp, "Lauter", repeat = true) { vm.key(K.VOL_UP) }
    }
}

@Composable
private fun AppsPanel(vm: RemoteViewModel, modifier: Modifier) {
    LaunchedEffect(Unit) { if (vm.apps.isEmpty()) vm.loadApps() }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Apps, null)
            Spacer(Modifier.width(8.dp))
            Text("Installierte Apps", Modifier.weight(1f), fontWeight = FontWeight.Bold)
            IconButton(onClick = { vm.loadApps() }) { Icon(Icons.Filled.Refresh, "Neu laden") }
        }
        if (vm.apps.isEmpty()) {
            Text("Lade App-Liste …", color = Color.Gray)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(vm.apps) { pkg ->
                Card(Modifier.fillMaxWidth().clickable { vm.launchApp(pkg) }) {
                    Column(Modifier.padding(14.dp)) {
                        Text(prettyName(pkg), fontWeight = FontWeight.SemiBold)
                        Text(pkg, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    }
                }
            }
        }
    }
}

private val knownApps = mapOf(
    "com.netflix.ninja" to "Netflix",
    "com.amazon.firebat" to "Prime Video",
    "com.amazon.avod" to "Prime Video",
    "com.amazon.firetv.youtube" to "YouTube",
    "com.google.android.youtube.tv" to "YouTube",
    "com.disney.disneyplus" to "Disney+",
    "com.spotify.tv.android" to "Spotify",
    "de.swr.ardplayer" to "ARD Mediathek",
    "com.zdf.android.mediathek" to "ZDFmediathek",
    "tv.twitch.android.app" to "Twitch",
    "org.xbmc.kodi" to "Kodi",
    "com.plexapp.android" to "Plex"
)

private fun prettyName(pkg: String): String =
    knownApps[pkg] ?: pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }

/* ---------------------------- Tastatur ---------------------------- */

@Composable
private fun KeyboardDialog(vm: RemoteViewModel, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Text an TV senden") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    placeholder = { Text("z. B. Suchbegriff") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.text(text); text = "" }),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "Zuerst auf dem TV ein Suchfeld auswählen. Umlaute werden nicht unterstützt.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { vm.key(K.DEL) }) {
                        Icon(Icons.AutoMirrored.Filled.Backspace, "Löschen")
                    }
                    OutlinedButton(onClick = { vm.key(K.ENTER) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { vm.text(text); text = "" }) { Text("Senden") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Schließen") } }
    )
}

/* ---------------------------- Bausteine ---------------------------- */

@Composable
private fun RoundKey(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    repeat: Boolean = false,
    onClick: () -> Unit
) {
    PressKey(
        Modifier.size(64.dp).aspectRatio(1f), CircleShape,
        background = MaterialTheme.colorScheme.surfaceVariant,
        repeat = repeat, onAction = onClick
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(28.dp))
    }
}

/** Taste mit Vibration; mit repeat = true wird beim Gedrückthalten wiederholt. */
@Composable
private fun PressKey(
    modifier: Modifier,
    shape: Shape,
    background: Color = Color.Transparent,
    repeat: Boolean = false,
    onAction: () -> Unit,
    content: @Composable () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val action by rememberUpdatedState(onAction)
    var pressed by remember { mutableStateOf(false) }
    Box(
        modifier
            .clip(shape)
            .background(if (pressed) background.copy(alpha = 0.6f).compositeOverGray() else background)
            .pointerInput(repeat) {
                detectTapGestures(onPress = {
                    pressed = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    action()
                    val job = if (repeat) scope.launch {
                        delay(450)
                        while (isActive) {
                            action()
                            delay(150)
                        }
                    } else null
                    tryAwaitRelease()
                    job?.cancel()
                    pressed = false
                })
            },
        contentAlignment = Alignment.Center
    ) { content() }
}

private fun Color.compositeOverGray(): Color =
    if (alpha == 0f) Color(0x33FFFFFF) else this

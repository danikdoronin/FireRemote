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
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material3.Switch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Pin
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
    var device by rememberSaveable { mutableIntStateOf(0) }   // 0 = Fire TV, 1 = Samsung, 2 = LG
    val state = vm.state

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Fire Remote", fontWeight = FontWeight.Bold)
                        if (device == 0) {
                            Text(
                                when (state) {
                                    is ConnState.Connected -> "Verbunden: ${state.name} · ${if (state.mode == Mode.PIN) "PIN" else "ADB"}"
                                    ConnState.Connecting -> "Verbinde …"
                                    else -> "Nicht verbunden"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state is ConnState.Connected) MaterialTheme.colorScheme.primary
                                else Color.Gray
                            )
                        } else {
                            Text(
                                when {
                                    device == 2 && vm.lgState is LgState.Connected -> "LG TV · Infrarot + WLAN"
                                    vm.irAvailable -> "${if (device == 2) "LG" else "Samsung"} TV · Infrarot"
                                    else -> "Kein Infrarot-Sender"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (vm.irAvailable) MaterialTheme.colorScheme.primary else Color.Gray
                            )
                        }
                    }
                },
                actions = {
                    if (device == 2 && vm.lgState is LgState.Connected) {
                        IconButton(onClick = { showKeyboard = true }) {
                            Icon(Icons.Filled.Keyboard, "Tastatur")
                        }
                    }
                    if (device == 0 && state is ConnState.Connected) {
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
        Column(Modifier.padding(padding).fillMaxSize()) {
            // Geräte-Umschalter
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DeviceChip("Fire TV", Icons.Filled.Tv, device == 0, Modifier.weight(1f)) { device = 0 }
                DeviceChip("Samsung", Icons.Filled.SettingsRemote, device == 1, Modifier.weight(1f)) { device = 1 }
                DeviceChip("LG", Icons.Filled.SettingsRemote, device == 2, Modifier.weight(1f)) { device = 2 }
            }
            Box(Modifier.fillMaxSize()) {
                when {
                    device == 1 -> TvContent(vm, TvBrand.SAMSUNG)
                    device == 2 -> TvContent(vm, TvBrand.LG)
                    state is ConnState.Connected -> RemoteContent(vm)
                    else -> ConnectContent(vm)
                }
            }
        }
    }

    if (showKeyboard) {
        if (device == 2) LgKeyboardDialog(vm) { showKeyboard = false }
        else KeyboardDialog(vm) { showKeyboard = false }
    }
}

/* ---------------------------- Verbinden ---------------------------- */

@Composable
private fun ConnectContent(vm: RemoteViewModel) {
    val pinMode = vm.mode == Mode.PIN
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            "Mit Fire TV verbinden",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        // Verbindungsart
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeviceChip("Mit PIN", Icons.Filled.Pin, pinMode, Modifier.weight(1f)) { vm.selectMode(Mode.PIN) }
            DeviceChip("Über ADB", Icons.Filled.DeveloperMode, !pinMode, Modifier.weight(1f)) { vm.selectMode(Mode.ADB) }
        }
        Text(
            if (pinMode) "Wie BoostVision: Der Fernseher zeigt eine PIN an, die du hier eingibst. Keine Entwickleroptionen nötig."
            else "Über die Entwickler-Schnittstelle. Etwas schneller, App-Liste und Löschen-Taste funktionieren.",
            style = MaterialTheme.typography.bodySmall, color = Color.Gray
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
            } else Text("Geräte im WLAN suchen")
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

        when (val s = vm.state) {
            ConnState.Connecting -> Text(
                if (pinMode) "Verbinde … Schläft der Fire TV, wird er geweckt – das kann bis zu 40 Sekunden dauern."
                else "Verbinde … Beim ersten Mal erscheint auf dem Fernseher „USB-Debugging zulassen?“ – " +
                    "„Immer von diesem Computer zulassen“ anhaken und OK drücken."
            )
            is ConnState.Error -> Text("Fehler: ${s.message}", color = MaterialTheme.colorScheme.error)
            else -> {}
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (pinMode) {
                    Text("So geht's", fontWeight = FontWeight.Bold)
                    Text("1. Fire TV einschalten, Handy im selben WLAN.")
                    Text("2. „Geräte im WLAN suchen“ und den Fire TV antippen – oder IP eingeben (Mein Fire TV → Info → Netzwerk).")
                    Text("3. Die 4-stellige PIN vom Fernseher hier eingeben. Fertig – das merkt sich die App.")
                } else {
                    Text("Einmalig am Fire TV einrichten", fontWeight = FontWeight.Bold)
                    Text("1. Einstellungen → Mein Fire TV → Info → 7× auf den Gerätenamen klicken (Entwickleroptionen werden freigeschaltet).")
                    Text("2. Einstellungen → Mein Fire TV → Entwickleroptionen → ADB-Debugging: EIN.")
                    Text("3. IP-Adresse findest du unter Mein Fire TV → Info → Netzwerk.")
                    Text("4. Handy und Fire TV müssen im selben WLAN sein.")
                }
            }
        }
    }

    (vm.state as? ConnState.NeedPin)?.let { PinDialog(vm) }
}

@Composable
private fun PinDialog(vm: RemoteViewModel) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.cancelPin() },
        title = { Text("PIN eingeben") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Gib die PIN ein, die jetzt auf dem Fernseher angezeigt wird.")
                OutlinedTextField(
                    value = pin,
                    onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8) },
                    singleLine = true,
                    placeholder = { Text("1234") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (pin.isNotEmpty()) vm.submitPin(pin) }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { vm.submitPin(pin) }, enabled = pin.length >= 4) { Text("Koppeln") }
        },
        dismissButton = { TextButton(onClick = { vm.cancelPin() }) { Text("Abbrechen") } }
    )
}

/* ---------------------------- Fernbedienung ---------------------------- */

@Composable
private fun RemoteContent(vm: RemoteViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            listOf("Tasten", "Touchpad", "Apps").forEachIndexed { i, title ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
            }
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (tab) {
                0 -> Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) { ButtonsPanel(vm) }
                1 -> {
                    TopRow(vm)
                    TouchpadPanel(vm, Modifier.weight(1f))
                }
                else -> {
                    TopRow(vm)
                    AppsPanel(vm, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TopRow(vm: RemoteViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        RoundKey(Icons.Filled.PowerSettingsNew, "Power", tint = Color(0xFFFF5252)) { vm.power() }
        RoundKey(Icons.Filled.Settings, "Einstellungen") { vm.openSettings() }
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
private fun VolumeRow(vm: RemoteViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.AutoMirrored.Filled.VolumeDown, "Leiser", repeat = true) { vm.volumeDown() }
        RoundKey(Icons.AutoMirrored.Filled.VolumeOff, "Stumm") { vm.mute() }
        RoundKey(Icons.AutoMirrored.Filled.VolumeUp, "Lauter", repeat = true) { vm.volumeUp() }
    }
}

@Composable
private fun MediaRows(vm: RemoteViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.Filled.FastRewind, "Zurückspulen", repeat = true) { vm.key(K.REWIND) }
        RoundKey(Icons.Filled.PlayArrow, "Play/Pause") { vm.key(K.PLAY_PAUSE) }
        RoundKey(Icons.Filled.FastForward, "Vorspulen", repeat = true) { vm.key(K.FAST_FORWARD) }
    }
    VolumeRow(vm)
}

/** Schnellzugriff: YouTube, Netflix, Prime Video */
@Composable
private fun QuickAppsRow(vm: RemoteViewModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        QuickAppButton("YouTube", Color(0xFFE53935), Modifier.weight(1f)) {
            vm.quickLaunch(
                "YouTube",
                listOf("com.amazon.firetv.youtube", "com.google.android.youtube.tv", "com.amazon.firetv.youtube.tv")
            )
        }
        QuickAppButton("Netflix", Color(0xFFB71C1C), Modifier.weight(1f)) {
            vm.quickLaunch("Netflix", listOf("com.netflix.ninja"))
        }
        QuickAppButton("Prime", Color(0xFF1E88E5), Modifier.weight(1f)) {
            vm.quickLaunch(
                "Prime Video",
                listOf("com.amazon.firebat", "com.amazon.avod", "com.amazon.amazonvideo.livingroom")
            )
        }
    }
}

@Composable
private fun QuickAppButton(label: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    PressKey(
        modifier.height(52.dp), RoundedCornerShape(26.dp),
        background = color,
        onAction = onClick
    ) {
        Text(label, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ButtonsPanel(vm: RemoteViewModel) {
    TopRow(vm)
    NavRow(vm)
    DPad(
        onUp = { vm.key(K.UP) }, onDown = { vm.key(K.DOWN) },
        onLeft = { vm.key(K.LEFT) }, onRight = { vm.key(K.RIGHT) },
        onOk = { vm.key(K.OK) }
    )
    MediaRows(vm)
    QuickAppsRow(vm)
}

@Composable
private fun DPad(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit
) {
    Box(
        Modifier.size(230.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val arrow = Modifier.size(68.dp)
        PressKey(arrow.align(Alignment.TopCenter), CircleShape, repeat = true, onAction = onUp) {
            Icon(Icons.Filled.KeyboardArrowUp, "Hoch", Modifier.size(40.dp))
        }
        PressKey(arrow.align(Alignment.BottomCenter), CircleShape, repeat = true, onAction = onDown) {
            Icon(Icons.Filled.KeyboardArrowDown, "Runter", Modifier.size(40.dp))
        }
        PressKey(arrow.align(Alignment.CenterStart), CircleShape, repeat = true, onAction = onLeft) {
            Icon(Icons.Filled.KeyboardArrowLeft, "Links", Modifier.size(40.dp))
        }
        PressKey(arrow.align(Alignment.CenterEnd), CircleShape, repeat = true, onAction = onRight) {
            Icon(Icons.Filled.KeyboardArrowRight, "Rechts", Modifier.size(40.dp))
        }
        PressKey(
            Modifier.size(90.dp), CircleShape,
            background = MaterialTheme.colorScheme.primary,
            onAction = onOk
        ) {
            Text("OK", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
        }
    }
}

/* ---------------------------- Fernseher per Infrarot (Samsung, LG) ---------------------------- */

@Composable
private fun TvContent(vm: RemoteViewModel, brand: TvBrand) {
    var tab by rememberSaveable(brand) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            listOf("Tasten", "Touchpad").forEachIndexed { i, title ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
            }
        }
        if (brand == TvBrand.LG) LgWlanBar(vm)
        if (tab == 0) TvButtons(vm, brand)
        else if (brand == TvBrand.LG && vm.lgState is LgState.Connected) LgMousepad(vm)
        else TvTouchpad(vm, brand)
    }
}

@Composable
private fun TvTouchpad(vm: RemoteViewModel, brand: TvBrand) {
    val c = brand.codes
    val send: (Long) -> Unit = { vm.tv(brand, it) }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundKey(Icons.Filled.PowerSettingsNew, "TV an/aus", tint = Color(0xFF4CAF50)) { send(c.power) }
            RoundKey(Icons.AutoMirrored.Filled.Input, "Quelle") { send(c.source) }
        }
        SwipePad(
            Modifier.weight(1f),
            onUp = { send(c.up) }, onDown = { send(c.down) },
            onLeft = { send(c.left) }, onRight = { send(c.right) },
            onOk = { send(c.ok) }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.AutoMirrored.Filled.Undo, "Zurück") { send(c.back) }
            RoundKey(Icons.Filled.Home, "Home") { send(c.home) }
            RoundKey(Icons.Filled.Close, "Exit") { send(c.exit) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.AutoMirrored.Filled.VolumeDown, "Leiser", repeat = true) { send(c.volDown) }
            RoundKey(Icons.AutoMirrored.Filled.VolumeOff, "Stumm") { send(c.mute) }
            RoundKey(Icons.AutoMirrored.Filled.VolumeUp, "Lauter", repeat = true) { send(c.volUp) }
        }
    }
}

@Composable
private fun TvButtons(vm: RemoteViewModel, brand: TvBrand) {
    val c = brand.codes
    val send: (Long) -> Unit = { vm.tv(brand, it) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!vm.irAvailable) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "Dieses Handy hat keinen Infrarot-Sender. Die TV-Steuerung funktioniert nur mit IR (z. B. Xiaomi/Redmi/Poco).",
                    Modifier.padding(16.dp)
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.Filled.PowerSettingsNew, "TV an/aus", tint = Color(0xFF4CAF50)) { send(c.power) }
            RoundKey(Icons.AutoMirrored.Filled.Input, "Quelle") { send(c.source) }
            RoundKey(if (brand == TvBrand.LG) Icons.Filled.Settings else Icons.Filled.Menu, "Menü") { send(c.menu) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.Filled.Home, "Home") { send(c.home) }
            RoundKey(Icons.Filled.Close, "Exit") { send(c.exit) }
            RoundKey(Icons.AutoMirrored.Filled.Undo, "Zurück") { send(c.back) }
        }
        DPad(
            onUp = { send(c.up) }, onDown = { send(c.down) },
            onLeft = { send(c.left) }, onRight = { send(c.right) },
            onOk = { send(c.ok) }
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            VerticalPill("CH", Icons.Filled.KeyboardArrowUp, Icons.Filled.KeyboardArrowDown,
                onTop = { send(c.chUp) }, onBottom = { send(c.chDown) })
            RoundKey(Icons.AutoMirrored.Filled.VolumeOff, "Stumm") { send(c.mute) }
            VerticalPill("VOL", Icons.Filled.Add, Icons.Filled.Remove,
                onTop = { send(c.volUp) }, onBottom = { send(c.volDown) })
        }
        if (vm.irAvailable) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Power-, Lautstärke- und Stumm-Taste im Fire-TV-Bereich steuern den ${brand.label}",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Switch(checked = vm.linkedTv == brand, onCheckedChange = { vm.setLinked(brand, it) })
            }
        }
    }
}

@Composable
private fun VerticalPill(
    label: String,
    topIcon: ImageVector,
    bottomIcon: ImageVector,
    onTop: () -> Unit,
    onBottom: () -> Unit
) {
    Column(
        Modifier.width(64.dp).clip(RoundedCornerShape(32.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PressKey(Modifier.size(64.dp), CircleShape, repeat = true, onAction = onTop) {
            Icon(topIcon, "$label hoch", Modifier.size(28.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
        PressKey(Modifier.size(64.dp), CircleShape, repeat = true, onAction = onBottom) {
            Icon(bottomIcon, "$label runter", Modifier.size(28.dp))
        }
    }
}

@Composable
private fun DeviceChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(bg).clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = fg)
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TouchpadPanel(vm: RemoteViewModel, modifier: Modifier) {
    SwipePad(
        modifier,
        onUp = { vm.key(K.UP) }, onDown = { vm.key(K.DOWN) },
        onLeft = { vm.key(K.LEFT) }, onRight = { vm.key(K.RIGHT) },
        onOk = { vm.key(K.OK) }
    )
    var showKeyboard by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") { vm.key(K.BACK) }
        RoundKey(Icons.Filled.Home, "Home") { vm.key(K.HOME) }
        RoundKey(Icons.Filled.Keyboard, "Tastatur", tint = MaterialTheme.colorScheme.primary) { showKeyboard = true }
        RoundKey(Icons.Filled.Menu, "Menü") { vm.key(K.MENU) }
    }
    if (showKeyboard) KeyboardDialog(vm) { showKeyboard = false }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundKey(Icons.AutoMirrored.Filled.VolumeDown, "Leiser", repeat = true) { vm.volumeDown() }
        RoundKey(Icons.Filled.PlayArrow, "Play/Pause") { vm.key(K.PLAY_PAUSE) }
        RoundKey(Icons.AutoMirrored.Filled.VolumeUp, "Lauter", repeat = true) { vm.volumeUp() }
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
        val pinMode = (vm.state as? ConnState.Connected)?.mode == Mode.PIN
        val list = if (pinMode) knownApps.keys.toList() else vm.apps
        if (pinMode) {
            Text("Im PIN-Modus kann die App-Liste nicht gelesen werden – hier bekannte Apps zum Starten:", color = Color.Gray)
        } else if (vm.apps.isEmpty()) {
            Text("Lade App-Liste …", color = Color.Gray)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list) { pkg ->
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

/** Wischfläche: wischen = Pfeiltasten (je ~60 dp ein Schritt), tippen = OK. */
@Composable
private fun SwipePad(
    modifier: Modifier,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onLeft: () -> Unit,
    onRight: () -> Unit,
    onOk: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val up by rememberUpdatedState(onUp)
    val down by rememberUpdatedState(onDown)
    val left by rememberUpdatedState(onLeft)
    val right by rememberUpdatedState(onRight)
    val ok by rememberUpdatedState(onOk)
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    ok()
                })
            }
            .pointerInput(Unit) {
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
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when {
                                horizontal && dist > 0 -> right()
                                horizontal -> left()
                                dist > 0 -> down()
                                else -> up()
                            }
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
}

/* ---------------------------- LG über WLAN ---------------------------- */

@Composable
private fun LgWlanBar(vm: RemoteViewModel) {
    var showConnect by remember { mutableStateOf(false) }
    val st = vm.lgState
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Filled.Wifi, null, Modifier.size(20.dp),
            tint = if (st is LgState.Connected) MaterialTheme.colorScheme.primary else Color.Gray
        )
        Spacer(Modifier.width(10.dp))
        Text(
            when (st) {
                is LgState.Connected -> "WLAN verbunden: Tastatur & Maus bereit"
                is LgState.Connecting -> if (st.prompt) "Am Fernseher „Zulassen“ wählen …" else "Verbinde …"
                is LgState.Error -> st.message
                LgState.Disconnected -> "WLAN: für Tastatur & Mauszeiger"
            },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = if (st is LgState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        when (st) {
            is LgState.Connected -> TextButton(onClick = { vm.lgDisconnect() }) { Text("Trennen") }
            is LgState.Connecting -> CircularProgressIndicator(Modifier.size(20.dp).padding(end = 6.dp), strokeWidth = 2.dp)
            else -> TextButton(onClick = { showConnect = true }) { Text("Verbinden") }
        }
    }
    if (showConnect) LgConnectDialog(vm) { showConnect = false }
}

@Composable
private fun LgConnectDialog(vm: RemoteViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("LG über WLAN verbinden") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "LG einschalten (Handy im selben WLAN). Beim ersten Mal fragt der Fernseher, ob er die Verbindung zulassen soll – mit der Fernbedienung bestätigen.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = vm.lgHost,
                    onValueChange = { vm.lgHost = it },
                    label = { Text("IP-Adresse des LG") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = { vm.lgScan() }, enabled = !vm.lgScanning, modifier = Modifier.fillMaxWidth()) {
                    if (vm.lgScanning) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Suche …")
                    } else Text("LG im WLAN suchen")
                }
                vm.lgFound.forEach { ip ->
                    Card(Modifier.fillMaxWidth().clickable { vm.lgHost = ip; vm.lgConnect(ip); onDismiss() }) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Tv, null)
                            Spacer(Modifier.width(12.dp))
                            Text(ip)
                        }
                    }
                }
                Text(
                    "IP-Adresse am LG: Einstellungen → Allgemein → Netzwerk → WLAN → Erweitert.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray
                )
            }
        },
        confirmButton = {
            Button(onClick = { vm.lgConnect(); onDismiss() }, enabled = vm.lgHost.isNotBlank()) { Text("Verbinden") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

/** Echtes Touchpad: Finger bewegen = Mauszeiger, tippen = klicken, rechter Streifen = scrollen. */
@Composable
private fun LgMousepad(vm: RemoteViewModel) {
    val c = TvBrand.LG.codes
    var showKeyboard by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.weight(1f).fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.lgClick()
                        })
                    }
                    .pointerInput(Unit) {
                        val factor = 1.0f   // Handy-Pixel -> Zeiger-Schritte
                        var restX = 0f
                        var restY = 0f
                        detectDragGestures { change, drag ->
                            change.consume()
                            restX += drag.x * factor
                            restY += drag.y * factor
                            val dx = restX.toInt()
                            val dy = restY.toInt()
                            if (dx != 0 || dy != 0) {
                                vm.lgMove(dx, dy)
                                restX -= dx
                                restY -= dy
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("Finger bewegen = Zeiger\nTippen = Klick", color = Color.Gray, style = MaterialTheme.typography.bodyLarge)
            }
            // Scroll-Streifen
            Box(
                Modifier.width(52.dp).fillMaxSize()
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .pointerInput(Unit) {
                        val step = 24.dp.toPx()
                        var acc = 0f
                        detectDragGestures { change, drag ->
                            change.consume()
                            acc += drag.y
                            if (abs(acc) >= step) {
                                vm.lgScroll(if (acc > 0) 1 else -1)
                                acc = 0f
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.UnfoldMore, "Scrollen", tint = Color.Gray)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.AutoMirrored.Filled.Undo, "Zurück") { vm.tv(TvBrand.LG, c.back) }
            RoundKey(Icons.Filled.Home, "Home") { vm.tv(TvBrand.LG, c.home) }
            RoundKey(Icons.Filled.Keyboard, "Tastatur", tint = MaterialTheme.colorScheme.primary) { showKeyboard = true }
            RoundKey(Icons.Filled.Close, "Exit") { vm.tv(TvBrand.LG, c.exit) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RoundKey(Icons.AutoMirrored.Filled.VolumeDown, "Leiser", repeat = true) { vm.tv(TvBrand.LG, c.volDown) }
            RoundKey(Icons.AutoMirrored.Filled.VolumeOff, "Stumm") { vm.tv(TvBrand.LG, c.mute) }
            RoundKey(Icons.AutoMirrored.Filled.VolumeUp, "Lauter", repeat = true) { vm.tv(TvBrand.LG, c.volUp) }
        }
    }
    if (showKeyboard) LgKeyboardDialog(vm) { showKeyboard = false }
}

/* ---------------------------- Tastatur ---------------------------- */

@Composable
private fun KeyboardDialog(vm: RemoteViewModel, onDismiss: () -> Unit) {
    val pinMode = (vm.state as? ConnState.Connected)?.mode == Mode.PIN
    LiveKeyboardDialog(
        onText = { vm.text(it) },
        onDelete = { n -> repeat(n) { vm.key(K.DEL) } },
        onEnter = { vm.key(K.ENTER) },
        note = "Zuerst auf dem TV ein Suchfeld auswählen – jeder Buchstabe erscheint sofort auf dem TV." +
            if (pinMode) " Löschen geht im PIN-Modus nur über die TV-Tastatur." else "",
        onDismiss = onDismiss
    )
}

@Composable
private fun LgKeyboardDialog(vm: RemoteViewModel, onDismiss: () -> Unit) {
    LiveKeyboardDialog(
        onText = { vm.lgText(it) },
        onDelete = { vm.lgDelete(it) },
        onEnter = { vm.lgEnter() },
        note = "Zuerst auf dem LG ein Eingabefeld auswählen – jeder Buchstabe erscheint sofort auf dem TV.",
        onDismiss = onDismiss
    )
}

/** Live-Tastatur: jede Änderung im Feld wird sofort an den Fernseher geschickt. */
@Composable
private fun LiveKeyboardDialog(
    onText: (String) -> Unit,
    onDelete: (Int) -> Unit,
    onEnter: () -> Unit,
    note: String,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(200)
        runCatching { focus.requestFocus() }   // Handy-Tastatur sofort öffnen
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tastatur") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { new ->
                        val prefix = text.commonPrefixWith(new).length
                        val removed = text.length - prefix
                        val added = new.substring(prefix)
                        if (removed > 0) onDelete(removed)
                        if (added.isNotEmpty()) onText(added)
                        text = new
                    },
                    singleLine = true,
                    placeholder = { Text("Einfach lostippen …") },
                    keyboardOptions = KeyboardOptions(
                        autoCorrectEnabled = false,
                        capitalization = KeyboardCapitalization.None,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(onSearch = { onEnter() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
                Text(note, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = {
                        onDelete(1)
                        text = text.dropLast(1)
                    }) {
                        Icon(Icons.AutoMirrored.Filled.Backspace, "Löschen")
                    }
                    OutlinedButton(onClick = onEnter) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Fertig") }
        }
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
        Modifier.size(60.dp).aspectRatio(1f), CircleShape,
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

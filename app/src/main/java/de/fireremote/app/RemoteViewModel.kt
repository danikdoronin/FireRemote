package de.fireremote.app

import android.app.Application
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** PIN = wie BoostVision / offizielle App (kein ADB nötig), ADB = über Entwickleroptionen. */
enum class Mode { PIN, ADB }

sealed interface LgState {
    data object Disconnected : LgState
    data class Connecting(val prompt: Boolean) : LgState
    data class Connected(val name: String) : LgState
    data class Error(val message: String) : LgState
}

sealed interface ConnState {
    data object Disconnected : ConnState
    data object Connecting : ConnState
    data class NeedPin(val host: String) : ConnState
    data class Connected(val name: String, val host: String, val mode: Mode) : ConnState
    data class Error(val message: String) : ConnState
}

class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val adbClient = FireTvController(app)
    private val pinClient = FireTvPinClient(prefs)

    // Ein Thread für alle Befehle -> Tastendrücke kommen in der richtigen Reihenfolge an
    private val executor = Executors.newSingleThreadExecutor()
    private val worker = executor.asCoroutineDispatcher()
    private val pending = AtomicInteger(0)

    var state by mutableStateOf<ConnState>(ConnState.Disconnected)
        private set
    var host by mutableStateOf(prefs.getString("host", "") ?: "")
    var mode by mutableStateOf(
        runCatching { Mode.valueOf(prefs.getString("mode", "PIN")!!) }.getOrDefault(Mode.PIN)
    )
        private set
    var scanning by mutableStateOf(false)
        private set
    val found = mutableStateListOf<String>()
    var apps by mutableStateOf<List<String>>(emptyList())
        private set

    private val connectedMode: Mode?
        get() = (state as? ConnState.Connected)?.mode

    fun selectMode(m: Mode) {
        mode = m
        prefs.edit().putString("mode", m.name).apply()
        if (state is ConnState.Error || state is ConnState.NeedPin) state = ConnState.Disconnected
    }

    /* ---------- Verbinden ---------- */

    fun connect(target: String = host) {
        val t = target.trim()
        if (t.isEmpty()) return
        host = t
        prefs.edit().putString("host", t).apply()
        userDisconnected = false
        autoJob?.cancel()
        state = ConnState.Connecting
        viewModelScope.launch { state = doConnect(t) }
    }

    private suspend fun doConnect(t: String): ConnState = try {
        if (mode == Mode.ADB) {
            ConnState.Connected(withContext(worker) { adbClient.connect(t) }, t, Mode.ADB)
        } else {
            connectPinOrFallback(t)
        }
    } catch (e: FireTvPinClient.PairingRequired) {
        ConnState.NeedPin(t)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Throwable) {
        ConnState.Error(friendly(e))
    }

    /* ---------- Automatisch neu verbinden ---------- */

    private var autoJob: Job? = null
    private var userDisconnected = false

    /** App kommt in den Vordergrund (oder startet): ggf. still neu verbinden. */
    fun onAppForeground() {
        if (lgState is LgState.Disconnected || lgState is LgState.Error) lgAutoConnect()
        if (state is ConnState.Disconnected || state is ConnState.Error) autoReconnect()
    }

    /** Bis zu 3 Versuche im Abstand von 5 s – ohne dass der Nutzer etwas drücken muss. */
    private fun autoReconnect() {
        val h = host.trim()
        if (h.isEmpty() || userDisconnected) return
        if (mode == Mode.PIN && !pinClient.hasToken(h)) return   // nie ungefragt eine PIN auf dem TV anzeigen
        if (autoJob?.isActive == true) return
        autoJob = viewModelScope.launch {
            repeat(3) { attempt ->
                state = ConnState.Connecting
                val result = doConnect(h)
                if (result is ConnState.NeedPin) {
                    state = result
                    return@launch
                }
                state = result
                if (result is ConnState.Connected) {
                    if (attempt > 0 || reconnecting) notify("Wieder verbunden")
                    reconnecting = false
                    return@launch
                }
                delay(5000)
            }
            reconnecting = false
        }
    }

    private var reconnecting = false

    /**
     * PIN-Verbindung. Hängt die PIN-Schnittstelle (z. B. während ein Film läuft),
     * wird automatisch ADB versucht – falls ADB-Debugging am Fire TV an ist.
     */
    private suspend fun connectPinOrFallback(t: String): ConnState {
        val pinAnswers = pinClient.hasToken(t) && withContext(worker) { pinClient.probe(t) }
        if (pinClient.hasToken(t) && !pinAnswers) {
            val adbName = withContext(worker) { runCatching { adbClient.connect(t) }.getOrNull() }
            if (adbName != null) {
                notify("PIN-Schnittstelle antwortet nicht – verbunden über ADB")
                return ConnState.Connected(adbName, t, Mode.ADB)
            }
        }
        val name = withContext(worker) { pinClient.connect(t).also { runCatching { pinClient.learnMac() } } }
        return ConnState.Connected(name, t, Mode.PIN)
    }

    private fun notify(msg: String) {
        Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
    }

    fun submitPin(pin: String) {
        val s = state as? ConnState.NeedPin ?: return
        state = ConnState.Connecting
        viewModelScope.launch {
            state = try {
                val name = withContext(worker) {
                    pinClient.verifyPin(pin).also { runCatching { pinClient.learnMac() } }
                }
                ConnState.Connected(name, s.host, Mode.PIN)
            } catch (e: Throwable) {
                ConnState.Error(friendly(e))
            }
        }
    }

    fun cancelPin() {
        state = ConnState.Disconnected
    }

    fun disconnect() {
        userDisconnected = true
        autoJob?.cancel()
        viewModelScope.launch(worker) {
            adbClient.disconnect()
            pinClient.disconnect()
        }
        state = ConnState.Disconnected
        apps = emptyList()
    }

    /* ---------- Befehle ---------- */

    fun key(code: Int) = send { m -> if (m == Mode.PIN) pinClient.key(code) else adbClient.key(code) }
    // Text nie verwerfen (sonst fehlen Buchstaben) -> droppable = false
    fun text(t: String) = send(droppable = false) { m -> if (m == Mode.PIN) pinClient.text(t) else adbClient.text(t) }
    fun launchApp(pkg: String) = send { m -> if (m == Mode.PIN) pinClient.launchFirst(listOf(pkg)) else adbClient.launch(pkg) }

    fun openSettings() {
        if (connectedMode == Mode.PIN) {
            quickLaunch("Einstellungen", listOf("com.amazon.tv.settings.v2", "com.amazon.tv.settings"))
        } else send { adbClient.openSettings() }
    }

    /* ---------- Schnellzugriff ---------- */

    fun quickLaunch(name: String, candidates: List<String>) {
        val m = connectedMode ?: return
        viewModelScope.launch(worker) {
            try {
                val ok = if (m == Mode.PIN) pinClient.launchFirst(candidates) else adbClient.launchFirst(candidates)
                if (!ok) withContext(Dispatchers.Main) {
                    Toast.makeText(getApplication(), "$name konnte nicht gestartet werden", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    state = ConnState.Error("Verbindung verloren: ${friendly(e)}")
                    reconnecting = true
                    autoReconnect()
                }
            }
        }
    }

    fun loadApps() {
        if (connectedMode != Mode.ADB) return
        viewModelScope.launch {
            runCatching { withContext(worker) { adbClient.listApps() } }
                .onSuccess { apps = it }
        }
    }

    /* ---------- Fernseher per Infrarot (Samsung, LG) ---------- */

    private val ir = IrTv(app)
    private val irExecutor = Executors.newSingleThreadExecutor()
    private val irDispatcher = irExecutor.asCoroutineDispatcher()
    val irAvailable = ir.available

    /** Welcher TV bekommt Power/Lautstärke/Stumm aus dem Fire-TV-Bereich (null = der Stick selbst). */
    var linkedTv by mutableStateOf(
        prefs.getString("linkedTv", null)?.let { n -> TvBrand.entries.firstOrNull { it.name == n } }
            ?: if (prefs.getBoolean("volumeViaTv", irAvailable)) TvBrand.SAMSUNG else null
    )
        private set

    fun setLinked(brand: TvBrand, enabled: Boolean) {
        linkedTv = if (enabled) brand else if (linkedTv == brand) null else linkedTv
        prefs.edit().putString("linkedTv", linkedTv?.name ?: "NONE").apply()
    }

    fun tv(brand: TvBrand, code: Long) {
        viewModelScope.launch(irDispatcher) { runCatching { ir.send(brand, code) } }
    }

    private fun linked(): TvBrand? = linkedTv.takeIf { irAvailable }

    fun volumeUp() = linked()?.let { tv(it, it.codes.volUp) } ?: key(FireTvController.VOL_UP)
    fun volumeDown() = linked()?.let { tv(it, it.codes.volDown) } ?: key(FireTvController.VOL_DOWN)
    fun power() = linked()?.let { tv(it, it.codes.power) } ?: key(FireTvController.POWER)
    fun mute() = linked()?.let { tv(it, it.codes.mute) } ?: key(FireTvController.MUTE)

    /* ---------- LG-Fernseher über WLAN (Tastatur + Mauszeiger) ---------- */

    private val lg = LgWebOsClient(prefs).also { client ->
        client.onCommandError = { why ->
            viewModelScope.launch(Dispatchers.Main) { notify("LG meldet: $why") }
        }
        client.onDisconnect = {
            viewModelScope.launch(Dispatchers.Main) {
                if (lgState is LgState.Connected) {
                    lgState = LgState.Error("Verbindung zum LG getrennt")
                    lgAutoConnect()
                }
            }
        }
    }
    var lgHost by mutableStateOf(prefs.getString("lg_host", "") ?: "")
    var lgState by mutableStateOf<LgState>(LgState.Disconnected)
        private set
    var lgScanning by mutableStateOf(false)
        private set
    val lgFound = mutableStateListOf<String>()
    private var lgJob: Job? = null
    private var lgUserDisconnected = false

    fun lgConnect(target: String = lgHost) {
        val t = target.trim()
        if (t.isEmpty()) return
        lgHost = t
        prefs.edit().putString("lg_host", t).apply()
        lgUserDisconnected = false
        lgJob?.cancel()
        lgJob = viewModelScope.launch { lgState = lgDoConnect(t) }
    }

    private suspend fun lgDoConnect(t: String): LgState {
        lgState = LgState.Connecting(prompt = false)
        return try {
            val name = withContext(Dispatchers.IO) {
                lg.connect(t) {
                    viewModelScope.launch(Dispatchers.Main) { lgState = LgState.Connecting(prompt = true) }
                }
            }
            LgState.Connected(name)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            LgState.Error(
                when (e) {
                    is java.net.ConnectException -> "LG nicht erreichbar – ist er an und im selben WLAN?"
                    else -> e.message ?: e.javaClass.simpleName
                }
            )
        }
    }

    fun lgDisconnect() {
        lgUserDisconnected = true
        lgJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) { lg.disconnect() }
        lgState = LgState.Disconnected
    }

    /** Still neu verbinden – nur, wenn der LG schon einmal zugelassen wurde. */
    private fun lgAutoConnect() {
        val h = lgHost.trim()
        if (h.isEmpty() || lgUserDisconnected || !lg.hasKey(h)) return
        if (lgJob?.isActive == true) return
        lgJob = viewModelScope.launch {
            repeat(3) {
                val r = lgDoConnect(h)
                lgState = r
                if (r is LgState.Connected) return@launch
                delay(5000)
            }
        }
    }

    fun lgScan() {
        if (lgScanning) return
        lgScanning = true
        lgFound.clear()
        viewModelScope.launch {
            try {
                NetworkScanner.scan(3000) { ip -> withContext(Dispatchers.Main) { if (ip !in lgFound) lgFound.add(ip) } }
                NetworkScanner.scan(3001) { ip -> withContext(Dispatchers.Main) { if (ip !in lgFound) lgFound.add(ip) } }
            } finally {
                lgScanning = false
            }
        }
    }

    private fun lgSend(block: () -> Unit) {
        if (lgState !is LgState.Connected) return
        try {
            block()
        } catch (e: Throwable) {
            lgState = LgState.Error("Verbindung zum LG getrennt")
            lgAutoConnect()
        }
    }

    fun lgText(t: String) = lgSend { lg.insertText(t) }
    fun lgDelete(n: Int) = lgSend { lg.deleteChars(n) }
    fun lgEnter() = lgSend { lg.enter() }
    fun lgMove(dx: Int, dy: Int) = lgSend { lg.move(dx, dy) }
    fun lgClick() = lgSend { lg.click() }
    fun lgScroll(dy: Int) = lgSend { lg.scroll(dy) }

    /* ---------- Suche im WLAN ---------- */

    fun scan() {
        if (scanning) return
        scanning = true
        found.clear()
        val port = if (mode == Mode.ADB) 5555 else FireTvPinClient.WAKE_PORT
        viewModelScope.launch {
            try {
                NetworkScanner.scan(port) { ip ->
                    withContext(Dispatchers.Main) { if (ip !in found) found.add(ip) }
                }
            } finally {
                scanning = false
            }
        }
    }

    /* ---------- intern ---------- */

    private fun send(droppable: Boolean = true, block: (Mode) -> Unit) {
        val m = connectedMode ?: return
        // Beim Gedrückthalten nicht zu viele Befehle stapeln (sonst "läuft" die Auswahl nach)
        if (droppable && pending.get() >= 2) return
        pending.incrementAndGet()
        val h = (state as? ConnState.Connected)?.host
        viewModelScope.launch(worker) {
            try {
                block(m)
            } catch (e: Throwable) {
                // PIN hängt? Dann still auf ADB umschalten und den Befehl dort wiederholen
                val switched = m == Mode.PIN && h != null && e !is FireTvPinClient.HttpStatus && runCatching {
                    val name = adbClient.connect(h)
                    block(Mode.ADB)
                    withContext(Dispatchers.Main) {
                        state = ConnState.Connected(name, h, Mode.ADB)
                        notify("PIN-Schnittstelle antwortet nicht – weiter über ADB")
                    }
                }.isSuccess
                if (!switched) withContext(Dispatchers.Main) {
                    state = ConnState.Error("Verbindung verloren: ${friendly(e)}")
                    reconnecting = true
                    autoReconnect()
                }
            } finally {
                pending.decrementAndGet()
            }
        }
    }

    private fun friendly(e: Throwable): String = when (e) {
        is java.net.ConnectException -> e.message?.takeIf { it.startsWith("Fire TV") }
            ?: "Fire TV nicht erreichbar – IP-Adresse und WLAN prüfen"
        is java.net.SocketTimeoutException -> "Zeitüberschreitung – ist der Fire TV an?"
        is java.net.NoRouteToHostException -> "Fire TV nicht im Netzwerk gefunden"
        else -> e.message ?: e.javaClass.simpleName
    }

    override fun onCleared() {
        adbClient.disconnect()
        lg.disconnect()
        executor.shutdown()
        irExecutor.shutdown()
    }

}

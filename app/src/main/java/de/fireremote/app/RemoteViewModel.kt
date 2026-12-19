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
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

sealed interface ConnState {
    data object Disconnected : ConnState
    data object Connecting : ConnState
    data class Connected(val name: String, val host: String) : ConnState
    data class Error(val message: String) : ConnState
}

class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val controller = FireTvController(app)

    // Ein Thread für alle ADB-Befehle -> Tastendrücke kommen in der richtigen Reihenfolge an
    private val executor = Executors.newSingleThreadExecutor()
    private val adb = executor.asCoroutineDispatcher()

    var state by mutableStateOf<ConnState>(ConnState.Disconnected)
        private set
    var host by mutableStateOf(prefs.getString("host", "") ?: "")
    var scanning by mutableStateOf(false)
        private set
    val found = mutableStateListOf<String>()
    var apps by mutableStateOf<List<String>>(emptyList())
        private set

    init {
        if (host.isNotBlank()) connect(host)
    }

    fun connect(target: String = host) {
        val t = target.trim()
        if (t.isEmpty()) return
        host = t
        prefs.edit().putString("host", t).apply()
        state = ConnState.Connecting
        viewModelScope.launch {
            state = try {
                val name = withContext(adb) { controller.connect(t) }
                ConnState.Connected(name, t)
            } catch (e: Throwable) {
                ConnState.Error(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    fun disconnect() {
        viewModelScope.launch(adb) { controller.disconnect() }
        state = ConnState.Disconnected
        apps = emptyList()
    }

    fun key(code: Int) = send { controller.key(code) }
    fun text(t: String) = send { controller.text(t) }
    fun openSettings() = send { controller.openSettings() }
    fun launchApp(pkg: String) = send { controller.launch(pkg) }

    /* ---------- Schnellzugriff ---------- */

    fun quickLaunch(name: String, candidates: List<String>) {
        if (state !is ConnState.Connected) return
        viewModelScope.launch(adb) {
            try {
                val ok = controller.launchFirst(candidates)
                if (!ok) withContext(Dispatchers.Main) {
                    Toast.makeText(getApplication(), "$name ist auf dem Fire TV nicht installiert", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    state = ConnState.Error("Verbindung verloren: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    /* ---------- Samsung-TV (Infrarot) ---------- */

    private val ir = SamsungIr(app)
    private val irExecutor = Executors.newSingleThreadExecutor()
    private val irDispatcher = irExecutor.asCoroutineDispatcher()
    val irAvailable = ir.available

    /** Lautstärke/Stumm im Fire-TV-Tab über den Samsung-TV (IR) statt über den Stick. */
    var volumeViaTv by mutableStateOf(prefs.getBoolean("volumeViaTv", irAvailable))
        private set

    fun setVolumeViaTvEnabled(enabled: Boolean) {
        volumeViaTv = enabled
        prefs.edit().putBoolean("volumeViaTv", enabled).apply()
    }

    fun tv(code: Long) {
        viewModelScope.launch(irDispatcher) { runCatching { ir.send(code) } }
    }

    fun volumeUp() = if (volumeViaTv && irAvailable) tv(SamsungIr.Codes.VOL_UP) else key(FireTvController.VOL_UP)
    fun volumeDown() = if (volumeViaTv && irAvailable) tv(SamsungIr.Codes.VOL_DOWN) else key(FireTvController.VOL_DOWN)
    fun mute() = if (volumeViaTv && irAvailable) tv(SamsungIr.Codes.MUTE) else key(FireTvController.MUTE)

    fun loadApps() {
        if (state !is ConnState.Connected) return
        viewModelScope.launch {
            runCatching { withContext(adb) { controller.listApps() } }
                .onSuccess { apps = it }
        }
    }

    fun scan() {
        if (scanning) return
        scanning = true
        found.clear()
        viewModelScope.launch {
            try {
                NetworkScanner.scan { ip ->
                    withContext(Dispatchers.Main) { if (ip !in found) found.add(ip) }
                }
            } finally {
                scanning = false
            }
        }
    }

    private fun send(block: () -> Unit) {
        if (state !is ConnState.Connected) return
        viewModelScope.launch(adb) {
            try {
                block()
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    state = ConnState.Error("Verbindung verloren: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    override fun onCleared() {
        controller.disconnect()
        executor.shutdown()
        irExecutor.shutdown()
    }
}

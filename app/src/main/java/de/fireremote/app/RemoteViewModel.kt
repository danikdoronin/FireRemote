package de.fireremote.app

import android.app.Application
import android.content.Context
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
    }
}

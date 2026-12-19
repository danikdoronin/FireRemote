package de.fireremote.app

import android.content.Context
import dadb.AdbKeyPair
import dadb.Dadb
import java.io.File

/**
 * Spricht per ADB über WLAN (Port 5555) mit dem Fire TV Stick.
 * Alle Methoden blockieren – nur aus einem Hintergrund-Thread aufrufen.
 */
class FireTvController(private val context: Context) {

    @Volatile
    private var dadb: Dadb? = null

    /** Eigener ADB-Schlüssel der App. Der TV merkt sich ihn nach "Immer zulassen". */
    private val keyPair: AdbKeyPair by lazy {
        val priv = File(context.filesDir, "adbkey")
        val pub = File(context.filesDir, "adbkey.pub")
        if (!priv.exists() || !pub.exists()) {
            AdbKeyPair.generate(priv, pub)
        }
        AdbKeyPair.read(priv, pub)
    }

    /** Verbindet und gibt den Gerätenamen zurück. */
    fun connect(target: String): String {
        disconnect()
        val host = target.substringBefore(':').trim()
        val port = target.substringAfter(':', "5555").trim().toIntOrNull() ?: 5555
        val d = Dadb.create(host, port, keyPair)
        // Erster Befehl baut die Verbindung auf (inkl. Bestätigung auf dem TV)
        val model = d.shell("getprop ro.product.model").output.trim()
        dadb = d
        return model.ifBlank { host }
    }

    fun disconnect() {
        runCatching { dadb?.close() }
        dadb = null
        installed = null
    }

    @Volatile
    private var installed: Set<String>? = null

    /** Startet das erste installierte Paket aus der Liste. false = keins installiert. */
    fun launchFirst(candidates: List<String>): Boolean {
        val all = installed ?: sh("pm list packages")
            .lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .toSet()
            .also { installed = it }
        val pkg = candidates.firstOrNull { it in all } ?: return false
        launch(pkg)
        return true
    }

    private fun sh(cmd: String): String =
        (dadb ?: error("Nicht verbunden")).shell(cmd).output

    fun key(code: Int) {
        sh("input keyevent $code")
    }

    /** Tippt Text auf dem TV (nur ASCII – Umlaute unterstützt "input text" nicht). */
    fun text(t: String) {
        if (t.isEmpty()) return
        val escaped = t
            .replace(" ", "%s")
            .replace("'", "'\\''")
        sh("input text '$escaped'")
    }

    fun openSettings() {
        sh("am start -a android.settings.SETTINGS")
    }

    /** Vom Nutzer installierte Apps (Paketnamen). */
    fun listApps(): List<String> =
        sh("pm list packages -3")
            .lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotEmpty() }
            .sorted()

    /** Startet eine App – zuerst über den TV-Launcher (Leanback), sonst normal. */
    fun launch(pkg: String) {
        val p = pkg.filter { it.isLetterOrDigit() || it == '.' || it == '_' }
        sh(
            "c=\$(cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $p | tail -n 1); " +
                "case \"\$c\" in */*) am start -n \"\$c\" ;; " +
                "*) monkey -p $p -c android.intent.category.LAUNCHER 1 ;; esac"
        )
    }

    companion object Keys {
        const val HOME = 3
        const val BACK = 4
        const val UP = 19
        const val DOWN = 20
        const val LEFT = 21
        const val RIGHT = 22
        const val OK = 23
        const val VOL_UP = 24
        const val VOL_DOWN = 25
        const val POWER = 26
        const val ENTER = 66
        const val DEL = 67
        const val MENU = 82
        const val PLAY_PAUSE = 85
        const val REWIND = 89
        const val FAST_FORWARD = 90
        const val MUTE = 164
    }
}

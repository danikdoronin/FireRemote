package de.fireremote.app

import android.content.SharedPreferences
import java.io.IOException
import java.net.ConnectException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Verbindung wie die offizielle Fire-TV-App (und BoostVision):
 * Der TV zeigt eine PIN an, danach Steuerung per HTTPS auf Port 8080.
 * Kein ADB-Debugging nötig. Die Schnittstelle ist von Amazon nicht offiziell dokumentiert.
 * Alle Methoden blockieren – nur aus einem Hintergrund-Thread aufrufen.
 */
class FireTvPinClient(private val prefs: SharedPreferences) {

    class PairingRequired : Exception("PIN erforderlich")
    class HttpStatus(val code: Int, msg: String) : IOException(msg)

    @Volatile
    private var host: String? = null

    @Volatile
    private var token: String? = null

    /** Der TV hat ein selbst signiertes Zertifikat – nur für diese lokalen Verbindungen akzeptieren. */
    private val ssl: SSLSocketFactory by lazy {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        }.socketFactory
    }

    /* ---------------- Verbinden / Koppeln ---------------- */

    /** Verbindet mit gespeichertem Token. Ohne gültiges Token: PIN anfordern + PairingRequired. */
    fun connect(h: String): String {
        host = h
        token = prefs.getString(tokenKey(h), null)
        if (token == null) {
            requestPin()
            throw PairingRequired()
        }
        val (code, _) = withWake { http("GET", "https://$h:$PORT/v1/FireTV", null, headers(true)) }
        if (code == 401 || code == 403) {
            forgetToken()
            requestPin()
            throw PairingRequired()
        }
        return "Fire TV"
    }

    fun hasToken(h: String) = prefs.contains(tokenKey(h))

    /** Schneller Test ohne Wecken: antwortet die PIN-Schnittstelle gerade? */
    fun probe(h: String): Boolean = try {
        http("GET", "https://$h:$PORT/v1/FireTV/status", null, emptyMap(), 2500)
        true
    } catch (e: IOException) {
        false
    }

    private fun requestPin() {
        val h = host ?: error("Keine Adresse")
        val (code, _) = withWake {
            http("POST", "https://$h:$PORT/v1/FireTV/pin/display",
                """{"friendlyName":"Fire Remote"}""", headers(false))
        }
        if (code !in 200..299) throw HttpStatus(code, "Fire TV lehnt die Kopplung ab (Fehler $code)")
    }

    fun verifyPin(pin: String): String {
        val h = host ?: error("Keine Adresse")
        val body = """{"pin":"${json(pin.trim())}"}"""
        repeat(3) {
            val (code, text) = withWake {
                http("POST", "https://$h:$PORT/v1/FireTV/pin/verify", body, headers(false))
            }
            if (code !in 200..299) throw HttpStatus(code, "PIN falsch – bitte erneut versuchen")
            val desc = Regex("\"description\"\\s*:\\s*\"([^\"]*)\"").find(text)?.groupValues?.get(1)
                ?: throw IOException("Unerwartete Antwort vom Fire TV")
            if (desc == "OK") {
                Thread.sleep(1000)   // TV hat die PIN angenommen, Token kommt gleich
            } else {
                token = desc
                prefs.edit().putString(tokenKey(h), desc).apply()
                return "Fire TV"
            }
        }
        throw IOException("Fire TV hat kein Token geliefert – bitte erneut verbinden")
    }

    fun disconnect() {
        host = null
        token = null
    }

    private fun forgetToken() {
        host?.let { prefs.edit().remove(tokenKey(it)).apply() }
        token = null
    }

    private fun tokenKey(h: String) = "pin_token_$h"

    /* ---------------- Befehle ---------------- */

    fun key(code: Int) {
        when (code) {
            FireTvController.UP -> keyed("dpad_up")
            FireTvController.DOWN -> keyed("dpad_down")
            FireTvController.LEFT -> keyed("dpad_left")
            FireTvController.RIGHT -> keyed("dpad_right")
            FireTvController.OK, FireTvController.ENTER -> keyed("select")
            FireTvController.HOME -> simple("home")
            FireTvController.BACK -> simple("back")
            FireTvController.MENU -> simple("menu")
            FireTvController.POWER -> simple("sleep")
            FireTvController.VOL_UP -> simple("volume_up")
            FireTvController.VOL_DOWN -> simple("volume_down")
            FireTvController.MUTE -> simple("mute")
            FireTvController.PLAY_PAUSE -> command("/v1/media?action=play", null)
            FireTvController.REWIND -> command("/v1/media?action=scan",
                """{"direction":"back","durationInSeconds":"10","speed":"1"}""")
            FireTvController.FAST_FORWARD -> command("/v1/media?action=scan",
                """{"direction":"forward","durationInSeconds":"10","speed":"1"}""")
            else -> {} // z. B. Löschen – über diese Schnittstelle nicht verfügbar
        }
    }

    /** Text wie die offizielle App: Tastatur-Status abfragen, dann ein Zeichen pro Anfrage. */
    fun text(t: String) {
        if (t.isEmpty()) return
        val h = host ?: error("Nicht verbunden")
        // Tastatur-Status nur abfragen, wenn länger nicht getippt wurde (Live-Tippen bleibt flott)
        val now = System.currentTimeMillis()
        if (now - lastKeyboardQuery > 5000) {
            runCatching { withWake { http("GET", "https://$h:$PORT/v1/FireTV/keyboard", null, headers(true)) } }
        }
        lastKeyboardQuery = now
        var i = 0
        while (i < t.length) {
            val cp = t.codePointAt(i)
            val ch = String(Character.toChars(cp))
            command("/v1/FireTV/text", """{"text":"${json(ch)}"}""")
            i += Character.charCount(cp)
        }
    }

    @Volatile
    private var lastKeyboardQuery = 0L

    /** Startet die erste App aus der Liste, die der Fire TV annimmt. */
    fun launchFirst(candidates: List<String>): Boolean {
        for (pkg in candidates) {
            try {
                command("/v1/FireTV/app/$pkg", null)
                return true
            } catch (_: HttpStatus) {
                // nicht installiert -> nächste versuchen
            }
        }
        return false
    }

    /** Taste mit Dauer: keyDown, kurze Pause, keyUp (wie die offizielle App). */
    private fun keyed(action: String) {
        val path = "/v1/FireTV?action=$action"
        command(path, """{"keyActionType":"keyDown"}""")
        Thread.sleep(KEY_GAP_MS)
        command(path, """{"keyActionType":"keyUp"}""")
    }

    private fun simple(action: String) = command("/v1/FireTV?action=$action", null)

    private fun command(path: String, body: String?) {
        val h = host ?: error("Nicht verbunden")
        val (code, _) = withWake { http("POST", "https://$h:$PORT$path", body, headers(true)) }
        if (code == 401 || code == 403) {
            forgetToken()
            throw IOException("Kopplung abgelaufen – bitte neu verbinden")
        }
        if (code !in 200..299) throw HttpStatus(code, "Fire TV meldet Fehler $code")
    }

    /* ---------------- Netzwerk ---------------- */

    /** Schläft der TV-Dienst, zuerst aufwecken (Port 8009) und einmal wiederholen. */
    private fun <T> withWake(block: () -> T): T = try {
        block()
    } catch (e: ConnectException) {
        wake(); block()
    } catch (e: SocketTimeoutException) {
        wake(); block()
    }

    /**
     * Weckt die Fernbedienungs-Schnittstelle wie die offizielle App:
     * alle ~2,4 s ein DIAL-Weckruf (Port 8009) + Wake-on-LAN, bis Port 8080 antwortet (max. ~40 s).
     */
    private fun wake() {
        val h = host ?: return
        val mac = prefs.getString(macKey(h), null)
        val deadline = System.currentTimeMillis() + WAKE_TIMEOUT_MS
        var nextKnock = 0L
        var sawSilence = false
        while (System.currentTimeMillis() < deadline) {
            val now = System.currentTimeMillis()
            if (now >= nextKnock) {
                if (mac != null) runCatching { magicPacket(mac, h) }
                runCatching { http("POST", "http://$h:$WAKE_PORT/apps/FireTVRemote", null, emptyMap(), 1500) }
                nextKnock = System.currentTimeMillis() + 2400
            }
            try {
                http("GET", "https://$h:$PORT/v1/FireTV/status", null, emptyMap(), 1000)
                Thread.sleep(300)   // kurz setzen lassen
                return
            } catch (e: ConnectException) {
                Thread.sleep(250)
            } catch (e: SocketTimeoutException) {
                sawSilence = true   // Port offen, aber keine Antwort -> Schnittstelle hängt
            } catch (e: IOException) {
                return
            }
        }
        if (sawSilence) throw ConnectException(
            "Fire TV antwortet gerade nicht über PIN (passiert oft, während ein Film läuft) – „Über ADB“ nutzen"
        )
        throw ConnectException(
            "Fire TV schläft tief und ließ sich nicht wecken – einmal eine Taste der Original-Fernbedienung drücken oder „Über ADB“ nutzen"
        )
    }

    /** MAC-Adresse für Wake-on-LAN lernen (Fire TV meldet sie per SSDP als WAKEUP-Header). */
    fun learnMac() {
        val h = host ?: return
        if (prefs.contains(macKey(h))) return
        val msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n" +
            "MX: 1\r\nST: ssdp:all\r\n\r\n").toByteArray()
        val re = Regex("(?im)^WAKEUP:\\s*MAC=([0-9a-f]{2}(?::[0-9a-f]{2}){5})")
        DatagramSocket().use { sock ->
            sock.soTimeout = 700
            sock.send(DatagramPacket(msg, msg.size, InetAddress.getByName(h), 1900))
            val buf = ByteArray(4096)
            val end = System.currentTimeMillis() + 2000
            while (System.currentTimeMillis() < end) {
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    sock.receive(pkt)
                } catch (e: SocketTimeoutException) {
                    continue
                }
                val mac = re.find(String(pkt.data, 0, pkt.length))?.groupValues?.get(1) ?: continue
                prefs.edit().putString(macKey(h), mac.lowercase()).apply()
                return
            }
        }
    }

    private fun magicPacket(mac: String, h: String) {
        val m = mac.split(':').map { it.toInt(16).toByte() }
        if (m.size != 6) return
        val data = ByteArray(6) { 0xFF.toByte() } + ByteArray(96) { m[it % 6] }
        DatagramSocket().use { sock ->
            sock.broadcast = true
            for (target in listOf("255.255.255.255", h.substringBeforeLast('.') + ".255")) {
                for (port in intArrayOf(9, 7)) {
                    runCatching { sock.send(DatagramPacket(data, data.size, InetAddress.getByName(target), port)) }
                }
            }
        }
    }

    private fun macKey(h: String) = "pin_mac_$h"

    private fun headers(withToken: Boolean): Map<String, String> = buildMap {
        put("X-Api-Key", API_KEY)
        put("Content-Type", "application/json; charset=utf-8")
        if (withToken) token?.let { put("X-Client-Token", it) }
    }

    private fun http(
        method: String,
        url: String,
        body: String?,
        headers: Map<String, String>,
        timeoutMs: Int = 4000
    ): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        if (c is HttpsURLConnection) {
            c.sslSocketFactory = ssl
            c.hostnameVerifier = HostnameVerifier { _, _ -> true }
        }
        try {
            c.requestMethod = method
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.setRequestProperty("User-Agent", "okhttp/4.10.0")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (method == "POST") {
                val bytes = (body ?: "").toByteArray()
                c.doOutput = true
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
            }
            val code = c.responseCode
            val stream = if (code < 400) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            return code to text
        } finally {
            c.disconnect()
        }
    }

    private fun json(s: String): String = buildString {
        for (ch in s) when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
        }
    }

    companion object {
        const val PORT = 8080
        const val WAKE_PORT = 8009
        const val API_KEY = "0987654321"
        const val KEY_GAP_MS = 220L
        const val WAKE_TIMEOUT_MS = 40_000L
    }
}

package de.fireremote.app

import android.content.SharedPreferences
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * LG-Smart-TV (webOS) über WLAN: Tastatur (Text, Löschen, Enter) und Mauszeiger.
 * Beim ersten Verbinden fragt der Fernseher „Zulassen?“, danach merkt sich die App den Schlüssel.
 * connect() blockiert – nur im Hintergrund aufrufen. Alle anderen Befehle kehren sofort zurück.
 */
class LgWebOsClient(private val prefs: SharedPreferences) {

    class Closed : IOException("Verbindung zum LG getrennt")

    /** Wird aufgerufen, wenn die Verbindung unerwartet abbricht. */
    @Volatile
    var onDisconnect: (() -> Unit)? = null

    /** Fehlermeldung des Fernsehers zu einem Befehl (z. B. Tastatur nicht erlaubt). */
    @Volatile
    var onCommandError: ((String) -> Unit)? = null

    @Volatile
    private var main: WebSocket? = null

    @Volatile
    private var input: WebSocket? = null

    private val inbox = LinkedBlockingQueue<JSONObject>(200)
    private val ids = AtomicInteger()

    /** webOS nutzt selbst signierte Zertifikate – nur für diese lokale Verbindung akzeptieren. */
    private val trustAll = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }

    private val http: OkHttpClient by lazy {
        val ssl = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trustAll), SecureRandom()) }
        OkHttpClient.Builder()
            .sslSocketFactory(ssl.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    val isConnected: Boolean
        get() = main != null && input != null

    fun hasKey(host: String) = prefs.contains(keyName(host))
    private fun keyName(host: String) = "lg_key_$host"

    /* ---------------- Verbinden ---------------- */

    /** onPrompt wird aufgerufen, wenn der Fernseher gerade „Zulassen?“ anzeigt. */
    fun connect(host: String, onPrompt: () -> Unit): String {
        disconnect()
        inbox.clear()
        val toInbox: (String) -> Unit = { text ->
            runCatching {
                val msg = JSONObject(text)
                val id = msg.optString("id")
                val failed = msg.optString("type") == "error" ||
                    msg.optJSONObject("payload")?.optBoolean("returnValue", true) == false
                if (main != null && failed && (id.startsWith("req_") || id == "ime_kb")) {
                    val why = msg.optString("error").ifEmpty {
                        msg.optJSONObject("payload")?.optString("errorText").orEmpty()
                    }.ifEmpty { "unbekannter Fehler" }
                    onCommandError?.invoke(why)
                }
                inbox.offer(msg)
            }
        }
        // Neuere Fernseher: wss auf 3001, ältere: ws auf 3000
        val ws = try {
            open("wss://$host:3001", toInbox)
        } catch (e: IOException) {
            open("ws://$host:3000", toInbox)
        }
        try {
            send(ws, JSONObject().put("id", "hello").put("type", "hello").put("payload", JSONObject()))
            val hello = await("hello", 5000)
            // Neuere webOS-Versionen wollen die Systeminfo vor der Anmeldung
            send(ws, request("get_sys_info", "system/getSystemInfo", JSONObject()))
            await("get_sys_info", 5000)

            var resp = register(ws, host, signed = true)
            if (resp.optString("type") == "error") resp = register(ws, host, signed = false)
            if (resp.optString("type") == "error") {
                throw IOException("LG lehnt die Verbindung ab: ${resp.optString("error")}")
            }
            if (resp.optString("type") == "response" &&
                resp.optJSONObject("payload")?.optString("pairingType") == "PROMPT"
            ) {
                onPrompt()
                resp = await("register_0", 60_000)
                    ?: throw SocketTimeoutException("Am Fernseher wurde nicht „Zulassen“ gewählt")
            }
            when (resp.optString("type")) {
                "registered" -> {
                    resp.optJSONObject("payload")?.optString("client-key")
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { prefs.edit().putString(keyName(host), it).apply() }
                }
                "error" -> throw IOException("Verbindung am Fernseher abgelehnt")
                else -> throw IOException("Unerwartete Antwort vom LG")
            }

            // Zweite Verbindung für Mauszeiger und Tasten
            send(ws, request("input_sock", "com.webos.service.networkinput/getPointerInputSocket", JSONObject()))
            val sock = await("input_sock", 5000)?.optJSONObject("payload")?.optString("socketPath")
                ?.takeIf { it.isNotEmpty() }
                ?: throw IOException("LG liefert keine Maus-Verbindung")
            val inp = open(sock, null)

            main = ws
            input = inp
            // Als Fernbedienungs-Tastatur anmelden – ohne das nimmt der LG keinen Text an
            send(ws, JSONObject().put("id", "ime_kb").put("type", "subscribe")
                .put("uri", "ssap://com.webos.service.ime/registerRemoteKeyboard").put("payload", JSONObject()))
            return hello?.optJSONObject("payload")?.optString("modelName")?.takeIf { it.isNotEmpty() }
                ?.let { "LG $it" } ?: "LG TV"
        } catch (e: Throwable) {
            ws.cancel()
            throw e
        }
    }

    fun disconnect() {
        val m = main
        val i = input
        main = null
        input = null
        runCatching { i?.close(1000, null) }
        runCatching { m?.close(1000, null) }
    }

    private fun register(ws: WebSocket, host: String, signed: Boolean): JSONObject {
        val payload = JSONObject(REGISTRATION_PAYLOAD)
        if (!signed) {
            // Neuere Firmware lehnt die Signatur ab -> unsigniertes Manifest
            val manifest = payload.getJSONObject("manifest")
            manifest.remove("signatures")
            val perms = linkedSetOf<String>()
            manifest.getJSONArray("permissions").let { a -> for (k in 0 until a.length()) perms += a.getString(k) }
            manifest.getJSONObject("signed").getJSONArray("permissions")
                .let { a -> for (k in 0 until a.length()) perms += a.getString(k) }
            manifest.remove("signed")
            manifest.put("permissions", JSONArray(perms.sorted()))
        }
        prefs.getString(keyName(host), null)?.let { payload.put("client-key", it) }
        send(ws, JSONObject().put("type", "register").put("id", "register_0").put("payload", payload))
        return await("register_0", 8000) ?: throw SocketTimeoutException("LG antwortet nicht")
    }

    /* ---------------- Befehle ---------------- */

    fun insertText(t: String) =
        ssap("com.webos.service.ime/insertText", JSONObject().put("text", t).put("replace", 0))

    fun deleteChars(count: Int) =
        ssap("com.webos.service.ime/deleteCharacters", JSONObject().put("count", count))

    fun enter() = ssap("com.webos.service.ime/sendEnterKey", JSONObject())

    fun move(dx: Int, dy: Int) = pointer("type:move\ndx:$dx\ndy:$dy\ndown:0\n\n")
    fun click() = pointer("type:click\n\n")
    fun scroll(dy: Int) = pointer("type:scroll\ndx:0\ndy:$dy\n\n")
    fun button(name: String) = pointer("type:button\nname:$name\n\n")

    private fun ssap(uri: String, payload: JSONObject) {
        val ws = main ?: throw Closed()
        inbox.clear()   // Antworten brauchen wir hier nicht
        if (!ws.send(request("req_${ids.incrementAndGet()}", uri, payload).toString())) throw Closed()
    }

    private fun pointer(msg: String) {
        val ws = input ?: throw Closed()
        if (!ws.send(msg)) throw Closed()
    }

    /* ---------------- intern ---------------- */

    private fun request(id: String, uri: String, payload: JSONObject) =
        JSONObject().put("id", id).put("type", "request").put("uri", "ssap://$uri").put("payload", payload)

    private fun send(ws: WebSocket, msg: JSONObject) {
        if (!ws.send(msg.toString())) throw Closed()
    }

    /** Wartet auf die nächste Nachricht mit dieser id (andere werden verworfen). */
    private fun await(id: String, timeoutMs: Long): JSONObject? {
        val end = System.currentTimeMillis() + timeoutMs
        while (true) {
            val left = end - System.currentTimeMillis()
            if (left <= 0) return null
            val msg = inbox.poll(left, TimeUnit.MILLISECONDS) ?: return null
            if (msg.optString("id") == id) return msg
        }
    }

    private fun open(url: String, onText: ((String) -> Unit)?): WebSocket {
        val opened = CountDownLatch(1)
        var error: Throwable? = null
        val ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.countDown()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                onText?.invoke(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                error = t
                opened.countDown()
                dropped(webSocket)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                dropped(webSocket)
            }
        })
        if (!opened.await(6, TimeUnit.SECONDS)) {
            ws.cancel()
            throw SocketTimeoutException("LG antwortet nicht")
        }
        error?.let { throw IOException(it.message ?: "Verbindung zum LG fehlgeschlagen", it) }
        return ws
    }

    private fun dropped(ws: WebSocket) {
        if (ws === main || ws === input) {
            disconnect()
            onDisconnect?.invoke()
        }
    }

    companion object {
        /** Anmelde-Manifest wie die offizielle LG-App (aus aiowebostv übernommen). */
        private const val REGISTRATION_PAYLOAD = """
{"forcePairing":false,"pairingType":"PROMPT","manifest":{"appVersion":"1.1","manifestVersion":1,
"permissions":["LAUNCH","LAUNCH_WEBAPP","APP_TO_APP","CLOSE","TEST_OPEN","TEST_PROTECTED","CONTROL_AUDIO",
"CONTROL_DISPLAY","CONTROL_INPUT_JOYSTICK","CONTROL_INPUT_MEDIA_RECORDING","CONTROL_INPUT_MEDIA_PLAYBACK",
"CONTROL_INPUT_TV","CONTROL_POWER","CONTROL_TV_SCREEN","READ_APP_STATUS","READ_CURRENT_CHANNEL",
"READ_INPUT_DEVICE_LIST","READ_NETWORK_STATE","READ_RUNNING_APPS","READ_TV_CHANNEL_LIST",
"WRITE_NOTIFICATION_TOAST","READ_POWER_STATE","READ_COUNTRY_INFO","CONTROL_INPUT_TEXT",
"CONTROL_MOUSE_AND_KEYBOARD","READ_INSTALLED_APPS","READ_SETTINGS"],
"signatures":[{"signatureVersion":1,"signature":"eyJhbGdvcml0aG0iOiJSU0EtU0hBMjU2Iiwia2V5SWQiOiJ0ZXN0LXNpZ25pbmctY2VydCIsInNpZ25hdHVyZVZlcnNpb24iOjF9.hrVRgjCwXVvE2OOSpDZ58hR+59aFNwYDyjQgKk3auukd7pcegmE2CzPCa0bJ0ZsRAcKkCTJrWo5iDzNhMBWRyaMOv5zWSrthlf7G128qvIlpMT0YNY+n/FaOHE73uLrS/g7swl3/qH/BGFG2Hu4RlL48eb3lLKqTt2xKHdCs6Cd4RMfJPYnzgvI4BNrFUKsjkcu+WD4OO2A27Pq1n50cMchmcaXadJhGrOqH5YmHdOCj5NSHzJYrsW0HPlpuAx/ECMeIZYDh6RMqaFM2DXzdKX9NmmyqzJ3o/0lkk/N97gfVRLW5hA29yeAwaCViZNCP8iC9aO0q9fQojoa7NQnAtw=="}],
"signed":{"appId":"com.lge.test","created":"20140509","localizedAppNames":{"":"LG Remote App"},
"localizedVendorNames":{"":"LG Electronics"},
"permissions":["TEST_SECURE","CONTROL_INPUT_TEXT","CONTROL_MOUSE_AND_KEYBOARD","READ_INSTALLED_APPS",
"READ_LGE_SDX","READ_NOTIFICATIONS","SEARCH","WRITE_SETTINGS","WRITE_NOTIFICATION_ALERT","CONTROL_POWER",
"READ_CURRENT_CHANNEL","READ_RUNNING_APPS","READ_UPDATE_INFO","UPDATE_FROM_REMOTE_APP",
"READ_LGE_TV_INPUT_EVENTS","READ_TV_CURRENT_TIME"],
"serial":"2f930e2d2cfe083771f68e4fe7bb07","vendorId":"com.lge"}}}
"""
    }
}

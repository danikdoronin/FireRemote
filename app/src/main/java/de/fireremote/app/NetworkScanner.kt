package de.fireremote.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket

/** Sucht im eigenen WLAN (/24-Netz) nach Geräten mit offenem ADB-Port. */
object NetworkScanner {

    fun localIpv4(): Inet4Address? =
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }

    suspend fun scan(port: Int = 5555, onFound: suspend (String) -> Unit) = coroutineScope {
        val own = localIpv4()?.hostAddress ?: return@coroutineScope
        val prefix = own.substringBeforeLast('.')
        val limit = Semaphore(48)
        (1..254).map { i ->
            launch(Dispatchers.IO) {
                val host = "$prefix.$i"
                if (host == own) return@launch
                limit.withPermit {
                    val open = try {
                        Socket().use { it.connect(InetSocketAddress(host, port), 400) }
                        true
                    } catch (_: Exception) {
                        false
                    }
                    if (open) onFound(host)
                }
            }
        }.joinAll()
    }
}

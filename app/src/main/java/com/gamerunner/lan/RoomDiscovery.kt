package com.gamerunner.lan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.util.ArrayDeque
import java.util.UUID

/** Advertises only the room endpoint and package fingerprint, not its private invitation. */
@Suppress("DEPRECATION")
class RoomDiscovery(context: Context) {
    data class Room(val name: String, val address: String, val port: Int)
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val ui = Handler(Looper.getMainLooper())
    private val type = "_ugr-sec._tcp."
    private var advertisement: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var lock: WifiManager.MulticastLock? = null
    private var scanEpoch = 0

    fun advertise(session: LanSession, fingerprint: String, gameName: String, onFailure: () -> Unit) {
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            serviceName = "UGR-" + UUID.randomUUID().toString().take(8)
            serviceType = type
            port = session.port
            setAttribute("fingerprint", fingerprint)
            setAttribute("game", gameName.filter { !it.isISOControl() }.take(40))
            setAttribute("ip", session.address)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                ui.post { if (advertisement !== this) runCatching { nsd.unregisterService(this) } }
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                ui.post { if (advertisement === this) { advertisement = null; onFailure() } }
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        advertisement = listener
        try { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
        catch (_: Exception) { advertisement = null; onFailure() }
    }

    fun stopAdvertising() {
        advertisement?.let { runCatching { nsd.unregisterService(it) } }
        advertisement = null
    }

    fun scan(fingerprint: String, result: (List<Room>) -> Unit) {
        stopScan()
        val epoch = ++scanEpoch
        val found = linkedMapOf<String, Room>()
        val queued = ArrayDeque<NsdServiceInfo>()
        val present = hashSetOf<String>()
        var resolving = false
        fun attr(info: NsdServiceInfo, key: String): String =
            info.attributes[key]?.toString(Charsets.UTF_8).orEmpty()

        fun finish() {
            if (epoch != scanEpoch) return
            val rooms = found.values.distinctBy { it.address + ":" + it.port }
            stopScan()
            result(rooms)
        }

        fun next() {
            if (epoch != scanEpoch || resolving || queued.isEmpty()) return
            val service = queued.removeFirst()
            resolving = true
            val resolver = object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    ui.post { if (epoch == scanEpoch) { resolving = false; next() } }
                }
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    ui.post {
                        if (epoch != scanEpoch) return@post
                        resolving = false
                        if (service.serviceName in present && attr(serviceInfo, "fingerprint") == fingerprint) {
                            val resolved = serviceInfo.host
                            // Service may be registered on multiple interfaces; prefer the explicit bound host IP.
                            val address = attr(serviceInfo, "ip").takeIf { validPrivateIp(it) }
                                ?: (resolved as? Inet4Address)?.hostAddress?.takeIf { validPrivateIp(it) }
                            if (address != null && serviceInfo.port in 1..65535) {
                                val name = attr(serviceInfo, "game").filter { !it.isISOControl() }.take(40).ifBlank { "Local room" }
                                found[service.serviceName] = Room(name, address, serviceInfo.port)
                            }
                        }
                        next()
                    }
                }
            }
            try { nsd.resolveService(service, resolver) }
            catch (_: Exception) { resolving = false; ui.post { next() } }
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                ui.post {
                    if (epoch != scanEpoch || present.size >= 32) return@post
                    if (present.add(serviceInfo.serviceName)) {
                        queued.add(serviceInfo); next()
                    }
                }
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                ui.post {
                    if (epoch == scanEpoch) {
                        present.remove(serviceInfo.serviceName); found.remove(serviceInfo.serviceName)
                    }
                }
            }
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { ui.post { finish() } }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        discovery = listener
        lock = runCatching {
            wifi?.createMulticastLock("ugr-discovery")?.apply { setReferenceCounted(false); acquire() }
        }.getOrNull()
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
            ui.postDelayed({ finish() }, 6000)
        } catch (_: Exception) { finish() }
    }

    fun stopScan() {
        scanEpoch++
        discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        discovery = null
        lock?.let { runCatching { if (it.isHeld) it.release() } }
        lock = null
    }

    fun close() { stopScan(); stopAdvertising() }
    private fun validPrivateIp(ip: String): Boolean {
        val p = ip.split(".").map { it.toIntOrNull() ?: return false }
        return p.size == 4 && p.all { it in 0..255 } &&
            (p[0] == 10 || p[0] == 172 && p[1] in 16..31 || p[0] == 192 && p[1] == 168)
    }
}

package com.shawady.vault.app

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.InetAddress

/**
 * Local-network discovery with DNS-SD over mDNS (NsdManager). A device advertises its sync service
 * and looks for other K2Pass devices, so two phones (or a phone and the PC app) find each other
 * without typing an IP.
 *
 * Discovery only tells you a device exists: pairing still needs the QR/code, so a spoofed mDNS
 * answer cannot get anyone the vault.
 */
class LanDiscovery(private val ctx: Context) {
    data class Device(val name: String, val host: String, val port: Int)

    private val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private var reg: NsdManager.RegistrationListener? = null
    private var disc: NsdManager.DiscoveryListener? = null
    private var multicast: WifiManager.MulticastLock? = null
    private val resolving = HashSet<String>()

    /**
     * Starts discovering; [advertisedPort] > 0 also advertises this device's own service.
     * [onDevices] is called on the main thread with the current list.
     */
    fun start(advertisedPort: Int, onDevices: (List<Device>) -> Unit) {
        stop()
        takeMulticastLock()
        val found = LinkedHashMap<String, Device>()
        if (advertisedPort > 0) advertise(advertisedPort)
        discover(found, onDevices)
    }

    fun stop() {
        runCatching { disc?.let { nsd.stopServiceDiscovery(it) } }
        runCatching { reg?.let { nsd.unregisterService(it) } }
        disc = null
        reg = null
        resolving.clear()
        multicast?.let { if (it.isHeld) it.release() }
        multicast = null
    }

    private fun advertise(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "K2Pass-" + Build.MODEL.replace(" ", "-").take(20)
            serviceType = TYPE
            this.port = port
        }
        reg = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {}
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) {}
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        }.also { runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, it) } }
    }

    private fun discover(found: LinkedHashMap<String, Device>, onDevices: (List<Device>) -> Unit) {
        disc = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(t: String, e: Int) {}
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}

            override fun onServiceLost(i: NsdServiceInfo) {
                found.remove(i.serviceName)
                main.post { onDevices(found.values.toList()) }
            }

            override fun onServiceFound(i: NsdServiceInfo) {
                if (i.serviceType != TYPE) return
                if (!resolving.add(i.serviceName)) return
                runCatching {
                    nsd.resolveService(i, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(s: NsdServiceInfo, e: Int) {
                            resolving.remove(s.serviceName)
                        }

                        override fun onServiceResolved(s: NsdServiceInfo) {
                            resolving.remove(s.serviceName)
                            val host: InetAddress? = s.host
                            if (host != null && !host.isLoopbackAddress && s.port > 0) {
                                found[s.serviceName] = Device(s.serviceName, host.hostAddress ?: "", s.port)
                                main.post { onDevices(found.values.toList()) }
                            }
                        }
                    })
                }
            }
        }.also { runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, it) } }
    }

    /** mDNS needs multicast packets; below Android 13 this must be held explicitly. */
    private fun takeMulticastLock() {
        if (multicast != null) return
        runCatching {
            val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicast = wifi.createMulticastLock("k2pass-nsd").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    companion object {
        const val TYPE = "_k2pass._tcp."
    }
}

package dev.clearshield.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Split-tunnel DNS VPN: only packets addressed to the private DNS endpoint are routed
 * into TUN. Other app traffic keeps using Android's normal network path.
 */
class DnsVpnService : VpnService() {
    companion object {
        const val ACTION_STOP = "dev.clearshield.android.action.STOP_VPN"
        private const val CHANNEL_ID = "clearshield_protection"
        private const val NOTIFICATION_ID = 4107
        private const val DNS_ADDRESS = "10.77.0.2"
        private const val PRIMARY_DNS = "1.1.1.1"
        private const val SECONDARY_DNS = "9.9.9.9"
        @Volatile private var protectionRunning = false

        fun isProtectionRunning(): Boolean = protectionRunning
    }

    private val running = AtomicBoolean(false)
    private val outputLock = Any()
    @Volatile private var tunnel: ParcelFileDescriptor? = null
    @Volatile private var worker: Thread? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopProtection()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        if (running.compareAndSet(false, true)) {
            try {
                tunnel = Builder()
                    .setSession("ClearShield DNS filter")
                    .setMtu(1500)
                    .addAddress("10.77.0.1", 32)
                    .addDnsServer(DNS_ADDRESS)
                    .addRoute(DNS_ADDRESS, 32)
                    .setBlocking(true)
                    .establish()

                if (tunnel == null) {
                    running.set(false)
                    protectionRunning = false
                    stopSelf()
                    return START_NOT_STICKY
                }

                protectionRunning = true
                AppPrefs.prefs(this).edit()
                    .putBoolean(AppPrefs.KEY_ACTIVE, true)
                    .apply()
                worker = Thread({ packetLoop() }, "ClearShield-DNS").apply {
                    isDaemon = true
                    start()
                }
            } catch (error: Exception) {
                AppPrefs.prefs(this).edit().putBoolean(AppPrefs.KEY_ACTIVE, false).apply()
                stopProtection()
            }
        }
        return START_STICKY
    }

    private fun packetLoop() {
        val descriptor = tunnel ?: return
        val input = FileInputStream(descriptor.fileDescriptor)
        val output = FileOutputStream(descriptor.fileDescriptor)
        val buffer = ByteArray(32 * 1024)
        try {
            while (running.get()) {
                val length = input.read(buffer)
                if (length <= 0) continue
                val packet = buffer.copyOf(length)
                val info = DnsPacket.parse(packet, length) ?: continue
                val dnsQuery = packet.copyOfRange(info.dnsOffset, info.dnsOffset + info.dnsLength)
                val domain = DnsPacket.readQuestionDomain(dnsQuery) ?: continue
                val blocked = AppPrefs.isBlocked(this, domain)
                val dnsResponse = if (blocked) {
                    DnsPacket.makeBlockedResponse(dnsQuery)
                } else {
                    queryUpstream(dnsQuery)
                }

                if (dnsResponse != null) {
                    val responsePacket = DnsPacket.wrapIpv4UdpResponse(packet, length, dnsResponse)
                    if (responsePacket != null) {
                        synchronized(outputLock) {
                            output.write(responsePacket)
                            output.flush()
                        }
                    }
                    AppPrefs.addLog(this, domain, blocked)
                }
            }
        } catch (_: Exception) {
            // Closing the TUN descriptor while stopping the service exits this loop.
        } finally {
            try { input.close() } catch (_: Exception) { }
            try { output.close() } catch (_: Exception) { }
        }
    }

    private fun queryUpstream(query: ByteArray): ByteArray? {
        val configured = AppPrefs.prefs(this).getString(AppPrefs.KEY_DNS_SERVER, PRIMARY_DNS) ?: PRIMARY_DNS
        val fallback = if (configured == PRIMARY_DNS) SECONDARY_DNS else PRIMARY_DNS
        for (server in listOf(configured, fallback).distinct()) {
            val socket = try { DatagramSocket() } catch (_: Exception) { continue }
            try {
                socket.soTimeout = 4_000
                // The socket must bypass this VPN or the DNS packet would loop into TUN.
                if (!protect(socket)) continue
                val address = InetAddress.getByName(server)
                socket.send(DatagramPacket(query, query.size, address, 53))
                val responseBuffer = ByteArray(4096)
                val response = DatagramPacket(responseBuffer, responseBuffer.size)
                socket.receive(response)
                return response.data.copyOf(response.length)
            } catch (_: Exception) {
                // Try the secondary resolver before returning a timeout.
            } finally {
                socket.close()
            }
        }
        return null
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val count = AppPrefs.effectiveBlockedDomains(this).size
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("ClearShield protection is active")
            .setContentText("DNS filtering enabled · $count domains in blocklist")
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Ad blocking protection", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Persistent notification while DNS filtering is active" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun stopProtection() {
        running.set(false)
        protectionRunning = false
        try { tunnel?.close() } catch (_: Exception) { }
        tunnel = null
        AppPrefs.prefs(this).edit().putBoolean(AppPrefs.KEY_ACTIVE, false).apply()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onRevoke() {
        stopProtection()
        super.onRevoke()
    }

    override fun onDestroy() {
        running.set(false)
        try { tunnel?.close() } catch (_: Exception) { }
        tunnel = null
        AppPrefs.prefs(this).edit().putBoolean(AppPrefs.KEY_ACTIVE, false).apply()
        super.onDestroy()
    }
}


package com.local.rfsignalmonitor.data

import com.local.rfsignalmonitor.domain.PingMethod
import com.local.rfsignalmonitor.domain.PingRepository
import com.local.rfsignalmonitor.domain.PingSample
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit

/**
 * Latency probe: tries the system `ping` binary (real ICMP echo) first; if the device blocks it,
 * falls back to timing a TCP handshake to port 443 (or 53), which apps are always allowed to do.
 */
class PingRepositoryImpl : PingRepository {

    private companion object {
        const val TIMEOUT_SECONDS = 2
        val TCP_PORTS = listOf(443, 53)
        val ICMP_TIME = Regex("""time[=<]([\d.]+)\s*ms""")
    }

    @Volatile private var isICMPBlocked = false

    override fun pingStream(host: String, intervalMillis: Long): Flow<PingSample> = flow {
        while (true) {
            val started = System.currentTimeMillis()
            val icmp = if (isICMPBlocked) null else icmpPing(host)
            val sample = if (icmp != null) {
                PingSample(started, icmp, PingMethod.ICMP)
            } else {
                PingSample(started, tcpPing(host), PingMethod.TCP)
            }
            emit(sample)
            delay((intervalMillis - (System.currentTimeMillis() - started)).coerceAtLeast(100))
        }
    }.flowOn(Dispatchers.IO)

    /** Returns latency in ms, or null on timeout. Marks ICMP as blocked if the binary cannot run at all. */
    private fun icmpPing(host: String): Double? {
        return try {
            val process = ProcessBuilder("ping", "-c", "1", "-W", TIMEOUT_SECONDS.toString(), host)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor((TIMEOUT_SECONDS + 1).toLong(), TimeUnit.SECONDS)
            if (!finished) {
                process.destroy()
                return null
            }
            val output = process.inputStream.bufferedReader().readText()
            val time = ICMP_TIME.find(output)?.groupValues?.get(1)?.toDoubleOrNull()
            if (time == null && (output.contains("Permission denied", ignoreCase = true) || output.contains("not permitted", ignoreCase = true))) {
                isICMPBlocked = true
            }
            time
        } catch (e: Exception) {
            isICMPBlocked = true
            null
        }
    }

    private fun tcpPing(host: String): Double? {
        for (port in TCP_PORTS) {
            try {
                Socket().use { socket ->
                    val start = System.nanoTime()
                    socket.connect(InetSocketAddress(host, port), TIMEOUT_SECONDS * 1000)
                    return (System.nanoTime() - start) / 1_000_000.0
                }
            } catch (e: Exception) {
                // try the next port
            }
        }
        return null
    }
}

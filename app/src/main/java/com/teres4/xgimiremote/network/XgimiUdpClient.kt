package com.teres4.xgimiremote.network

import android.content.Context
import com.teres4.xgimiremote.model.XgimiCommand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.nio.charset.StandardCharsets

class XgimiUdpClient(private val context: Context? = null) {

    private val adbClient: AdbClient? by lazy {
        context?.let { AdbClient(it) }
    }

    /**
     * Sends a remote control command directly via high-performance ADB socket (port 5555)
     * with UDP fallback.
     */
    suspend fun sendCommand(
        ipAddress: String,
        command: XgimiCommand,
        port: Int = DEFAULT_PORT,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val cleanIp = ipAddress.trim()
        if (cleanIp.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("IP adresa projektoru nesmí být prázdná."))
        }

        // Fast Direct Path: ADB Port 5555
        val adb = adbClient
        if (command.keyCode != null && adb != null) {
            val adbResult = adb.sendKeyevent(cleanIp, command.keyCode)
            if (adbResult.isSuccess) {
                return@withContext Result.success(Unit)
            }
        }

        // Fallback UDP
        sendUdpPayloadInternal(cleanIp, command.udpPayload, port)
    }

    private fun sendUdpPayloadInternal(
        ipAddress: String,
        payload: String,
        port: Int
    ): Result<Unit> {
        return try {
            val address = InetAddress.getByName(ipAddress)
            val payloadBytes = payload.toByteArray(StandardCharsets.UTF_8)

            DatagramSocket().use { socket ->
                socket.soTimeout = TIMEOUT_MS
                val packet = DatagramPacket(payloadBytes, payloadBytes.size, address, port)
                socket.send(packet)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val DEFAULT_PORT = 16788
        const val TIMEOUT_MS = 500
    }
}

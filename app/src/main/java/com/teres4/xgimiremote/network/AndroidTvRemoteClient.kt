package com.teres4.xgimiremote.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets

class AndroidTvRemoteClient {

    /**
     * Sends Android TV Remote Protocol v2 key injection commands to port 6466 & 6467.
     */
    suspend fun sendKey(ipAddress: String, keyCode: Int, port: Int = 6466, timeoutMs: Int = 1000): Result<Unit> =
        withContext(Dispatchers.IO) {
            val portsToTry = listOf(port, 6467).distinct()
            var anySuccess = false
            var lastError: Throwable? = null

            for (targetPort in portsToTry) {
                try {
                    Socket().use { socket ->
                        socket.connect(InetSocketAddress(ipAddress, targetPort), timeoutMs)
                        socket.soTimeout = timeoutMs
                        val output = socket.getOutputStream()

                        // 1. Google TV Remote Protobuf payload: [Len][0x08][KeyCode][0x10][Direction=0]
                        val protoBufPayload = byteArrayOf(
                            0x04,
                            0x08,
                            (keyCode and 0x7F).toByte(),
                            0x10,
                            0x00
                        )
                        output.write(protoBufPayload)
                        output.flush()

                        // 2. JSON fallback over port 6466/6467
                        val jsonPayload = "{\"type\":\"key\",\"code\":$keyCode}\n".toByteArray(StandardCharsets.UTF_8)
                        output.write(jsonPayload)
                        output.flush()

                        anySuccess = true
                    }
                } catch (e: Exception) {
                    lastError = e
                }
            }

            if (anySuccess) {
                Result.success(Unit)
            } else {
                Result.failure(lastError ?: Exception("Failed to send remote command to port 6466/6467"))
            }
        }
}

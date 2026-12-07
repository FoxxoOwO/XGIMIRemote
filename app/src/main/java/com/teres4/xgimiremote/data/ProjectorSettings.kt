package com.teres4.xgimiremote.data

data class ProjectorSettings(
    val ip: String = "",
    val mac: String = "",
    val bleTokenHex: String = DEFAULT_BLE_TOKEN,
    val autoConnect: Boolean = true,
    val port: Int = DEFAULT_UDP_PORT,
    val gtvPaired: Boolean = false,
    val gtvName: String = "",
    val preferAdb: Boolean = false,
) {
    companion object {
        const val DEFAULT_BLE_TOKEN = "51f55a6d78e450ffffff0000000b000d"
        const val DEFAULT_UDP_PORT = 16788
    }
}

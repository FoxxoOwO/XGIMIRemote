package com.teres4.xgimiremote.model

data class DiscoveredDevice(
    val ip: String,
    val openPorts: List<Int> = emptyList(),
    val isLikelyXgimi: Boolean = false,
    val deviceName: String = "XGIMI Projector ($ip)",
)

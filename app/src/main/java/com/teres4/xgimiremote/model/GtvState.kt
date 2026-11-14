package com.teres4.xgimiremote.model

import java.io.IOException

/** Live state of the Google TV / Android TV remote connection. */
enum class GtvStatus(val label: String) {
    IDLE("Nepřipojeno"),
    CONNECTING("Připojování ke Google TV…"),
    CONNECTED("Google TV připojena"),
    NEEDS_PAIRING("Google TV není spárovaná"),
    ERROR("Google TV nedostupná"),
}

/** Progress of the one-time pairing ceremony. */
enum class GtvPairingState(val label: String) {
    IDLE("Nespárováno"),
    STARTING("Zahajuji párování…"),
    AWAITING_CODE("Zadejte kód z televize"),
    SUCCESS("Spárováno"),
    ERROR("Párování selhalo"),
}

data class GtvState(
    val status: GtvStatus = GtvStatus.IDLE,
    val deviceName: String? = null,
    val model: String? = null,
    val features: Int = 0,
    val isOn: Boolean? = null,
    val error: String? = null,
)

/** Thrown when the TV rejects the pairing exchange. */
class GtvPairingException(
    message: String,
    val status: Int? = null,
) : IOException(message)

/** Thrown when the control port refuses us because the certificate is unknown. */
class GtvNeedsPairingException(message: String) : IOException(message)

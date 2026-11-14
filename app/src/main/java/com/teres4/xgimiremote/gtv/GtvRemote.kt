package com.teres4.xgimiremote.gtv

/**
 * Codec for the Android TV / Google TV *remote* protocol (control port 6466).
 *
 * Wire format mirrors `remotemessage.proto` from the Android TV Remote Service.
 */
internal object GtvRemote {

    /** Feature bitmask exchanged during the handshake. */
    const val FEATURE_PING = 1
    const val FEATURE_KEY = 1 shl 1
    const val FEATURE_IME = 1 shl 2
    const val FEATURE_VOICE = 1 shl 3
    const val FEATURE_POWER = 1 shl 5
    const val FEATURE_VOLUME = 1 shl 6
    const val FEATURE_APP_LINK = 1 shl 9

    /** Bitmask the reference client announces as "active". */
    const val DEFAULT_FEATURES =
        FEATURE_PING or FEATURE_KEY or FEATURE_POWER or FEATURE_VOLUME or FEATURE_APP_LINK

    const val DIRECTION_SHORT = 3

    private const val FIELD_REMOTE_CONFIGURE = 1
    private const val FIELD_REMOTE_SET_ACTIVE = 2
    private const val FIELD_REMOTE_ERROR = 3
    private const val FIELD_REMOTE_PING_REQUEST = 8
    private const val FIELD_REMOTE_PING_RESPONSE = 9
    private const val FIELD_REMOTE_KEY_INJECT = 10
    private const val FIELD_REMOTE_START = 40
    private const val FIELD_REMOTE_SET_VOLUME_LEVEL = 50
    private const val FIELD_REMOTE_APP_LINK_LAUNCH_REQUEST = 90

    fun configure(features: Int, clientName: String, appVersion: String = "1.0.0"): ByteArray =
        PbWriter(128)
            .message(FIELD_REMOTE_CONFIGURE) {
                int32(1, features)
                message(2) {
                    string(1, "XGIMI Remote")
                    string(2, "XGIMI")
                    int32(3, 1)
                    string(4, "1")
                    string(5, clientName)
                    string(6, appVersion)
                }
            }
            .toByteArray()

    fun setActive(features: Int): ByteArray =
        PbWriter(32)
            .message(FIELD_REMOTE_SET_ACTIVE) { int32(1, features) }
            .toByteArray()

    fun pingResponse(val1: Int): ByteArray =
        PbWriter(32)
            .message(FIELD_REMOTE_PING_RESPONSE) { int32(1, val1) }
            .toByteArray()

    fun keyInject(keyCode: Int, direction: Int = DIRECTION_SHORT): ByteArray =
        PbWriter(32)
            .message(FIELD_REMOTE_KEY_INJECT) {
                int32(1, keyCode)
                int32(2, direction)
            }
            .toByteArray()

    fun appLink(appLink: String): ByteArray =
        PbWriter(128)
            .message(FIELD_REMOTE_APP_LINK_LAUNCH_REQUEST) { string(1, appLink) }
            .toByteArray()

    sealed interface Incoming {
        data class Configure(
            val features: Int,
            val model: String?,
            val vendor: String?,
            val packageName: String?,
            val appVersion: String?,
        ) : Incoming

        data class SetActive(val active: Int) : Incoming
        data class PingRequest(val val1: Int) : Incoming
        data class Started(val started: Boolean) : Incoming
        data class Volume(val max: Int, val level: Int, val muted: Boolean) : Incoming
        data class Error(val message: String?) : Incoming
        data class Unsupported(val fieldNumber: Int) : Incoming
    }

    /**
     * Returns null for messages we do not care about (e.g. IME payloads) so callers can
     * skip them without special-casing every field.
     */
    fun parse(payload: ByteArray): Incoming? {
        val reader = PbReader(payload)
        var result: Incoming? = null
        while (!reader.atEnd) {
            val tag = reader.readTag()
            val wireType = PbWire.wireType(tag)
            when (PbWire.fieldNumber(tag)) {
                FIELD_REMOTE_CONFIGURE -> {
                    val nested = PbReader(reader.readBytes())
                    var features = 0
                    var model: String? = null
                    var vendor: String? = null
                    var packageName: String? = null
                    var appVersion: String? = null
                    while (!nested.atEnd) {
                        val inner = nested.readTag()
                        when (PbWire.fieldNumber(inner)) {
                            1 -> features = nested.readVarint().toInt()
                            2 -> {
                                val info = PbReader(nested.readBytes())
                                while (!info.atEnd) {
                                    val infoTag = info.readTag()
                                    when (PbWire.fieldNumber(infoTag)) {
                                        1 -> model = info.readString()
                                        2 -> vendor = info.readString()
                                        5 -> packageName = info.readString()
                                        6 -> appVersion = info.readString()
                                        else -> info.skip(PbWire.wireType(infoTag))
                                    }
                                }
                            }
                            else -> nested.skip(PbWire.wireType(inner))
                        }
                    }
                    result = Incoming.Configure(features, model, vendor, packageName, appVersion)
                }
                FIELD_REMOTE_SET_ACTIVE -> {
                    val nested = PbReader(reader.readBytes())
                    var active = 0
                    while (!nested.atEnd) {
                        val inner = nested.readTag()
                        if (PbWire.fieldNumber(inner) == 1) {
                            active = nested.readVarint().toInt()
                        } else {
                            nested.skip(PbWire.wireType(inner))
                        }
                    }
                    result = Incoming.SetActive(active)
                }
                FIELD_REMOTE_ERROR -> {
                    reader.skip(wireType)
                    result = Incoming.Error(null)
                }
                FIELD_REMOTE_PING_REQUEST -> {
                    val nested = PbReader(reader.readBytes())
                    var val1 = 0
                    while (!nested.atEnd) {
                        val inner = nested.readTag()
                        if (PbWire.fieldNumber(inner) == 1) {
                            val1 = nested.readVarint().toInt()
                        } else {
                            nested.skip(PbWire.wireType(inner))
                        }
                    }
                    result = Incoming.PingRequest(val1)
                }
                FIELD_REMOTE_START -> {
                    val nested = PbReader(reader.readBytes())
                    var started = false
                    while (!nested.atEnd) {
                        val inner = nested.readTag()
                        if (PbWire.fieldNumber(inner) == 1) {
                            started = nested.readVarint() != 0L
                        } else {
                            nested.skip(PbWire.wireType(inner))
                        }
                    }
                    result = Incoming.Started(started)
                }
                FIELD_REMOTE_SET_VOLUME_LEVEL -> {
                    val nested = PbReader(reader.readBytes())
                    var max = 0
                    var level = 0
                    var muted = false
                    while (!nested.atEnd) {
                        val inner = nested.readTag()
                        when (PbWire.fieldNumber(inner)) {
                            6 -> max = nested.readVarint().toInt()
                            7 -> level = nested.readVarint().toInt()
                            8 -> muted = nested.readVarint() != 0L
                            else -> nested.skip(PbWire.wireType(inner))
                        }
                    }
                    result = Incoming.Volume(max, level, muted)
                }
                else -> reader.skip(wireType)
            }
        }
        return result
    }
}

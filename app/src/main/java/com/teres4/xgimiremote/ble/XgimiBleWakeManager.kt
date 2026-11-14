package com.teres4.xgimiremote.ble

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.resume

sealed class BleWakeState {
    data object Idle : BleWakeState()
    data class Advertising(val remainingMs: Long) : BleWakeState()
    data object Success : BleWakeState()
    data class Error(val message: String) : BleWakeState()
}

class XgimiBleWakeManager(private val context: Context) {

    private val _wakeState = MutableStateFlow<BleWakeState>(BleWakeState.Idle)
    val wakeState: StateFlow<BleWakeState> = _wakeState.asStateFlow()

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val bluetoothAdapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    /**
     * Checks whether BLE Advertising is supported and permissions are granted.
     */
    fun isBleSupportedAndEnabled(): Boolean {
        val adapter = bluetoothAdapter ?: return false
        return adapter.isEnabled && adapter.isMultipleAdvertisementSupported
    }

    /**
     * Checks if the required Bluetooth advertise permission is granted.
     */
    fun hasAdvertisePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * Converts a hex token string (e.g. "51f55a6d78e450ffffff0000000b000d") into a ByteArray.
     */
    fun hexStringToByteArray(hex: String): ByteArray {
        val cleanHex = hex.replace(" ", "").replace(":", "").replace("-", "")
        if (cleanHex.isEmpty() || (cleanHex.length % 2 != 0)) {
            // Pad or fallback
            val padded = if (cleanHex.length % 2 != 0) "0$cleanHex" else cleanHex
            if (padded.isEmpty()) return byteArrayOf()
            return parseHex(padded)
        }
        return parseHex(cleanHex)
    }

    private fun parseHex(cleanHex: String): ByteArray {
        val len = cleanHex.length
        val data = ByteArray(len / 2)
        var i = 0
        while (i < len - 1) {
            val high = Character.digit(cleanHex[i], 16)
            val low = Character.digit(cleanHex[i + 1], 16)
            if (high != -1 && low != -1) {
                data[i / 2] = ((high shl 4) + low).toByte()
            } else {
                data[i / 2] = 0
            }
            i += 2
        }
        return data
    }

    /**
     * Broadcasts the BLE wake signal for [durationMs] (default 4 seconds).
     */
    suspend fun sendPowerOnBleSignal(
        tokenHex: String,
        durationMs: Long = DEFAULT_ADVERTISE_DURATION_MS
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled) {
            val err = "Bluetooth is turned off or not available on this device."
            _wakeState.value = BleWakeState.Error(err)
            return@withContext Result.failure(IllegalStateException(err))
        }

        if (!hasAdvertisePermission()) {
            val err = "Bluetooth Advertise permission is not granted."
            _wakeState.value = BleWakeState.Error(err)
            return@withContext Result.failure(SecurityException(err))
        }

        val advertiser: BluetoothLeAdvertiser? = try {
            adapter.bluetoothLeAdvertiser
        } catch (e: SecurityException) {
            val err = "Security exception accessing BLE Advertiser: ${e.message}"
            _wakeState.value = BleWakeState.Error(err)
            return@withContext Result.failure(e)
        }

        if (advertiser == null) {
            val err = "BLE Advertising is not supported by this hardware."
            _wakeState.value = BleWakeState.Error(err)
            return@withContext Result.failure(IllegalStateException(err))
        }

        val tokenBytes = hexStringToByteArray(tokenHex)
        if (tokenBytes.isEmpty()) {
            val err = "Invalid BLE Wake Token format."
            _wakeState.value = BleWakeState.Error(err)
            return@withContext Result.failure(IllegalArgumentException(err))
        }

        // Target Service UUID: 00001812-0000-1000-8000-00805f9b34fb
        val serviceUuid = ParcelUuid(UUID.fromString(XGIMI_HID_SERVICE_UUID))

        val advertiseSettings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(false)
            .setTimeout(0) // Continuous until stopped manually
            .build()

        val advertiseData = AdvertiseData.Builder()
            .addServiceUuid(serviceUuid)
            .addManufacturerData(XGIMI_MANUFACTURER_ID, tokenBytes)
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .build()

        var advertiseErrorCode: Int? = null

        val callback = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                super.onStartFailure(errorCode)
                advertiseErrorCode = errorCode
            }
        }

        try {
            advertiser.startAdvertising(advertiseSettings, advertiseData, callback)
            _wakeState.value = BleWakeState.Advertising(durationMs)

            // Stream progress updates or delay
            val startTime = System.currentTimeMillis()
            var elapsed = 0L
            while (elapsed < durationMs) {
                val errCode = advertiseErrorCode
                if (errCode != null) {
                    val errorReason = getAdvertiseErrorReason(errCode)
                    val err = "BLE advertising failed ($errorReason)"
                    advertiser.stopAdvertising(callback)
                    _wakeState.value = BleWakeState.Error(err)
                    return@withContext Result.failure(Exception(err))
                }
                delay(200L)
                elapsed = System.currentTimeMillis() - startTime
                val remaining = (durationMs - elapsed).coerceAtLeast(0)
                _wakeState.value = BleWakeState.Advertising(remaining)
            }

            advertiser.stopAdvertising(callback)
            _wakeState.value = BleWakeState.Success
            Result.success(Unit)
        } catch (e: SecurityException) {
            val err = "Permission error during advertising: ${e.message}"
            _wakeState.value = BleWakeState.Error(err)
            Result.failure(e)
        } catch (e: Exception) {
            try {
                advertiser.stopAdvertising(callback)
            } catch (_: Exception) {}
            val err = "BLE advertising error: ${e.message}"
            _wakeState.value = BleWakeState.Error(err)
            Result.failure(e)
        }
    }

    private fun getAdvertiseErrorReason(errorCode: Int): String = when (errorCode) {
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "Data too large"
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "Too many advertisers"
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "Already started"
        AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "Internal error"
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "Feature unsupported"
        else -> "Error code $errorCode"
    }

    companion object {
        const val XGIMI_HID_SERVICE_UUID = "00001812-0000-1000-8000-00805f9b34fb"
        const val XGIMI_MANUFACTURER_ID = 0x0046 // 70 decimal
        const val DEFAULT_ADVERTISE_DURATION_MS = 4000L
    }
}

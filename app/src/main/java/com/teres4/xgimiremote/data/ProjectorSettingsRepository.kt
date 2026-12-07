package com.teres4.xgimiremote.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "xgimi_projector_settings")

class ProjectorSettingsRepository(private val context: Context) {

    private object PreferencesKeys {
        val KEY_IP = stringPreferencesKey("projector_ip")
        val KEY_MAC = stringPreferencesKey("projector_mac")
        val KEY_BLE_TOKEN = stringPreferencesKey("ble_token_hex")
        val KEY_AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val KEY_PORT = intPreferencesKey("udp_port")
        val KEY_GTV_PAIRED = booleanPreferencesKey("gtv_paired")
        val KEY_GTV_NAME = stringPreferencesKey("gtv_name")
        val KEY_PREFER_ADB = booleanPreferencesKey("prefer_adb")
    }

    val settingsFlow: Flow<ProjectorSettings> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val ip = preferences[PreferencesKeys.KEY_IP] ?: ""
            val mac = preferences[PreferencesKeys.KEY_MAC] ?: ""
            val bleTokenHex = preferences[PreferencesKeys.KEY_BLE_TOKEN] ?: ProjectorSettings.DEFAULT_BLE_TOKEN
            val autoConnect = preferences[PreferencesKeys.KEY_AUTO_CONNECT] ?: true
            val port = preferences[PreferencesKeys.KEY_PORT] ?: ProjectorSettings.DEFAULT_UDP_PORT
            val gtvPaired = preferences[PreferencesKeys.KEY_GTV_PAIRED] ?: false
            val gtvName = preferences[PreferencesKeys.KEY_GTV_NAME] ?: ""
            val preferAdb = preferences[PreferencesKeys.KEY_PREFER_ADB] ?: false
            ProjectorSettings(
                ip = ip,
                mac = mac,
                bleTokenHex = bleTokenHex,
                autoConnect = autoConnect,
                port = port,
                gtvPaired = gtvPaired,
                gtvName = gtvName,
                preferAdb = preferAdb,
            )
        }

    suspend fun updateSettings(
        ip: String,
        mac: String,
        bleTokenHex: String,
        autoConnect: Boolean,
        port: Int = ProjectorSettings.DEFAULT_UDP_PORT,
    ) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_IP] = ip.trim()
            preferences[PreferencesKeys.KEY_MAC] = mac.trim()
            preferences[PreferencesKeys.KEY_BLE_TOKEN] = bleTokenHex.trim()
            preferences[PreferencesKeys.KEY_AUTO_CONNECT] = autoConnect
            preferences[PreferencesKeys.KEY_PORT] = port
        }
    }

    suspend fun updateIp(ip: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_IP] = ip.trim()
        }
    }

    suspend fun updateMac(mac: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_MAC] = mac.trim()
        }
    }

    suspend fun updateBleToken(bleTokenHex: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_BLE_TOKEN] = bleTokenHex.trim()
        }
    }

    suspend fun updateAutoConnect(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_AUTO_CONNECT] = enabled
        }
    }

    suspend fun updatePort(port: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_PORT] = port
        }
    }

    /** Remembers that a Google TV certificate pairing exists (keys are stored separately). */
    suspend fun updateGtvPairing(paired: Boolean, name: String = "") {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_GTV_PAIRED] = paired
            preferences[PreferencesKeys.KEY_GTV_NAME] = name.trim()
        }
    }

    suspend fun updatePreferAdb(preferAdb: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.KEY_PREFER_ADB] = preferAdb
        }
    }
}

# XGIMI Remote

Android remote control for XGIMI projectors (built against the XGIMI Elfin), written in Kotlin with
Jetpack Compose. The app controls the projector over the network — using the **Google TV Remote API**
(the same protocol the official Google TV app uses), or ADB/UDP as a fallback — and can wake the
projector from standby over **Bluetooth LE**.

## Features

- **Power on from standby over BLE** — broadcasts the XGIMI wake advertisement
  (service UUID `00001812-0000-1000-8000-00805f9b34fb`, manufacturer ID `0x0046`) with your saved
  wake token, so the projector boots without reaching for the original remote.
- **Google TV Remote API control** — D-Pad, OK, Back, Home, Menu, volume, mute and power off, sent
  over the paired TLS channel (port 6466). Pairing is done in-app: the projector shows a 6-digit code
  which the app submits, and the client certificate is generated and stored locally.
- **ADB / UDP fallback** — when the Google TV channel is not available, commands go over ADB
  (port 5555) or the legacy UDP protocol, selectable in Settings.
- **Automatic discovery** — finds projectors on the local network via NSD
  (`_androidtvremote2._tcp`) and a port-scan probe (RTSP 554 / HTTP 8080), then fills in the IP.
- **Settings** — projector IP, MAC, custom BLE wake token (hex), port, auto-connect, and a toggle
  between the Google TV API and ADB.

## Requirements

- Android 8.0 (API 26) or newer; tested on Android 17 (API 37).
- Projector and phone on the same Wi-Fi/LAN.
- For BLE wake: Bluetooth permissions granted (the app asks on first use).
- Android 17+: the local network permission (`ACCESS_LOCAL_NETWORK`) is requested/declared, otherwise
  all LAN traffic is blocked by Local Network Protection.

## Build

```bash
./gradlew assembleDebug          # debug APK
./gradlew assembleRelease        # signed release APK (needs keystore.properties)
./gradlew testDebugUnitTest      # unit tests
```

Release signing is read from a local, git-ignored `keystore.properties`:

```properties
storeFile=C:/path/to/key.jks
storePassword=******
keyAlias=key
keyPassword=******
```

Without that file the release build simply stays unsigned.

## Usage

1. Install and open the app; grant Bluetooth and notification permissions when asked.
2. Open **Settings**, tap **Najít projektor** (Find projector) and pick your device, or type its IP.
3. Tap **Spárovat s Google TV** (Pair with Google TV); enter the 6-digit code shown on the projector.
4. Go back and control the projector. If the Google TV channel is unavailable, enable
   **Ovládat přes ADB**.

The UI is in Czech; the code and docs are in English.

## Architecture

MVVM with unidirectional data flow:

| Layer | Package | Responsibility |
|---|---|---|
| UI | `ui/` | Compose screens, theme, navigation (adaptive) |
| State | `viewmodel/` | `XgimiRemoteViewModel` + `XgimiRemoteUiState` |
| Transport | `network/` | Google TV pairing/remote (TLS + protobuf), NSD discovery, ADB, UDP |
| Protocol | `gtv/` | Protobuf framing, TLS client credentials |
| BLE | `ble/` | Wake advertisement broadcaster |
| Storage | `data/` | DataStore-backed `ProjectorSettingsRepository` |

## Status

Early-stage project, no automated device tests: pairing and control code is verified against unit
tests for the framing/protocol layer only.

## License

No license file yet — all rights reserved by the author until one is added.

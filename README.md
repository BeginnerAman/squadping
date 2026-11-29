# SquadPing

**Zero-Network Walkie-Talkie, Offline Group Chat, and Precision Squad Radar for Android.**

SquadPing turns any Android phone and regular earphones into an offline group communicator and live compass radar. It works in Airplane Mode, on remote mountain highways, inside crowded concerts or festivals, on trains, and across college campuses without SIM cards, cellular data, backend servers, or paid APIs.

---

## Why SquadPing Exists

When a group travels together or meets in crowded places, mobile networks fail first:

- **Highway and Mountain Trips:** Dedicated helmet intercom hardware (such as Sena or Cardo) costs $150 to $400 per rider. SquadPing works on the phones and earphones people already carry.
- **Concerts, Melas, and Stadiums:** Cellular towers overload when thousands of people gather in one spot. Calls fail and chat apps spin endlessly.
- **Train Journeys and Treks:** Mobile signal drops between stations and inside valleys, separating friends in different coaches or along a trail.
- **Zero Server Costs:** Everything runs peer-to-peer between phones using local radios, phone GPS satellites, and on-device sensors.

---

## Key Features

### 1. Universal Activity Modes
Choose a mode on the home screen and the interface adapts its quick signals and alerts automatically:

| Mode | Best For | Quick Signals | Distance Alert Default |
| :--- | :--- | :--- | :--- |
| **Friends** | Hostels, parks, campuses | Meet Here, On My Way, Ping Me, Wait Up | 250 m |
| **Crowd** | Concerts, malls, festivals | At Gate, Found Spot, Need Help, Wait Here | 180 m |
| **Travel** | Trains, buses, roadtrips | Tea Stop, Next Stop, Need Help, Hold On | 300 m |
| **Ride & Trek** | Bike convoys, hiking trails | Break, Hazard, Assistance, Wait Up | 400 m |

### 2. Multi-Hop Offline Walkie-Talkie
- **Push-to-Talk (PTT) and Mic Lock:** Hold to talk like a classic radio, or lock the mic hands-free when mounted on handlebars.
- **Half-Duplex Channel Busy Guard:** Prevents two friends from talking over each other at once, displaying the active speaker's name and playing a gentle busy tone.
- **4:1 Compressed Voice (IMA-ADPCM):** Compresses 8 kHz PCM audio from 16 KB/s down to ~4 KB/s in pure Kotlin for cleaner multi-hop delivery and longer range.
- **Bluetooth Headset Mic and Button PTT:** Route audio through connected Bluetooth intercoms or earbuds and trigger PTT with hardware media/hook buttons via Android `MediaSession`.
- **Voice Clip Replay and Radio FX:** Automatically saves recent voice turns (up to 8 clips in memory) with synthesized squelch click, roger beep, and mute mode.

### 3. Auto-Zoom Radar, Breadcrumb Trail, and Precision Finder
- **Live Squad Compass and Trail:** Uses offline GPS satellites and your phone's rotation sensor to plot every member relative to your heading, plus a dashed path trail showing where you have traveled.
- **Tap to Lock-On:** Tap any friend dot or peer card to switch into Precision Lock-On mode with a rotating direction arrow and distance readout.
- **Smoothed BLE Close-Range Proximity:** Pairs GPS with a Bluetooth Low Energy (BLE) RSSI beacon filtered across a 5-sample trimmed window so indoor proximity tiers (`FAR`, `APPROACHING`, `CLOSE`, `ARRIVED`) stay steady without distance jumps.
- **Offline Pin Spot:** Save your parked bike, entry gate, or campsite location (guarded by an outdoor GPS accuracy check of 25 m or better) and navigate straight back to it offline.

### 4. Instant Offline QR Join and Group Chat
- **Offline QR Show and Scan:** Generate and scan squad channel + mode QR codes completely offline using ZXing + CameraX (with on-demand camera permission only when scanning).
- **Group Chat with Unsend:** Send text messages across direct or multi-hop peers with zero internet, and choose **Delete for Me** or **Delete for Everyone** on any sent message or voice clip.

### 5. Crowd Beacon, Opt-In Buzz, and Emergency SOS
- **Find-Friend Screen Beacon:** Flashes a full-screen synchronized color derived from your Squad Channel Code so friends can spot each other in dark crowds.
- **Privacy-Safe Opt-In Buzz:** Disabled by default. Only when a friend explicitly enables **Allow Friends to Buzz Me** can someone trigger a locate vibration on their phone (rate-limited by an 8-second cooldown).
- **Emergency SOS:** Requires confirmation to prevent accidental taps. Broadcasts an urgent alert across the mesh, plays a 4-pulse synthesized siren, triggers strong vibration, posts a high-priority notification, and gives teammates a one-tap **Locate** button to lock onto the sender.

---

## How It Works Under the Hood

```mermaid
flowchart LR
    UI["Jetpack Compose HUD (Radar, Chat, PTT)"] <--> State["StateFlow (SquadUiState)"]
    State <--> Mgr["MeshSquadManager"]
    Mgr <--> Nearby["Nearby Connections (BLE and Wi-Fi Direct)"]
    Mgr <--> BLE["BleProximityTracker (5-Sample Smoothed RSSI)"]
    Mgr <--> Audio["WalkieTalkieAudioEngine (IMA-ADPCM, BT SCO, MediaSession)"]
    Mgr <--> Sensors["LocationManager and SensorManager (GPS and Compass)"]
    Service["SquadForegroundService (ConnectedDevice, Mic, Location)"] --> Mgr
```

### Mesh Networking and Multi-Hop Relay
1. **Channel Isolation:** Squad codes are normalized into a service ID (`com.squadping.mesh.<CODE>`), so nearby unrelated groups do not cross-talk.
2. **Collision-Free Handshake:** When two phones discover each other via Google Nearby Connections (`Strategy.P2P_CLUSTER`), a deterministic ID tie-breaker (`riderId < remoteId`) prevents simultaneous connection collisions, backed by automatic retries (up to 3 attempts) and a 20-second discovery refresh watchdog.
3. **TTL Flooding with Deduplication:** Every packet carries a unique 64-bit `msgId` and `ttl = 3`. Peers cache the last 700 message IDs in a bounded `LinkedHashSet` and relay unseen packets (`ttl - 1`) to other connected endpoints, extending convoy range beyond a single link.
4. **Stale Peer Detection:** Tracks exact `endpointId` to `riderId` mappings and prunes peers after 24 seconds of silence so disconnected users appear offline accurately.

### Compact Binary Packet Protocol (`PacketCodec`)
Instead of verbose JSON, SquadPing encodes packets into compact big-endian byte buffers (`MAGIC = 0x54`) to minimize latency and radio airtime:

| Packet Type | Code | Payload Contents |
| :--- | :---: | :--- |
| **Beacon** | `1` | Latitude, longitude, speed (km/h), battery %, `allowBuzz` flag, timestamp |
| **Signal** | `2` | Signal ordinal (`QUICK_ONE..FOUR`, `SOS_EMERGENCY`, `BUZZ_NUDGE`), target ID, timestamp |
| **Voice (Legacy & ADPCM)** | `3`, `6` | `sessionId` (shared across one PTT turn) + 4:1 IMA-ADPCM (`~4 KB/s`) or raw PCM audio |
| **Chat** | `4` | Timestamp + UTF-8 bounded text (up to 512 bytes, safe multi-byte truncation) |
| **Delete** | `5` | Target kind (`CHAT` or `VOICE_CLIP`) + target ID (verified against original `originId`) |

### Audio Pipeline Efficiency
- Captures **8 kHz, 16-bit mono PCM** and compresses it 4:1 via pure-Kotlin **`ImaAdpcmCodec`** (`~4 KB/s`), slashing BLE and Wi-Fi Direct airtime while keeping decode overhead near zero.
- Supports optional **Bluetooth SCO** headset microphone routing and **`MediaSession`** hardware button PTT for helmet intercoms and earbuds.
- Enables hardware `NoiseSuppressor` when available, and pauses/flushes `AudioTrack` after `1.5 seconds` of silence so the audio DSP enters low-power sleep.
- Synthesizes all radio clicks, channel busy beeps, roger beeps, proximity ticks, arrival chimes, and the 4-pulse SOS siren mathematically using sine waves (`kotlin.math.sin`) with zero bundled audio files.

### GPS Accuracy and Battery Discipline
- **Location Filtering:** Blocks coarse `NETWORK_PROVIDER` (cell-tower / Wi-Fi) jumps whenever an active `GPS_PROVIDER` fix is present, and drops high-error spikes above 35 m.
- **Outdoor Pin Gate:** Saving a Spot Pin requires a live `GPS_PROVIDER` fix with accuracy of 25 m or better, preventing indoor drift.
- **Power Discipline:** Compass sensor runs at `SENSOR_DELAY_NORMAL` with a 2.5-degree deadband to avoid unnecessary UI recompositions, and screen keep-on is opt-in rather than forced.

---

## Tech Stack

- **Language:** Kotlin 2.0.21
- **UI Framework:** Jetpack Compose + Material 3 (Compose BOM `2024.11.00`), Edge-to-Edge with `WindowInsets.safeDrawing` and `adjustResize`
- **Offline P2P Mesh:** Google Play Services Nearby Connections (`19.3.0`)
- **Close-Range Proximity:** Android `BluetoothLeAdvertiser` and `BluetoothLeScanner` with trimmed-mean RSSI smoothing
- **Offline QR:** CameraX (`1.4.0`) + ZXing Core (`3.5.3`) with zero Play Services model download
- **Audio & DSP:** Android `AudioRecord`, `AudioTrack`, `NoiseSuppressor`, `MediaSession`, Bluetooth SCO, and pure-Kotlin `ImaAdpcmCodec`
- **Location & Orientation:** Android `LocationManager` (`GPS_PROVIDER`) and `SensorManager` (`TYPE_ROTATION_VECTOR`)
- **Concurrency:** Kotlin Coroutines & `StateFlow`
- **Testing:** JUnit 4 unit tests covering spherical radar geometry, RSSI smoothing, ADPCM voice codec, offline QR payload parsing, binary packet round-trips, UTF-8 bounds, and channel normalization
- **CI/CD & Optimization:** GitHub Actions (`JDK 17`, `Gradle 8.10.2`), R8 code minification and resource shrinking producing a minified release APK (`SquadPing.apk`)

---

## Download and Quick Start

1. Download **`SquadPing.apk`** from the [Releases](https://github.com/BeginnerAman/squadping/releases) page.
2. Install on two or more Android phones (Android 8.0 / API 26 or higher).
3. Turn ON **Bluetooth**, **Wi-Fi**, and **Location** on each phone (mobile data / SIM can stay OFF).
4. Enter your nickname, pick any mode, and enter the same **Squad Channel Code** on all phones (or tap Shuffle and Share).
5. Tap **Join Offline Squad**. Once connected, hold **Hold to Talk**, open **Chat & Clips**, or tap a friend dot on the radar to track them.

---

## Building from Source (Cloud or Local)

This project builds cleanly with zero proprietary API keys or local secrets:

- **Cloud Build:** Every push to `main` runs `.github/workflows/build-apk.yml`, executes unit tests (`gradle testDebugUnitTest`), builds the R8-minified release APK (`gradle assembleRelease`), and updates the `latest` GitHub Release.
- **Local Build:**
  ```bash
  gradle testDebugUnitTest assembleRelease
  ```
  Requires JDK 17 and Android SDK Platform 35 (`minSdk 26`, `targetSdk 35`).

---

## Project Structure

```text
app/src/main/java/com/squadping/app/
  MainActivity.kt                    # Activity lifecycle, permissions, edge-to-edge, session persistence
  model/SquadModels.kt               # Modes, signals, state models, SavedSpotPin, channel hashing
  mesh/
    PacketCodec.kt                   # Compact binary encoder/decoder (Beacon, Signal, Voice/ADPCM, Chat, Delete)
    MeshSquadManager.kt              # Nearby P2P mesh, multi-hop relay, half-duplex guard, GPS filter, buzz/SOS
    BleProximityTracker.kt           # BLE manufacturer-data advertiser & 5-sample smoothed RSSI scanner
  audio/
    ImaAdpcmCodec.kt                 # Pure-Kotlin 4:1 IMA-ADPCM voice codec (16 KB/s to ~4 KB/s)
    HeadsetPttController.kt          # MediaSession hardware button listener for Bluetooth/helmet PTT
    WalkieTalkieAudioEngine.kt       # 8 kHz capture/playback, BT SCO routing, clip replay, synth tones
  service/
    SquadForegroundService.kt        # Background foreground service & high-priority SOS notification
  util/
    GeoRadarMath.kt                  # Haversine distance, bearing, RSSI smoothing, auto-zoom, proximity tiers
  ui/
    theme/Theme.kt                   # Midnight Slate, Cobalt Blue & Platinum palette
    theme/SquadIcons.kt              # Monochrome vector icon mappings
    JoinSquadScreen.kt               # Sticky header, Quick Reconnect, QR scan/show, mode grid & onboarding
    SquadCockpitScreen.kt            # Top bar, Radar/Chat tabs, Controls sheet, PTT dock, Delete modal
    SquadRadarCanvas.kt              # Density-independent radar, breadcrumb trail, Pin marker & Compass
    QrCodeUtils.kt                   # Offline ZXing QR generator & payload parser
    QrScannerDialog.kt               # Offline CameraX + ZXing QR scanner dialog
    BeaconOverlay.kt                 # Full-screen synchronized squad color beacon
```

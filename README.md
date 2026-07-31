# AirPlay Monitor — Android as Mac secondary display

Receive **AirPlay screen mirroring** from a Mac on an Android tablet so you can use the tablet as a wireless second monitor.

## Features

- mDNS / Bonjour discovery (`_airplay._tcp` + `_raop._tcp`)
- AirPlay legacy mirror protocol (pairing, FairPlay, SETUP/RECORD)
- Encrypted H.264 mirror stream → MediaCodec → fullscreen display
- Foreground service so streaming continues in the background

## Requirements

- Android 7.0+ (API 24)
- Mac and tablet on the **same Wi‑Fi** (no client isolation)
- NDK 27 (for FairPlay native library; installed automatically if SDK is configured)

## Build & install

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Usage

### Android
1. Open **AirPlay Monitor**
2. Allow notifications / nearby devices if asked
3. Service auto-starts and shows as **AirPlay Monitor** on the LAN (port **7000**)

### Mac
1. Control Center → **Screen Mirroring**
2. Select **AirPlay Monitor**
3. Choose **Mirror** or **Use As Separate Display**
4. The tablet opens a fullscreen viewer when the stream starts

## Project layout

```
app/src/main/java/com/airplaymonitor/app/
  protocol/     AirPlayServer, FairPlay, pairing, mirror TCP, binary plist
  service/      Foreground receiver + mDNS
  video/        MediaCodec decoder + frame bus
  ui/           Main + fullscreen Display
app/src/main/cpp/   PlayFair (FairPlay ekey decrypt) via JNI
```

## Limitations

- Audio not rendered yet
- DRM video (Apple TV app) is not decryptable
- Enterprise / guest Wi‑Fi that blocks multicast will hide the device from the Mac

## Credits & third-party code

See **[THIRD_PARTY.md](THIRD_PARTY.md)** for full notices.

- **Protocol reference** (not a full copy of those repos):  
  [RPiPlay](https://github.com/FD-/RPiPlay), [UxPlay](https://github.com/FDH2/UxPlay), [shairplay](https://github.com/juhovh/shairplay)
- **Vendored:** PlayFair C sources under `app/src/main/cpp/playfair/` (upstream license applies)
- **Dependencies:** JmDNS, Bouncy Castle, AndroidX (via Gradle)

You do not need git submodules to other AirPlay projects to build this app.

## License

- App code: MIT (unless otherwise noted)
- PlayFair: original license in `app/src/main/cpp/playfair/LICENSE.md`

This project is not affiliated with Apple Inc. AirPlay is a trademark of Apple Inc.

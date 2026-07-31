# AirPlay Monitor — Mac → Android secondary display

## What this app does

Turns your Android tablet into an **AirPlay receiver**. On a Mac on the same Wi‑Fi network you can:

1. Open **Control Center → Screen Mirroring**
2. Select **AirPlay Monitor**
3. Choose **Mirror** or **Use As Separate Display**

The tablet shows the mirrored (or extended) desktop fullscreen.

## Setup

1. Build and install the debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```
2. Open **AirPlay Monitor** on the tablet.
3. Grant notification / nearby-devices permissions if prompted.
4. Wait until the status says the service is running (port **7000**).
5. On the Mac, open Screen Mirroring and pick **AirPlay Monitor**.

## Requirements

- Android 7.0+ tablet and Mac on the **same Wi‑Fi** (not guest/isolated/VPN-split).
- Multicast/mDNS allowed on the network (many “AP isolation” / enterprise Wi‑Fi break discovery).
- Firewall on Mac must allow local network access to the tablet.

## Logs

```bash
adb logcat -s AirPlayMonitor:* Timber:* FairPlayNative:* AirPlay:*
# or broader:
adb logcat | grep -iE 'airplay|fairplay|mirror|jmdns'
```

## Architecture (v1.1)

| Piece | Role |
|--------|------|
| `AirPlayServer` | HTTP/RTSP on port 7000 (info, pair, FairPlay, SETUP, RECORD) |
| `NetworkDiscoveryService` | JmDNS `_airplay._tcp` + `_raop._tcp` |
| `FairPlaySession` + native PlayFair | Decrypts stream AES key |
| `MirrorStreamServer` | TCP video frames (128-byte headers + H.264) |
| `VideoDecoder` + `DisplayActivity` | MediaCodec → fullscreen SurfaceView |

## Known limitations

- Audio from the Mac is not rendered yet (video path is primary for secondary display).
- Some locked-down networks block mDNS; both devices must be on a normal LAN.
- FairPlay DRM movie content (Apple TV app) is not supported (same as other open receivers).
- First connection can take a few seconds while pairing completes.

## Troubleshooting

| Symptom | What to try |
|---------|-------------|
| Device not listed on Mac | Same Wi‑Fi; restart service; `dns-sd -B _airplay._tcp` on Mac |
| Connects then drops | Check logcat for pair-verify / fp-setup errors |
| Black screen | Confirm frames in log (`Video streaming active`); reopen Display |
| Port in use | Reboot tablet or stop other AirPlay apps using 7000 |

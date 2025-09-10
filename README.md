# AirPlay Monitor - Android Extended Display

An Android application that receives AirPlay mirroring from Mac devices and functions as an extended display with good stability and performance.

## Features

- **AirPlay Receiver**: Implements AirPlay protocol to receive screen mirroring from Mac devices
- **Extended Display**: Functions as a secondary display for Mac computers
- **Network Discovery**: Automatic discovery via Bonjour/mDNS protocol
- **Video Decoding**: Hardware-accelerated H.264 video decoding
- **Performance Monitoring**: Real-time performance metrics and optimization
- **Connection Management**: Robust connection handling with automatic reconnection
- **Buffer Management**: Optimized video frame buffering for smooth playback

## Requirements

- Android 7.0 (API level 24) or higher
- WiFi connection (same network as Mac)
- Mac with AirPlay support
- Sufficient device performance for video decoding

## Installation

1. Clone this repository
2. Open in Android Studio
3. Build and install on your Android device
4. Grant required permissions when prompted

## Usage

### On Android Device:
1. Launch the AirPlay Monitor app
2. Tap "Start AirPlay Service"
3. Ensure your device is connected to the same WiFi network as your Mac
4. The device will appear as "AirPlay Monitor" in available displays

### On Mac:
1. Click the AirPlay icon in the menu bar (or go to System Preferences > Displays)
2. Select "AirPlay Monitor" from the list of available displays
3. Choose "Extend Desktop" for extended display mode or "Mirror Display" for mirroring
4. Your Android device will now function as an extended display

## Architecture

### Core Components

- **NetworkDiscoveryService**: Handles mDNS/Bonjour service advertisement
- **RTSPServer**: Implements RTSP protocol for AirPlay communication
- **AirPlayReceiverService**: Main service coordinating all components
- **VideoDecoder**: Hardware-accelerated H.264 video decoding
- **VideoRenderer**: Renders decoded video frames to display surface
- **ExtendedDisplayService**: Manages virtual display functionality
- **ConnectionManager**: Monitors network connectivity and handles reconnection
- **PerformanceMonitor**: Tracks performance metrics and optimization
- **BufferManager**: Manages video frame buffering for smooth playback

### Protocol Implementation

The app implements the AirPlay mirroring protocol including:
- mDNS service discovery
- RTSP session management
- H.264 video stream reception
- Real-time video decoding and rendering

## Performance Optimization

- **Hardware Acceleration**: Uses Android's MediaCodec for H.264 decoding
- **Buffer Management**: Intelligent frame buffering to prevent drops
- **Memory Pool**: Reuses byte arrays to reduce garbage collection
- **Performance Monitoring**: Real-time metrics for optimization
- **Adaptive Quality**: Adjusts based on device performance

## Permissions Required

- `INTERNET`: Network communication
- `ACCESS_NETWORK_STATE`: Network status monitoring
- `ACCESS_WIFI_STATE`: WiFi information access
- `CHANGE_WIFI_MULTICAST_STATE`: mDNS functionality
- `SYSTEM_ALERT_WINDOW`: Overlay display
- `FOREGROUND_SERVICE`: Background service operation
- `WAKE_LOCK`: Prevent device sleep during streaming

## Troubleshooting

### Connection Issues
- Ensure both devices are on the same WiFi network
- Check firewall settings on Mac
- Restart the AirPlay service if connection fails

### Performance Issues
- Close other apps to free up resources
- Check WiFi signal strength
- Monitor performance metrics in the app

### Video Quality Issues
- Ensure strong WiFi connection
- Check device hardware capabilities
- Monitor dropped frame rates

## Development

### Building
```bash
./gradlew assembleDebug
```

### Testing
```bash
./gradlew test
./gradlew connectedAndroidTest
```

### Dependencies
- AndroidX libraries for modern Android development
- JmDNS for network discovery
- Media3 for video processing
- Kotlin Coroutines for asynchronous operations
- Timber for logging

## Technical Details

### Video Processing
- Supports H.264 video streams
- Hardware-accelerated decoding via MediaCodec
- Configurable resolution and frame rate
- Adaptive bitrate based on network conditions

### Network Protocol
- Implements AirPlay RTSP protocol
- mDNS service advertisement
- TCP connection management
- Error recovery and reconnection

### Display Management
- Overlay window for extended display
- Fullscreen mode support
- Touch input handling (future enhancement)
- Multi-resolution support

## Known Limitations

- Audio streaming not yet implemented
- Touch input from Android to Mac not supported
- Limited to H.264 video codec
- Requires same WiFi network

## Future Enhancements

- Audio streaming support
- Touch input forwarding
- Multiple codec support
- Direct WiFi connection
- Improved UI/UX
- Settings configuration

## Contributing

1. Fork the repository
2. Create a feature branch
3. Make your changes
4. Add tests if applicable
5. Submit a pull request

## License

This project is licensed under the MIT License - see the LICENSE file for details.

## Disclaimer

This is an educational project implementing the AirPlay protocol. AirPlay is a trademark of Apple Inc. This implementation is not affiliated with or endorsed by Apple Inc.

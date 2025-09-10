#!/bin/bash

# Monitor AirPlay logs from Android device
echo "Monitoring AirPlay Monitor logs..."
echo "=================================="
echo "Make sure your Android device is connected via USB"
echo "Try connecting from your Mac while this is running"
echo ""

# Check if adb is available
if ! command -v adb >/dev/null 2>&1; then
    # Try with Android SDK path
    ADB_PATH="$HOME/Library/Android/sdk/platform-tools/adb"
    if [ -f "$ADB_PATH" ]; then
        alias adb="$ADB_PATH"
    else
        echo "❌ adb not found. Please ensure Android SDK is installed."
        exit 1
    fi
fi

# Check if device is connected
if ! adb devices | grep -q "device$"; then
    echo "❌ No Android device connected. Please connect your device via USB."
    exit 1
fi

echo "📱 Device connected. Starting log monitoring..."
echo "🔍 Looking for AirPlay-related logs..."
echo ""

# Monitor logs with filters for AirPlay activity
echo "Starting log monitoring... Press Ctrl+C to stop"
echo ""

adb logcat -c  # Clear existing logs
adb logcat | grep -E "(AirPlay|RTSP|HTTP|Server|Service|Error|Exception|Failed|Started|Port)" --line-buffered | while read line; do
    timestamp=$(date '+%H:%M:%S')
    echo "[$timestamp] $line"
done

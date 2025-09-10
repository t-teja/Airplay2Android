#!/bin/bash

echo "🔍 AirPlay Monitor Service Debug"
echo "================================"

# Check if adb is available
if ! command -v adb >/dev/null 2>&1; then
    echo "❌ adb not found. Please ensure Android SDK is installed."
    exit 1
fi

# Check if device is connected
if ! adb devices | grep -q "device$"; then
    echo "❌ No Android device connected. Please connect your device via USB."
    exit 1
fi

echo "📱 Device connected. Checking service status..."
echo ""

echo "1. Clearing logs and checking service startup..."
adb logcat -c  # Clear logs

echo "2. Checking if AirPlay Monitor app is running..."
adb shell "ps | grep airplaymonitor || ps -A | grep airplaymonitor" 2>/dev/null

echo ""
echo "3. Checking for recent AirPlay logs (last 50 lines)..."
adb logcat -d | grep -i "airplay\|http\|rtsp\|server\|service" | tail -20

echo ""
echo "4. Testing port connectivity..."
echo "   Port 7100 (HTTP):"
nc -z -v 192.168.0.18 7100 2>&1 | head -1

echo "   Port 7101 (RTSP):"
nc -z -v 192.168.0.18 7101 2>&1 | head -1

echo ""
echo "5. Live monitoring (press Ctrl+C to stop)..."
echo "   Restart the AirPlay service now and watch for logs..."
echo ""

# Monitor live logs
adb logcat | grep -E "(AirPlay|HTTP|RTSP|Server|Service|Error|Exception|Failed|Started|Port|✅|❌|🚀|🎉)" --line-buffered | while read line; do
    timestamp=$(date '+%H:%M:%S')
    echo "[$timestamp] $line"
done

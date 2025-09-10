#!/bin/bash

# Test RTSP Server Script
# This script helps test if the AirPlay Monitor RTSP server is running

echo "AirPlay Monitor RTSP Server Test"
echo "================================="

# Get the Android device IP from user
read -p "Enter your Android device's IP address (shown in the app): " ANDROID_IP

if [ -z "$ANDROID_IP" ]; then
    echo "Error: Please provide the Android device IP address"
    exit 1
fi

RTSP_PORT=7000
RTSP_URL="rtsp://$ANDROID_IP:$RTSP_PORT"

echo ""
echo "Testing RTSP server at: $RTSP_URL"
echo ""

# Test 1: Check if port is open
echo "1. Testing if port $RTSP_PORT is open..."
if command -v nc >/dev/null 2>&1; then
    if nc -z -w5 $ANDROID_IP $RTSP_PORT; then
        echo "✅ Port $RTSP_PORT is open on $ANDROID_IP"
    else
        echo "❌ Port $RTSP_PORT is not accessible on $ANDROID_IP"
        echo "   Make sure the AirPlay service is running on your Android device"
        exit 1
    fi
else
    echo "⚠️  netcat (nc) not available, skipping port check"
fi

# Test 2: Send RTSP OPTIONS request
echo ""
echo "2. Sending RTSP OPTIONS request..."
if command -v curl >/dev/null 2>&1; then
    response=$(curl -s -m 10 --rtsp-request OPTIONS "$RTSP_URL" 2>&1)
    if [ $? -eq 0 ]; then
        echo "✅ RTSP server responded to OPTIONS request"
        echo "Response: $response"
    else
        echo "❌ RTSP server did not respond properly"
        echo "Error: $response"
    fi
else
    echo "⚠️  curl not available, skipping RTSP test"
fi

# Test 3: Try with VLC (if available)
echo ""
echo "3. Testing with VLC (if available)..."
if command -v vlc >/dev/null 2>&1; then
    echo "Opening VLC to test RTSP stream..."
    echo "VLC should open and attempt to connect to: $RTSP_URL"
    vlc "$RTSP_URL" &
    echo "✅ VLC launched - check if it connects successfully"
else
    echo "⚠️  VLC not available"
    echo "   You can manually test by opening VLC and connecting to: $RTSP_URL"
fi

echo ""
echo "Test Summary:"
echo "============="
echo "RTSP URL: $RTSP_URL"
echo ""
echo "If the tests show the server is running but your Mac doesn't see the device:"
echo "1. Both devices must be on the same WiFi network"
echo "2. Network discovery (mDNS/Bonjour) might need improvement"
echo "3. Try restarting the AirPlay service in the Android app"
echo "4. Check firewall settings on your Mac"
echo ""
echo "For manual testing, you can also try:"
echo "- Open VLC on your Mac"
echo "- Go to File > Open Network"
echo "- Enter: $RTSP_URL"
echo ""

#!/bin/bash

echo "🔍 Quick AirPlay Service Test"
echo "============================"
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Testing device: $ANDROID_IP"
echo ""

echo "🔌 Testing ports..."
if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
    echo "✅ HTTP port 7100: OPEN"
    
    echo ""
    echo "🌐 Testing HTTP response..."
    if command -v curl >/dev/null 2>&1; then
        echo "GET /server-info:"
        curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" 2>/dev/null | head -20
        echo ""
        echo "GET / (root):"
        curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/" 2>/dev/null | head -10
    fi
    
else
    echo "❌ HTTP port 7100: CLOSED"
    echo ""
    echo "🔧 Service is not running. Please:"
    echo "1. Open AirPlay Monitor app"
    echo "2. Tap 'Start AirPlay Service'"
    echo "3. Look for 'Service Running' notification"
    echo "4. Try this test again"
fi

if nc -z -w 3 "$ANDROID_IP" 7101 2>/dev/null; then
    echo "✅ RTSP port 7101: OPEN"
else
    echo "❌ RTSP port 7101: CLOSED"
fi

echo ""
echo "🔍 mDNS scan (10 seconds)..."
if command -v dns-sd >/dev/null 2>&1; then
    timeout 10 dns-sd -B _airplay._tcp local. 2>/dev/null | grep -v "Browsing" | head -10
else
    echo "dns-sd not available"
fi

echo ""
echo "Test complete."

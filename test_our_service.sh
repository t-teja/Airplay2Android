#!/bin/bash

echo "🔍 Test Our AirPlay Service"
echo "=========================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Testing our service on: $ANDROID_IP"
echo ""

echo "🔌 1. Testing HTTP service..."
if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
    echo "✅ HTTP port 7100: OPEN"
    
    echo ""
    echo "📄 Testing /server-info response:"
    curl -s "http://$ANDROID_IP:7100/server-info" | head -20
    
    echo ""
    echo "📄 Testing root / response:"
    curl -s "http://$ANDROID_IP:7100/" | head -10
    
else
    echo "❌ HTTP port 7100: CLOSED"
    echo "Please start AirPlay Monitor app and tap 'Start AirPlay Service'"
    exit 1
fi

echo ""
echo "🔌 2. Testing RTSP service..."
if nc -z -w 3 "$ANDROID_IP" 7101 2>/dev/null; then
    echo "✅ RTSP port 7101: OPEN"
else
    echo "❌ RTSP port 7101: CLOSED"
fi

echo ""
echo "🔍 3. Testing mDNS discovery..."
echo "Scanning for our service (15 seconds)..."

if command -v dns-sd >/dev/null 2>&1; then
    echo ""
    echo "Looking for 'Android-AirPlay'..."
    timeout 15 dns-sd -B _airplay._tcp local. 2>/dev/null | grep -i "android\|airplay\|monitor" || echo "❌ Our service not found in mDNS"
    
    echo ""
    echo "Looking for ANY AirPlay services..."
    timeout 10 dns-sd -B _airplay._tcp local. 2>/dev/null | head -10
    
else
    echo "dns-sd not available"
fi

echo ""
echo "🔍 4. Manual service lookup..."
if command -v dig >/dev/null 2>&1; then
    echo "Querying _airplay._tcp.local directly..."
    dig @224.0.0.251 -p 5353 "_airplay._tcp.local" PTR +short
else
    echo "dig not available"
fi

echo ""
echo "📊 Test Results Summary"
echo "======================"
echo ""
if nc -z -w 2 "$ANDROID_IP" 7100 2>/dev/null; then
    echo "✅ HTTP service is running"
    echo "✅ Server responds to requests"
    echo "❓ mDNS discovery status unclear"
    echo ""
    echo "🔧 If Mac can't see the device:"
    echo "1. Check location permissions in app"
    echo "2. Restart both Android and Mac"
    echo "3. Try connecting manually: http://$ANDROID_IP:7100"
    echo "4. Check Mac's AirPlay Receiver is OFF"
else
    echo "❌ HTTP service not running"
    echo "Please start the AirPlay Monitor app"
fi

echo ""
echo "💡 Next steps:"
echo "1. Make sure location permission is granted"
echo "2. Check if 'Android-AirPlay' appears in Mac's display settings"
echo "3. Try the working app analysis: ./find_working_app_port.sh"

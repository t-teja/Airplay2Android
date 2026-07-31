#!/bin/bash

echo "🔍 AirPlay Discovery Debug Script"
echo "================================="
echo ""

# Get Android device IP from user
read -p "Enter your Android device's IP address: " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  echo "❌ Error: Please provide the Android device IP address"
  exit 1
fi

echo "📱 Testing Android device: $ANDROID_IP"
echo ""

# Test basic connectivity
echo "1. 🌐 Testing basic connectivity..."
if ping -c 3 "$ANDROID_IP" >/dev/null 2>&1; then
    echo "   ✅ Device is reachable"
else
    echo "   ❌ Device is NOT reachable - check network connection"
    exit 1
fi

# Test if ports are open
echo ""
echo "2. 🔌 Testing port accessibility..."
echo "   Testing HTTP port 7100:"
if nc -z -v "$ANDROID_IP" 7100 2>&1 | grep -q "succeeded"; then
    echo "   ✅ Port 7100 is open"
else
    echo "   ❌ Port 7100 is closed or filtered"
fi

echo "   Testing RTSP port 7101:"
if nc -z -v "$ANDROID_IP" 7101 2>&1 | grep -q "succeeded"; then
    echo "   ✅ Port 7101 is open"
else
    echo "   ❌ Port 7101 is closed or filtered"
fi

# Test HTTP server response
echo ""
echo "3. 🌐 Testing HTTP server response..."
HTTP_RESPONSE=$(timeout 5 curl -s -w "%{http_code}" "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
if [ "$HTTP_RESPONSE" = "200" ]; then
    echo "   ✅ HTTP server is responding"
    echo "   📄 Getting server-info..."
    curl -s "http://$ANDROID_IP:7100/server-info" | head -10
else
    echo "   ❌ HTTP server not responding (got: $HTTP_RESPONSE)"
fi

# Comprehensive mDNS discovery
echo ""
echo "4. 🔍 Comprehensive mDNS discovery..."

echo "   Scanning for ALL _airplay._tcp services (15 seconds)..."
timeout 15s dns-sd -B _airplay._tcp local. 2>/dev/null | grep -v "Browsing" | head -20

echo ""
echo "   Scanning for ALL _raop._tcp services (10 seconds)..."
timeout 10s dns-sd -B _raop._tcp local. 2>/dev/null | grep -v "Browsing" | head -20

echo ""
echo "   Looking specifically for 'AirPlay Monitor'..."
timeout 8s dns-sd -L "AirPlay Monitor" _airplay._tcp local. 2>/dev/null || echo "   ⚠️ 'AirPlay Monitor' not found"

# Network scan
echo ""
echo "5. 🔍 Network scan of device..."
nmap -p 7100,7101 "$ANDROID_IP" 2>/dev/null | grep -E "(7100|7101|open|closed|filtered)"

echo ""
echo "6. 📋 Summary and next steps:"
echo "   - If ports are closed: Check if AirPlay service is running on Android"
echo "   - If HTTP server not responding: Restart the app"
echo "   - If mDNS not working: Check firewall settings on Mac"
echo "   - Both devices must be on the same WiFi network"
echo ""
echo "🔧 Manual check: System Settings > Displays > Add Display"
echo "   Look for 'AirPlay Monitor' in the list"

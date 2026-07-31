#!/bin/bash

echo "🔍 AirPlay Connection Comprehensive Test"
echo "========================================"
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

# Test if ports are open with detailed output
echo ""
echo "2. 🔌 Testing port accessibility (detailed)..."
echo "   Testing HTTP port 7100:"
if timeout 5 nc -z -v "$ANDROID_IP" 7100 2>&1; then
    echo "   ✅ Port 7100 is open"
    HTTP_PORT_OPEN=true
else
    echo "   ❌ Port 7100 is closed or filtered"
    HTTP_PORT_OPEN=false
fi

echo "   Testing RTSP port 7101:"
if timeout 5 nc -z -v "$ANDROID_IP" 7101 2>&1; then
    echo "   ✅ Port 7101 is open"
    RTSP_PORT_OPEN=true
else
    echo "   ❌ Port 7101 is closed or filtered"
    RTSP_PORT_OPEN=false
fi

# Test HTTP server response with more details
echo ""
echo "3. 🌐 Testing HTTP server response..."
if [ "$HTTP_PORT_OPEN" = true ]; then
    echo "   Attempting to connect to HTTP server..."
    HTTP_RESPONSE=$(timeout 10 curl -s -w "%{http_code}" "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
    HTTP_CODE="${HTTP_RESPONSE: -3}"
    
    if [ "$HTTP_CODE" = "200" ]; then
        echo "   ✅ HTTP server is responding (200 OK)"
        echo "   📄 Server-info response:"
        timeout 5 curl -s "http://$ANDROID_IP:7100/server-info" 2>/dev/null | head -10
    else
        echo "   ❌ HTTP server not responding properly (got: $HTTP_CODE)"
        echo "   🔍 Trying to connect with verbose output:"
        timeout 5 curl -v "http://$ANDROID_IP:7100/server-info" 2>&1 | head -10
    fi
else
    echo "   ⏭️ Skipping HTTP test - port is closed"
fi

# Test RTSP server response
echo ""
echo "4. 📺 Testing RTSP server response..."
if [ "$RTSP_PORT_OPEN" = true ]; then
    echo "   Sending RTSP OPTIONS request..."
    (echo "OPTIONS * RTSP/1.0"; echo "CSeq: 1"; echo "") | timeout 5 nc "$ANDROID_IP" 7101 2>/dev/null | head -5
else
    echo "   ⏭️ Skipping RTSP test - port is closed"
fi

# Network scan with nmap if available
echo ""
echo "5. 🔍 Network scan of device..."
if command -v nmap >/dev/null 2>&1; then
    nmap -p 7100,7101 "$ANDROID_IP" 2>/dev/null | grep -E "(7100|7101|open|closed|filtered)"
else
    echo "   ⚠️ nmap not available, skipping detailed port scan"
fi

# Check for any AirPlay services on the network
echo ""
echo "6. 🔍 Scanning for AirPlay services on network..."
if command -v dns-sd >/dev/null 2>&1; then
    echo "   Scanning for _airplay._tcp services (10 seconds)..."
    timeout 10s dns-sd -B _airplay._tcp local. 2>/dev/null | grep -v "Browsing" | head -10
    
    echo ""
    echo "   Looking specifically for 'AirPlay Monitor'..."
    timeout 8s dns-sd -L "AirPlay Monitor" _airplay._tcp local. 2>/dev/null || echo "   ⚠️ 'AirPlay Monitor' not found"
else
    echo "   ⚠️ dns-sd not available, skipping mDNS discovery"
fi

# Summary and recommendations
echo ""
echo "7. 📋 Diagnosis and Recommendations:"
echo ""

if [ "$HTTP_PORT_OPEN" = false ] && [ "$RTSP_PORT_OPEN" = false ]; then
    echo "❌ ISSUE: Both ports are closed"
    echo "🔧 SOLUTION:"
    echo "   1. Make sure the AirPlay Monitor app is running on Android"
    echo "   2. Tap 'Start AirPlay Service' in the app"
    echo "   3. Check that the app has all required permissions"
    echo "   4. Look for a notification showing 'AirPlay Service Running'"
    echo "   5. If still not working, restart the app completely"
elif [ "$HTTP_PORT_OPEN" = true ] && [ "$RTSP_PORT_OPEN" = false ]; then
    echo "⚠️ PARTIAL: HTTP server running but RTSP server not responding"
    echo "🔧 SOLUTION:"
    echo "   1. Restart the AirPlay service in the app"
    echo "   2. Check app logs for RTSP server errors"
elif [ "$HTTP_PORT_OPEN" = false ] && [ "$RTSP_PORT_OPEN" = true ]; then
    echo "⚠️ PARTIAL: RTSP server running but HTTP server not responding"
    echo "🔧 SOLUTION:"
    echo "   1. Restart the AirPlay service in the app"
    echo "   2. Check app logs for HTTP server errors"
else
    echo "✅ GOOD: Both servers appear to be running"
    echo "🔧 NEXT STEPS:"
    echo "   1. Try connecting from Mac: System Settings > Displays > Add Display"
    echo "   2. Look for 'AirPlay Monitor' in the list"
    echo "   3. If not visible, check Mac firewall settings"
fi

echo ""
echo "📱 Manual Steps on Android Device:"
echo "   1. Open 'AirPlay Monitor' app"
echo "   2. Grant all permissions if prompted"
echo "   3. Tap 'Start AirPlay Service'"
echo "   4. Verify notification shows 'AirPlay Service Running'"
echo "   5. Check app shows your IP: $ANDROID_IP"
echo ""
echo "🖥️ Manual Steps on Mac:"
echo "   1. Go to System Settings > Displays"
echo "   2. Click 'Add Display' (+ button)"
echo "   3. Look for 'AirPlay Monitor' in the list"
echo "   4. If not found, try disabling Mac firewall temporarily"

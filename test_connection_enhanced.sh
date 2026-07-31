#!/bin/bash

echo "🔍 Enhanced AirPlay Connection Test"
echo "=================================="
echo ""

# Get Android device IP from user
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Testing Android device: $ANDROID_IP"
echo ""

# Function to test port with better timeout handling
test_port() {
    local ip=$1
    local port=$2
    local name=$3
    
    echo "   Testing $name port $port:"
    
    # Use nc with timeout if available, otherwise use telnet
    if command -v nc >/dev/null 2>&1; then
        if nc -z -w 3 "$ip" "$port" 2>/dev/null; then
            echo "   ✅ Port $port is open"
            return 0
        else
            echo "   ❌ Port $port is closed or filtered"
            return 1
        fi
    else
        # Fallback to telnet
        if echo "quit" | telnet "$ip" "$port" 2>/dev/null | grep -q "Connected"; then
            echo "   ✅ Port $port is open"
            return 0
        else
            echo "   ❌ Port $port is closed or filtered"
            return 1
        fi
    fi
}

# Test basic connectivity
echo "1. 🌐 Testing basic connectivity..."
if ping -c 3 "$ANDROID_IP" >/dev/null 2>&1; then
    echo "   ✅ Device is reachable"
else
    echo "   ❌ Device is NOT reachable - check network connection"
    exit 1
fi

# Test ports
echo ""
echo "2. 🔌 Testing port accessibility..."
HTTP_PORT_OPEN=false
RTSP_PORT_OPEN=false

if test_port "$ANDROID_IP" 7100 "HTTP"; then
    HTTP_PORT_OPEN=true
fi

if test_port "$ANDROID_IP" 7101 "RTSP"; then
    RTSP_PORT_OPEN=true
fi

# Test HTTP server response
echo ""
echo "3. 🌐 Testing HTTP server response..."
if [ "$HTTP_PORT_OPEN" = true ]; then
    echo "   Attempting to connect to HTTP server..."
    if command -v curl >/dev/null 2>&1; then
        HTTP_RESPONSE=$(curl -s -w "%{http_code}" --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
        HTTP_CODE="${HTTP_RESPONSE: -3}"
        
        if [ "$HTTP_CODE" = "200" ]; then
            echo "   ✅ HTTP server is responding (200 OK)"
            echo "   📄 Server-info response:"
            curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" 2>/dev/null | head -5
        else
            echo "   ⚠️ HTTP server responding but not with expected content (got: $HTTP_CODE)"
        fi
    else
        echo "   ⚠️ curl not available, skipping HTTP response test"
    fi
else
    echo "   ⏭️ Skipping HTTP test - port is closed"
fi

# Test RTSP server response
echo ""
echo "4. 📺 Testing RTSP server response..."
if [ "$RTSP_PORT_OPEN" = true ]; then
    echo "   Sending RTSP OPTIONS request..."
    if command -v nc >/dev/null 2>&1; then
        (echo "OPTIONS * RTSP/1.0"; echo "CSeq: 1"; echo "") | nc -w 3 "$ANDROID_IP" 7101 2>/dev/null | head -3
    else
        echo "   ⚠️ nc not available, skipping RTSP test"
    fi
else
    echo "   ⏭️ Skipping RTSP test - port is closed"
fi

# Check for AirPlay services on the network
echo ""
echo "5. 🔍 Scanning for AirPlay services..."
if command -v dns-sd >/dev/null 2>&1; then
    echo "   Scanning for _airplay._tcp services (8 seconds)..."
    dns-sd -B _airplay._tcp local. &
    DNS_PID=$!
    sleep 8
    kill $DNS_PID 2>/dev/null
    
    echo ""
    echo "   Looking specifically for 'AirPlay Monitor'..."
    dns-sd -L "AirPlay Monitor" _airplay._tcp local. &
    DNS_PID=$!
    sleep 5
    kill $DNS_PID 2>/dev/null
else
    echo "   ⚠️ dns-sd not available, skipping mDNS discovery"
fi

# Summary and recommendations
echo ""
echo "6. 📋 Diagnosis and Next Steps:"
echo ""

if [ "$HTTP_PORT_OPEN" = false ] && [ "$RTSP_PORT_OPEN" = false ]; then
    echo "❌ ISSUE: Both ports are closed - AirPlay service is not running"
    echo ""
    echo "🔧 IMMEDIATE ACTIONS:"
    echo "   1. Open the 'AirPlay Monitor' app on your Android device"
    echo "   2. Tap 'Start AirPlay Service' button"
    echo "   3. Check for a notification showing 'AirPlay Service Running'"
    echo "   4. If you see any error messages, restart the app completely"
    echo ""
    echo "🔍 TROUBLESHOOTING:"
    echo "   • Make sure both devices are on the same WiFi network"
    echo "   • Check that the app has all required permissions"
    echo "   • Try restarting the Android device if the issue persists"
    echo "   • Look for any firewall or security software blocking the ports"
    
elif [ "$HTTP_PORT_OPEN" = true ] && [ "$RTSP_PORT_OPEN" = false ]; then
    echo "⚠️ PARTIAL: HTTP server running but RTSP server not responding"
    echo ""
    echo "🔧 SOLUTION:"
    echo "   1. Restart the AirPlay service in the app"
    echo "   2. Check app logs for RTSP server errors"
    
elif [ "$HTTP_PORT_OPEN" = false ] && [ "$RTSP_PORT_OPEN" = true ]; then
    echo "⚠️ PARTIAL: RTSP server running but HTTP server not responding"
    echo ""
    echo "🔧 SOLUTION:"
    echo "   1. Restart the AirPlay service in the app"
    echo "   2. Check app logs for HTTP server errors"
    
else
    echo "✅ EXCELLENT: Both servers are running!"
    echo ""
    echo "🔧 NEXT STEPS:"
    echo "   1. On your Mac: System Settings > Displays > Add Display"
    echo "   2. Look for 'AirPlay Monitor' in the list"
    echo "   3. If not visible, wait 30 seconds and try again"
    echo "   4. If still not visible, check Mac firewall settings"
fi

echo ""
echo "📱 Quick Android Steps:"
echo "   • Open 'AirPlay Monitor' app"
echo "   • Tap 'Start AirPlay Service'"
echo "   • Verify notification appears"
echo "   • IP should show: $ANDROID_IP"
echo ""
echo "🖥️ Quick Mac Steps:"
echo "   • System Settings > Displays"
echo "   • Click 'Add Display' (+ button)"
echo "   • Select 'AirPlay Monitor'"

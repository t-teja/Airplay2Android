#!/bin/bash

echo "🔧 OnePlus/OPLUS AirPlay Compatibility Test"
echo "=========================================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Testing OnePlus device: $ANDROID_IP"
echo ""

echo "1. 🔍 Testing Basic Connectivity"
echo "==============================="
if ping -c 1 -W 3 "$ANDROID_IP" > /dev/null 2>&1; then
    echo "   ✅ Device is reachable"
else
    echo "   ❌ Device is not reachable"
    echo "   💡 Check WiFi connection and IP address"
    exit 1
fi

echo ""
echo "2. 🔌 Testing AirPlay Ports"
echo "=========================="

# Test HTTP port
if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
    echo "   ✅ HTTP port 7100: OPEN"
    HTTP_OPEN=true
else
    echo "   ❌ HTTP port 7100: CLOSED"
    HTTP_OPEN=false
fi

# Test RTSP port
if nc -z -w 3 "$ANDROID_IP" 7101 2>/dev/null; then
    echo "   ✅ RTSP port 7101: OPEN"
    RTSP_OPEN=true
else
    echo "   ❌ RTSP port 7101: CLOSED"
    RTSP_OPEN=false
fi

if [ "$HTTP_OPEN" = false ] || [ "$RTSP_OPEN" = false ]; then
    echo ""
    echo "❌ CRITICAL: AirPlay ports are not accessible"
    echo ""
    echo "🔧 OnePlus-Specific Troubleshooting:"
    echo "===================================="
    echo "1. Open Settings > Apps > AirPlay Monitor > Permissions"
    echo "2. Grant ALL permissions (especially Location, Phone, Camera, Microphone)"
    echo "3. Go to Settings > Battery > Battery Optimization"
    echo "4. Find 'AirPlay Monitor' and set to 'Don't optimize'"
    echo "5. Go to Settings > Apps > AirPlay Monitor > Mobile data & Wi-Fi"
    echo "6. Enable 'Mobile data' and 'Wi-Fi' access"
    echo "7. Check Settings > Privacy > Permission manager > Location"
    echo "8. Ensure AirPlay Monitor has 'Allow all the time' location access"
    echo ""
    echo "📱 OnePlus Game Space / Performance Mode:"
    echo "========================================"
    echo "1. Open Game Space app (if installed)"
    echo "2. Add 'AirPlay Monitor' to game list"
    echo "3. Set performance mode to 'Pro Gamer' or 'High Performance'"
    echo ""
    echo "🛡️ OnePlus Security Settings:"
    echo "============================"
    echo "1. Settings > Privacy > App lock > Disable for AirPlay Monitor"
    echo "2. Settings > Security > SIM card lock > Disable if enabled"
    echo "3. Settings > Apps > Default apps > Device admin apps > Check AirPlay Monitor"
    echo ""
    exit 1
fi

echo ""
echo "3. 🌐 Testing HTTP Server Response"
echo "================================="

if command -v curl >/dev/null 2>&1; then
    HTTP_RESPONSE=$(curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
    if echo "$HTTP_RESPONSE" | grep -q "deviceid"; then
        echo "   ✅ HTTP server responding correctly"
        
        # Check authentication settings
        if echo "$HTTP_RESPONSE" | grep -q "<true/>"; then
            echo "   ✅ Authentication enabled (pw=true)"
        else
            echo "   ⚠️ Authentication disabled (pw=false)"
        fi
        
        # Check for public key
        if echo "$HTTP_RESPONSE" | grep -q "pk"; then
            echo "   ✅ Public key present for pairing"
        else
            echo "   ⚠️ Public key missing"
        fi
        
    else
        echo "   ❌ HTTP server not responding correctly"
        echo "   📄 Response: $HTTP_RESPONSE"
    fi
else
    echo "   ⚠️ curl not available, skipping HTTP test"
fi

echo ""
echo "4. 🔍 Testing mDNS Discovery"
echo "=========================="

if command -v dns-sd >/dev/null 2>&1; then
    echo "   Scanning for AirPlay services (5 seconds)..."
    
    # Run dns-sd in background and capture output
    timeout 5 dns-sd -B _airplay._tcp local. 2>/dev/null | grep -i "airplay monitor" > /tmp/mdns_result.txt &
    MDNS_PID=$!
    
    sleep 5
    kill $MDNS_PID 2>/dev/null
    
    if [ -s /tmp/mdns_result.txt ]; then
        echo "   ✅ AirPlay Monitor found in mDNS discovery"
        cat /tmp/mdns_result.txt | head -3
    else
        echo "   ❌ AirPlay Monitor not found in mDNS"
        echo "   💡 This might be due to OnePlus network restrictions"
    fi
    
    rm -f /tmp/mdns_result.txt
else
    echo "   ⚠️ dns-sd not available"
fi

echo ""
echo "5. 🎯 OnePlus-Specific Network Test"
echo "=================================="

# Test if OnePlus is blocking multicast
echo "   Testing multicast connectivity..."
if ping -c 1 -W 2 224.0.0.251 > /dev/null 2>&1; then
    echo "   ✅ Multicast (mDNS) traffic allowed"
else
    echo "   ❌ Multicast traffic blocked"
    echo "   💡 OnePlus may be blocking mDNS discovery"
fi

# Test different ports to see if there's port blocking
echo "   Testing port accessibility pattern..."
BLOCKED_PORTS=0
for port in 7102 7103 7104; do
    if ! nc -z -w 1 "$ANDROID_IP" $port 2>/dev/null; then
        BLOCKED_PORTS=$((BLOCKED_PORTS + 1))
    fi
done

if [ $BLOCKED_PORTS -eq 3 ]; then
    echo "   ✅ Port blocking appears normal (unused ports blocked)"
else
    echo "   ⚠️ Unusual port accessibility pattern detected"
fi

echo ""
echo "6. 📊 Final Assessment"
echo "===================="

if [ "$HTTP_OPEN" = true ] && [ "$RTSP_OPEN" = true ]; then
    echo "✅ GOOD: AirPlay service is running and accessible"
    echo ""
    echo "🎯 Ready for Mac Connection Test:"
    echo "================================"
    echo "1. On your Mac: System Settings > Displays"
    echo "2. Click 'Add Display' (+ button)"
    echo "3. Look for 'AirPlay Monitor' in the list"
    echo "4. Select it to connect"
    echo ""
    echo "If connection still fails:"
    echo "• Check Mac firewall settings"
    echo "• Disable Mac's built-in AirPlay Receiver"
    echo "• Try from a different Mac/device"
    echo "• Restart both devices"
    
else
    echo "❌ ISSUE: AirPlay service not accessible"
    echo ""
    echo "🔧 Next Steps:"
    echo "============="
    echo "1. Follow the OnePlus-specific troubleshooting steps above"
    echo "2. Restart the AirPlay Monitor app completely"
    echo "3. Restart your OnePlus device"
    echo "4. Re-run this test script"
fi

echo ""
echo "📋 Test Complete"
echo "==============="

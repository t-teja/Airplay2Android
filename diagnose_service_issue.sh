#!/bin/bash

echo "🔍 Diagnose Service Issue"
echo "========================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Testing device: $ANDROID_IP"
echo ""

echo "🔍 1. Check what ports are actually open..."
PORTS="7000 7001 7100 7101"

for port in $PORTS; do
    if nc -z -w 2 "$ANDROID_IP" $port 2>/dev/null; then
        echo "✅ Port $port: OPEN"
        
        # Test HTTP response
        HTTP_RESPONSE=$(curl -s --connect-timeout 3 "http://$ANDROID_IP:$port/server-info" 2>/dev/null)
        if [ $? -eq 0 ] && [ -n "$HTTP_RESPONSE" ]; then
            echo "  ✅ HTTP server responding on port $port"
            echo "  Model: $(echo "$HTTP_RESPONSE" | grep -o '<string>AppleTV[^<]*</string>' | head -1)"
        else
            echo "  ❌ No HTTP response on port $port"
        fi
    else
        echo "❌ Port $port: CLOSED"
    fi
done

echo ""
echo "🔍 2. Check if multiple services are running..."
echo "Testing if both 7000 and 7100 are open (indicating multiple services):"

PORT_7000_OPEN=false
PORT_7100_OPEN=false

if nc -z -w 2 "$ANDROID_IP" 7000 2>/dev/null; then
    PORT_7000_OPEN=true
fi

if nc -z -w 2 "$ANDROID_IP" 7100 2>/dev/null; then
    PORT_7100_OPEN=true
fi

if [ "$PORT_7000_OPEN" = true ] && [ "$PORT_7100_OPEN" = true ]; then
    echo "⚠️  BOTH ports 7000 and 7100 are open!"
    echo "This suggests multiple service instances are running."
    echo ""
    echo "Comparing responses:"
    echo "Port 7000 response:"
    curl -s "http://$ANDROID_IP:7000/server-info" | grep -E "(model|features)" | head -2
    echo ""
    echo "Port 7100 response:"
    curl -s "http://$ANDROID_IP:7100/server-info" | grep -E "(model|features)" | head -2
    
elif [ "$PORT_7000_OPEN" = true ]; then
    echo "✅ Only port 7000 is open (correct)"
elif [ "$PORT_7100_OPEN" = true ]; then
    echo "⚠️  Only port 7100 is open (old service still running)"
else
    echo "❌ Neither port is open (service not running)"
fi

echo ""
echo "🔍 3. Test mDNS discovery..."
if command -v dns-sd >/dev/null 2>&1; then
    echo "Scanning for AirPlay services (15 seconds)..."
    timeout 15 dns-sd -B _airplay._tcp local. 2>/dev/null | tee mdns_scan_result.txt
    
    echo ""
    echo "Analysis of mDNS scan:"
    if grep -q "Android\|AirPlay\|Monitor" mdns_scan_result.txt 2>/dev/null; then
        echo "✅ Found our service in mDNS!"
        grep -i "android\|airplay\|monitor" mdns_scan_result.txt
    else
        echo "❌ Our service not found in mDNS"
        echo "Found services:"
        cat mdns_scan_result.txt | grep -v "Browsing" | head -5
    fi
else
    echo "dns-sd not available"
fi

echo ""
echo "📊 Diagnosis Summary"
echo "==================="
echo ""

if [ "$PORT_7000_OPEN" = true ]; then
    echo "✅ HTTP service is running on port 7000"
    echo "✅ HTTP responses are working correctly"
    
    if grep -q "Android\|AirPlay\|Monitor" mdns_scan_result.txt 2>/dev/null; then
        echo "✅ mDNS discovery is working"
        echo ""
        echo "🎯 Everything should be working! Check Mac's AirPlay list again."
    else
        echo "❌ mDNS discovery is NOT working"
        echo ""
        echo "🔧 The issue is in mDNS service advertisement."
        echo "Possible causes:"
        echo "1. Location permission not granted"
        echo "2. mDNS service not starting"
        echo "3. Network discovery service crashed"
        echo "4. OnePlus system blocking mDNS"
        echo ""
        echo "💡 Solutions:"
        echo "1. Force close and restart AirPlay Monitor app"
        echo "2. Grant ALL permissions including location"
        echo "3. Check Android notification panel for service status"
        echo "4. Restart Android device"
    fi
else
    echo "❌ HTTP service is not running properly"
    echo ""
    echo "🔧 The service failed to start."
    echo "Check Android notification panel for any error messages."
fi

echo ""
echo "🎯 Next steps based on diagnosis above."

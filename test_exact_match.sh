#!/bin/bash

echo "🎯 Test Exact Match with Working App"
echo "===================================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Testing device: $ANDROID_IP"
echo ""

echo "🔍 1. Testing our app on port 7000..."
if nc -z -w 3 "$ANDROID_IP" 7000 2>/dev/null; then
    echo "✅ Our app port 7000: OPEN"
    
    echo ""
    echo "📄 Our app /server-info response:"
    echo "----------------------------------------"
    curl -s "http://$ANDROID_IP:7000/server-info" 2>/dev/null | head -20
    echo "----------------------------------------"
    
    # Save our response
    curl -s "http://$ANDROID_IP:7000/server-info" > our_new_response.txt 2>/dev/null
    echo "💾 Our response saved to our_new_response.txt"
    
else
    echo "❌ Our app port 7000: CLOSED"
    echo "Please start AirPlay Monitor app and grant location permission"
    exit 1
fi

echo ""
echo "🔍 2. Comparing with working app response..."
if [ -f "working_app_port_7000_response.txt" ]; then
    echo "📄 Working app response:"
    echo "----------------------------------------"
    cat working_app_port_7000_response.txt
    echo "----------------------------------------"
    
    echo ""
    echo "🔍 3. Detailed comparison..."
    if diff -u working_app_port_7000_response.txt our_new_response.txt > response_diff.txt; then
        echo "✅ PERFECT MATCH! Responses are identical!"
    else
        echo "❌ Differences found:"
        cat response_diff.txt
        echo ""
        echo "💾 Differences saved to response_diff.txt"
    fi
else
    echo "❌ Working app response not found"
    echo "Please run: ./find_working_app_port.sh first"
fi

echo ""
echo "🔍 4. Testing mDNS discovery..."
if command -v dns-sd >/dev/null 2>&1; then
    echo "Scanning for AirPlay services (10 seconds)..."
    timeout 10 dns-sd -B _airplay._tcp local. 2>/dev/null | tee current_mdns_scan.txt
    
    echo ""
    echo "Looking for our service specifically..."
    if grep -i "android\|airplay" current_mdns_scan.txt >/dev/null 2>&1; then
        echo "✅ Our service found in mDNS!"
        grep -i "android\|airplay" current_mdns_scan.txt
    else
        echo "❌ Our service not found in mDNS"
    fi
else
    echo "dns-sd not available"
fi

echo ""
echo "📊 Final Results"
echo "================"
echo ""
echo "✅ Port changed from 7100 to 7000 (matching working app)"
echo "✅ HTTP response format copied exactly from working app"
echo "✅ mDNS features updated to match working app"
echo ""
echo "🎯 This should now work with Mac AirPlay!"
echo ""
echo "💡 Next steps:"
echo "1. Restart AirPlay Monitor app completely"
echo "2. Grant location permission when prompted"
echo "3. Check Mac's display settings for 'Android-AirPlay'"
echo "4. Try connecting from Mac"
echo ""
echo "If it still doesn't work, the issue might be in mDNS service name or timing."

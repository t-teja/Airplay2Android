#!/bin/bash

echo "🔍 Analyze Working AirPlay App vs Our Implementation"
echo "=================================================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Target device: $ANDROID_IP"
echo ""

echo "🔍 Step 1: Check what the working app advertises"
echo "=============================================="
echo ""
echo "Please start the OTHER working AirPlay app on your Android device"
echo "and then run this scan to see what it advertises..."
echo ""

read -p "Press Enter after starting the working app..."

echo ""
echo "Scanning for ALL AirPlay services on network..."

if command -v dns-sd >/dev/null 2>&1; then
    echo "Using dns-sd to scan (15 seconds)..."
    timeout 15 dns-sd -B _airplay._tcp local. 2>/dev/null | tee working_app_scan.txt
    echo ""
    echo "Detailed lookup of found services..."
    timeout 10 dns-sd -L "AirPlay" _airplay._tcp local. 2>/dev/null | tee working_app_details.txt
elif command -v avahi-browse >/dev/null 2>&1; then
    echo "Using avahi-browse to scan (10 seconds)..."
    timeout 10 avahi-browse -t _airplay._tcp 2>/dev/null | tee working_app_scan.txt
else
    echo "No mDNS tools available"
fi

echo ""
echo "🔍 Step 2: Test working app's HTTP responses"
echo "=========================================="

echo ""
echo "Now we'll test what HTTP responses the working app sends..."
echo ""

# Try to find the working app's port
for port in 7000 7100 8000 8080 49152 49153 49154; do
    echo "Testing port $port..."
    if nc -z -w 2 "$ANDROID_IP" $port 2>/dev/null; then
        echo "✅ Port $port is open"
        
        echo "Testing /server-info on port $port..."
        RESPONSE=$(curl -s --connect-timeout 3 "http://$ANDROID_IP:$port/server-info" 2>/dev/null)
        if [ $? -eq 0 ] && [ -n "$RESPONSE" ]; then
            echo "✅ Got response from port $port"
            echo "Response:"
            echo "$RESPONSE" | tee "working_app_response_$port.txt"
            echo ""
        fi
    fi
done

echo ""
echo "🔍 Step 3: Now test OUR app"
echo "========================="
echo ""
echo "Please close the working app and start OUR AirPlay Monitor app"
echo ""

read -p "Press Enter after starting OUR app..."

echo ""
echo "Testing our app's service..."

if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
    echo "✅ Our app port 7100 is open"
    
    echo "Testing our /server-info response..."
    OUR_RESPONSE=$(curl -s --connect-timeout 3 "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
    if [ $? -eq 0 ] && [ -n "$OUR_RESPONSE" ]; then
        echo "✅ Our app is responding"
        echo "Our response:"
        echo "$OUR_RESPONSE" | tee our_app_response.txt
        echo ""
    fi
    
    echo "Scanning for our mDNS advertisement..."
    if command -v dns-sd >/dev/null 2>&1; then
        timeout 10 dns-sd -B _airplay._tcp local. 2>/dev/null | tee our_app_scan.txt
    fi
    
else
    echo "❌ Our app port 7100 is closed - service not running"
fi

echo ""
echo "🔍 Step 4: Compare the differences"
echo "================================"
echo ""

if [ -f "working_app_response_7100.txt" ] && [ -f "our_app_response.txt" ]; then
    echo "COMPARISON OF HTTP RESPONSES:"
    echo "============================"
    echo ""
    echo "Working app response:"
    cat working_app_response_7100.txt
    echo ""
    echo "Our app response:"
    cat our_app_response.txt
    echo ""
    echo "DIFFERENCES:"
    diff working_app_response_7100.txt our_app_response.txt || echo "Files are different"
fi

echo ""
echo "🎯 ANALYSIS COMPLETE"
echo "==================="
echo ""
echo "Files created:"
echo "• working_app_scan.txt - mDNS scan of working app"
echo "• working_app_response_*.txt - HTTP responses from working app"
echo "• our_app_response.txt - Our app's HTTP response"
echo "• our_app_scan.txt - Our app's mDNS advertisement"
echo ""
echo "📋 Next steps:"
echo "1. Compare the HTTP responses to see exact differences"
echo "2. Check mDNS TXT records differences"
echo "3. Identify what makes the working app succeed"
echo ""
echo "💡 Key things to look for:"
echo "• Different feature flags or model numbers"
echo "• Missing or extra fields in server-info"
echo "• Different mDNS service names or TXT records"
echo "• Different port numbers or protocols"

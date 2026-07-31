#!/bin/bash

echo "🔍 Find Working App's Port and Protocol"
echo "======================================"
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Target device: $ANDROID_IP"
echo ""

echo "Please start the WORKING AirPlay app on your Android device now..."
read -p "Press Enter when the working app is running..."

echo ""
echo "🔍 Scanning for open ports on Android device..."

# Common AirPlay ports to check
PORTS="7000 7001 7100 7101 8000 8080 8888 49152 49153 49154 49155 5000 5001"

echo "Testing common AirPlay ports..."
for port in $PORTS; do
    if nc -z -w 2 "$ANDROID_IP" $port 2>/dev/null; then
        echo "✅ Port $port: OPEN"
        
        # Test if it responds to HTTP
        echo "  Testing HTTP on port $port..."
        HTTP_RESPONSE=$(curl -s --connect-timeout 3 "http://$ANDROID_IP:$port/server-info" 2>/dev/null)
        if [ $? -eq 0 ] && [ -n "$HTTP_RESPONSE" ]; then
            echo "  ✅ HTTP server responding on port $port"
            echo "  Response preview:"
            echo "$HTTP_RESPONSE" | head -10 | sed 's/^/    /'
            echo ""
            
            # Save full response
            echo "$HTTP_RESPONSE" > "working_app_port_${port}_response.txt"
            echo "  💾 Full response saved to working_app_port_${port}_response.txt"
            
        else
            echo "  ❌ No HTTP response on port $port"
        fi
        echo ""
    fi
done

echo ""
echo "🔍 Full port scan (this may take a moment)..."
if command -v nmap >/dev/null 2>&1; then
    echo "Using nmap to scan ports 1-65535..."
    nmap -p- --open -T4 "$ANDROID_IP" 2>/dev/null | grep "^[0-9]" | head -20
else
    echo "nmap not available, skipping full scan"
fi

echo ""
echo "🔍 mDNS discovery of working app..."
if command -v dns-sd >/dev/null 2>&1; then
    echo "Scanning for AirPlay services (15 seconds)..."
    timeout 15 dns-sd -B _airplay._tcp local. 2>/dev/null | tee working_app_mdns.txt
    
    echo ""
    echo "Looking for service details..."
    # Try to get details of any found services
    timeout 10 dns-sd -L "AirPlay" _airplay._tcp local. 2>/dev/null | tee working_app_details.txt
    
else
    echo "dns-sd not available"
fi

echo ""
echo "📊 Analysis Complete"
echo "==================="
echo ""
echo "Files created:"
echo "• working_app_port_*_response.txt - HTTP responses from working app"
echo "• working_app_mdns.txt - mDNS scan results"
echo "• working_app_details.txt - Service details"
echo ""
echo "🔍 Key findings:"
if ls working_app_port_*_response.txt 1> /dev/null 2>&1; then
    echo "✅ Found working app HTTP responses on these ports:"
    ls working_app_port_*_response.txt | sed 's/working_app_port_/  Port /' | sed 's/_response.txt//'
else
    echo "❌ No HTTP responses found - working app might use different protocol"
fi

echo ""
echo "💡 Next steps:"
echo "1. Compare the working app's responses with our app"
echo "2. Check if working app uses different port numbers"
echo "3. Analyze mDNS advertisement differences"

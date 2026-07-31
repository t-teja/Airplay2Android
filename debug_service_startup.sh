#!/bin/bash

echo "🔍 Debug Service Startup Issues"
echo "==============================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Testing device: $ANDROID_IP"
echo ""

echo "🔍 1. Testing all possible ports..."
PORTS="7000 7001 7100 7101 8000 8080"

for port in $PORTS; do
    if nc -z -w 2 "$ANDROID_IP" $port 2>/dev/null; then
        echo "✅ Port $port: OPEN"
        
        # Test HTTP response
        HTTP_RESPONSE=$(curl -s --connect-timeout 3 "http://$ANDROID_IP:$port/server-info" 2>/dev/null)
        if [ $? -eq 0 ] && [ -n "$HTTP_RESPONSE" ]; then
            echo "  ✅ HTTP server responding on port $port"
            echo "  Response preview:"
            echo "$HTTP_RESPONSE" | head -5 | sed 's/^/    /'
        else
            echo "  ❌ No HTTP response on port $port"
        fi
        echo ""
    else
        echo "❌ Port $port: CLOSED"
    fi
done

echo ""
echo "🔍 2. Testing service discovery..."
if command -v dns-sd >/dev/null 2>&1; then
    echo "Scanning for ANY AirPlay services (10 seconds)..."
    timeout 10 dns-sd -B _airplay._tcp local. 2>/dev/null | head -20
else
    echo "dns-sd not available"
fi

echo ""
echo "📊 Diagnosis"
echo "============"
echo ""

# Check if any ports are open
OPEN_PORTS=$(for port in $PORTS; do nc -z -w 1 "$ANDROID_IP" $port 2>/dev/null && echo $port; done)

if [ -z "$OPEN_PORTS" ]; then
    echo "❌ NO PORTS OPEN - Service is not starting at all"
    echo ""
    echo "🔧 Possible causes:"
    echo "1. App crashed during startup"
    echo "2. Service failed to bind to ports"
    echo "3. Location permission not granted"
    echo "4. OnePlus system restrictions blocking service"
    echo ""
    echo "💡 Solutions to try:"
    echo "1. Force close and restart AirPlay Monitor app"
    echo "2. Grant ALL permissions when prompted"
    echo "3. Check Android notification panel for service status"
    echo "4. Restart Android device"
    echo "5. Disable battery optimization for AirPlay Monitor"
else
    echo "✅ Found open ports: $OPEN_PORTS"
    echo "Service is running but might be on different port than expected"
fi

echo ""
echo "🎯 Next steps:"
echo "1. Check if AirPlay Monitor app shows 'Service Running' notification"
echo "2. If no notification, the service failed to start"
echo "3. Try restarting the app and granting all permissions"
echo "4. Compare with working app using: ./find_working_app_port.sh"

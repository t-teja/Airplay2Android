#!/bin/bash

echo "🔄 AirPlay Monitor Service Restart Helper"
echo "========================================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Target device: $ANDROID_IP"
echo ""

echo "📋 STEP-BY-STEP INSTRUCTIONS:"
echo "============================="
echo ""
echo "1. 📱 On your Android device:"
echo "   • Open the 'AirPlay Monitor' app"
echo "   • If the service is running, tap 'Stop AirPlay Service'"
echo "   • Wait 3 seconds"
echo "   • Tap 'Start AirPlay Service'"
echo "   • Look for notification: 'AirPlay Service Running'"
echo ""

read -p "Press Enter after restarting the service on Android..."

echo ""
echo "2. 🔍 Testing connection..."

# Test ports
for attempt in 1 2 3; do
    echo "   Attempt $attempt/3:"
    
    if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null && nc -z -w 3 "$ANDROID_IP" 7101 2>/dev/null; then
        echo "   ✅ SUCCESS: Both ports (7100, 7101) are open!"
        
        # Test HTTP response
        if command -v curl >/dev/null 2>&1; then
            echo "   🌐 Testing HTTP server..."
            if curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" | grep -q "deviceid"; then
                echo "   ✅ HTTP server responding correctly"
            else
                echo "   ⚠️ HTTP server not responding as expected"
            fi
        fi
        
        echo ""
        echo "🎉 SERVICE IS RUNNING!"
        echo ""
        echo "📋 Next Steps:"
        echo "============="
        echo "1. On your Mac: System Settings > Displays"
        echo "2. Click 'Add Display' (+ button)"
        echo "3. Select 'AirPlay Monitor' from the list"
        echo "4. Connection should establish automatically"
        echo ""
        exit 0
    else
        echo "   ❌ Ports still closed"
        if [ $attempt -lt 3 ]; then
            echo "   ⏳ Waiting 5 seconds before retry..."
            sleep 5
        fi
    fi
done

echo ""
echo "❌ SERVICE NOT RESPONDING"
echo ""
echo "🔧 Troubleshooting:"
echo "=================="
echo "1. Force close the AirPlay Monitor app completely"
echo "2. Restart the app"
echo "3. Grant all permissions when prompted"
echo "4. Try starting the service again"
echo ""
echo "If issues persist, run: ./diagnose_and_fix.sh"

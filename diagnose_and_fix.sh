#!/bin/bash

echo "🔧 AirPlay Monitor Comprehensive Diagnosis & Fix"
echo "==============================================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Target Android device: $ANDROID_IP"
echo ""

# Function to test ports
test_ports() {
    echo "🔌 Testing ports..."
    HTTP_OPEN=false
    RTSP_OPEN=false
    
    if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
        echo "   ✅ HTTP port 7100: OPEN"
        HTTP_OPEN=true
    else
        echo "   ❌ HTTP port 7100: CLOSED"
    fi
    
    if nc -z -w 3 "$ANDROID_IP" 7101 2>/dev/null; then
        echo "   ✅ RTSP port 7101: OPEN"
        RTSP_OPEN=true
    else
        echo "   ❌ RTSP port 7101: CLOSED"
    fi
    
    if [ "$HTTP_OPEN" = true ] && [ "$RTSP_OPEN" = true ]; then
        return 0  # Both ports open
    else
        return 1  # At least one port closed
    fi
}

# Function to check mDNS discovery
check_mdns() {
    echo "🔍 Checking mDNS discovery..."
    if command -v dns-sd >/dev/null 2>&1; then
        echo "   Scanning for AirPlay Monitor..."
        if dns-sd -L "AirPlay Monitor" _airplay._tcp local. 2>/dev/null | grep -q "AirPlayMonitor.local"; then
            echo "   ✅ AirPlay Monitor found in mDNS"
            return 0
        else
            echo "   ❌ AirPlay Monitor not found in mDNS"
            return 1
        fi
    else
        echo "   ⚠️ dns-sd not available"
        return 1
    fi
}

# Initial test
echo "1. 📊 Initial Status Check"
echo "=========================="
test_ports
INITIAL_PORTS_OK=$?

check_mdns
INITIAL_MDNS_OK=$?

if [ $INITIAL_PORTS_OK -eq 0 ]; then
    echo ""
    echo "✅ GOOD NEWS: Both ports are open!"
    echo "🔧 Try connecting from your Mac now:"
    echo "   • System Settings > Displays > Add Display"
    echo "   • Look for 'AirPlay Monitor'"
    exit 0
fi

echo ""
echo "2. 🔄 Attempting to Fix Service Issues"
echo "======================================"

# Build and install latest version
echo "📦 Building and installing latest version..."
if ./build_and_install.sh > /dev/null 2>&1; then
    echo "   ✅ App built and installed successfully"
else
    echo "   ❌ Failed to build/install app"
    echo "   💡 Try running: ./build_and_install.sh"
    exit 1
fi

# Wait for installation to complete
echo "⏳ Waiting for installation to complete..."
sleep 5

echo ""
echo "📱 MANUAL STEPS REQUIRED ON ANDROID DEVICE:"
echo "==========================================="
echo "1. Open the 'AirPlay Monitor' app"
echo "2. Grant all permissions if prompted"
echo "3. Tap 'Start AirPlay Service' button"
echo "4. Look for notification: 'AirPlay Service Running'"
echo "5. Verify the IP address shows: $ANDROID_IP"
echo ""
read -p "Press Enter after completing the above steps on your Android device..."

echo ""
echo "3. 🔍 Testing After Manual Steps"
echo "================================"

# Test multiple times with delays
for attempt in 1 2 3; do
    echo "Attempt $attempt/3:"
    test_ports
    if [ $? -eq 0 ]; then
        echo "   ✅ SUCCESS: Both ports are now open!"
        break
    else
        if [ $attempt -lt 3 ]; then
            echo "   ⏳ Waiting 10 seconds before retry..."
            sleep 10
        fi
    fi
done

# Final comprehensive test
echo ""
echo "4. 🎯 Final Comprehensive Test"
echo "============================="

test_ports
FINAL_PORTS_OK=$?

if [ $FINAL_PORTS_OK -eq 0 ]; then
    echo ""
    echo "🎉 SUCCESS! AirPlay Monitor is working correctly!"
    echo ""
    echo "📋 Connection Instructions:"
    echo "=========================="
    echo "1. On your Mac:"
    echo "   • Go to System Settings > Displays"
    echo "   • Click 'Add Display' (+ button)"
    echo "   • Select 'AirPlay Monitor' from the list"
    echo ""
    echo "2. If you see authentication prompts:"
    echo "   • The app uses transient pairing (automatic)"
    echo "   • No PIN entry should be required"
    echo "   • Connection should establish automatically"
    echo ""
    echo "3. If connection fails:"
    echo "   • Check Mac firewall settings"
    echo "   • Ensure both devices are on same WiFi network"
    echo "   • Try disabling Mac's built-in AirPlay Receiver"
    echo ""
    
    # Test HTTP response
    echo "🌐 Testing HTTP server response..."
    if command -v curl >/dev/null 2>&1; then
        HTTP_RESPONSE=$(curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
        if echo "$HTTP_RESPONSE" | grep -q "deviceid"; then
            echo "   ✅ HTTP server responding correctly"
            echo "   📄 Authentication: $(echo "$HTTP_RESPONSE" | grep -o '<key>pw</key>[^<]*<[^>]*>[^<]*' | sed 's/<[^>]*>//g' | tail -1)"
        else
            echo "   ⚠️ HTTP server responding but content unexpected"
        fi
    fi
    
else
    echo ""
    echo "❌ ISSUE PERSISTS: Ports are still closed"
    echo ""
    echo "🔧 Additional Troubleshooting Steps:"
    echo "=================================="
    echo "1. Restart the Android device completely"
    echo "2. Check Android firewall/security apps"
    echo "3. Try using a different WiFi network"
    echo "4. Check if other apps are using ports 7100/7101"
    echo "5. Verify Android device has sufficient permissions"
    echo ""
    echo "📱 App-specific checks:"
    echo "====================="
    echo "• Ensure app has 'Display over other apps' permission"
    echo "• Check notification permissions are granted"
    echo "• Verify network permissions are allowed"
    echo "• Look for any error messages in the app"
    echo ""
    echo "🔍 Network troubleshooting:"
    echo "========================="
    echo "• Both devices must be on the same WiFi network"
    echo "• Router must allow device-to-device communication"
    echo "• Check for AP isolation settings on router"
    echo "• Verify no VPN is interfering"
fi

echo ""
echo "📊 Diagnosis Complete"
echo "==================="

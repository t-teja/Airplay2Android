#!/bin/bash

echo "🚀 AirPlay Monitor Complete Setup Guide for OnePlus"
echo "=================================================="
echo ""
echo "This script will guide you through the complete setup process"
echo "to resolve all OnePlus-specific issues and get AirPlay working."
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Target OnePlus device: $ANDROID_IP"
echo ""

echo "📋 STEP 1: OnePlus System Settings (CRITICAL)"
echo "============================================="
echo ""
echo "🔧 Please complete these steps on your OnePlus device:"
echo ""
echo "1️⃣ APP PERMISSIONS (MOST IMPORTANT):"
echo "   • Settings > Apps > AirPlay Monitor > Permissions"
echo "   • Grant ALL permissions:"
echo "     ✅ Location (set to 'Allow all the time')"
echo "     ✅ Phone"
echo "     ✅ Camera" 
echo "     ✅ Microphone"
echo "     ✅ Storage"
echo "     ✅ Nearby devices"
echo "     ✅ Display over other apps"
echo ""
echo "2️⃣ BATTERY OPTIMIZATION:"
echo "   • Settings > Battery > Battery Optimization"
echo "   • Find 'AirPlay Monitor'"
echo "   • Select 'Don't optimize'"
echo ""
echo "3️⃣ NETWORK ACCESS:"
echo "   • Settings > Apps > AirPlay Monitor > Mobile data & Wi-Fi"
echo "   • Enable 'Mobile data' ✅"
echo "   • Enable 'Wi-Fi' ✅"
echo ""
echo "4️⃣ BACKGROUND APP LIMITS:"
echo "   • Settings > Apps > AirPlay Monitor > Battery"
echo "   • Set to 'No restrictions'"
echo ""
echo "5️⃣ AUTO-START MANAGEMENT:"
echo "   • Settings > Apps > AirPlay Monitor > Auto-start management"
echo "   • Enable 'Auto-start' ✅"
echo ""

read -p "Press Enter after completing ALL the above settings..."

echo ""
echo "📋 STEP 2: OnePlus Performance Settings"
echo "======================================"
echo ""
echo "6️⃣ GAME SPACE (if available):"
echo "   • Open Game Space app"
echo "   • Add 'AirPlay Monitor' to game list"
echo "   • Set performance mode to 'High Performance'"
echo ""
echo "7️⃣ PERFORMANCE MODE:"
echo "   • Settings > Battery > Performance mode"
echo "   • Select 'High Performance' or 'Balanced'"
echo ""
echo "8️⃣ DEVELOPER OPTIONS (if enabled):"
echo "   • Settings > System > Developer options"
echo "   • Disable 'Don't keep activities'"
echo "   • Set 'Background process limit' to 'Standard limit'"
echo ""

read -p "Press Enter after completing performance settings..."

echo ""
echo "📋 STEP 3: Security & Privacy Settings"
echo "====================================="
echo ""
echo "9️⃣ APP LOCK:"
echo "   • Settings > Privacy > App lock"
echo "   • Disable app lock for 'AirPlay Monitor'"
echo ""
echo "🔟 PRIVATE SAFE:"
echo "   • Settings > Privacy > Private Safe"
echo "   • Ensure AirPlay Monitor is NOT in private safe"
echo ""

read -p "Press Enter after completing security settings..."

echo ""
echo "📋 STEP 4: Restart and Test App"
echo "==============================="
echo ""
echo "🔄 Now let's restart the app and test:"
echo ""
echo "1. Force close AirPlay Monitor app completely"
echo "2. Restart your OnePlus device (recommended)"
echo "3. Open AirPlay Monitor app"
echo "4. Tap 'Start AirPlay Service'"
echo "5. Look for notification: 'AirPlay Service Running'"
echo ""

read -p "Press Enter after restarting the app..."

echo ""
echo "📋 STEP 5: Connection Test"
echo "========================="

# Test connectivity
echo "🔍 Testing connectivity..."
if ping -c 1 -W 3 "$ANDROID_IP" > /dev/null 2>&1; then
    echo "   ✅ Device is reachable"
else
    echo "   ❌ Device is not reachable - check WiFi connection"
    exit 1
fi

# Test ports with multiple attempts
echo ""
echo "🔌 Testing AirPlay ports (with retries)..."

for attempt in 1 2 3; do
    echo "   Attempt $attempt/3:"
    
    HTTP_OPEN=false
    RTSP_OPEN=false
    
    if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
        echo "     ✅ HTTP port 7100: OPEN"
        HTTP_OPEN=true
    else
        echo "     ❌ HTTP port 7100: CLOSED"
    fi
    
    if nc -z -w 3 "$ANDROID_IP" 7101 2>/dev/null; then
        echo "     ✅ RTSP port 7101: OPEN"
        RTSP_OPEN=true
    else
        echo "     ❌ RTSP port 7101: CLOSED"
    fi
    
    if [ "$HTTP_OPEN" = true ] && [ "$RTSP_OPEN" = true ]; then
        echo ""
        echo "🎉 SUCCESS! AirPlay service is running!"
        break
    else
        if [ $attempt -lt 3 ]; then
            echo "     ⏳ Waiting 10 seconds before retry..."
            echo "     💡 Try restarting the AirPlay service on your device"
            sleep 10
        fi
    fi
done

if [ "$HTTP_OPEN" = true ] && [ "$RTSP_OPEN" = true ]; then
    echo ""
    echo "🌐 Testing HTTP server response..."
    if command -v curl >/dev/null 2>&1; then
        HTTP_RESPONSE=$(curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
        if echo "$HTTP_RESPONSE" | grep -q "deviceid"; then
            echo "   ✅ HTTP server responding correctly"
            
            if echo "$HTTP_RESPONSE" | grep -q "<true/>"; then
                echo "   ✅ Authentication enabled"
            fi
            
            if echo "$HTTP_RESPONSE" | grep -q "pk"; then
                echo "   ✅ Public key present"
            fi
        fi
    fi
    
    echo ""
    echo "🎯 READY FOR MAC CONNECTION!"
    echo "============================"
    echo ""
    echo "Your AirPlay Monitor is now working correctly."
    echo ""
    echo "📱 To connect from your Mac:"
    echo "1. System Settings > Displays"
    echo "2. Click 'Add Display' (+ button)"
    echo "3. Look for 'AirPlay Monitor' in the list"
    echo "4. Select it to connect"
    echo ""
    echo "If 'AirPlay Monitor' doesn't appear:"
    echo "• Wait 30 seconds and refresh the list"
    echo "• Disable Mac's built-in AirPlay Receiver"
    echo "• Check Mac firewall settings"
    echo "• Try restarting both devices"
    
else
    echo ""
    echo "❌ ISSUE PERSISTS"
    echo "================"
    echo ""
    echo "The AirPlay service is still not accessible."
    echo ""
    echo "🔧 Additional Troubleshooting:"
    echo "1. Check if any security apps are blocking the app"
    echo "2. Try disabling VPN if enabled"
    echo "3. Check router settings for AP isolation"
    echo "4. Try connecting to a different WiFi network"
    echo "5. Contact OnePlus support about app restrictions"
    echo ""
    echo "📱 App-specific checks:"
    echo "• Ensure the app shows 'Service Running' notification"
    echo "• Check app logs for any error messages"
    echo "• Try uninstalling and reinstalling the app"
fi

echo ""
echo "📊 Setup Complete"
echo "================"

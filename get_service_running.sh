#!/bin/bash

echo "🚀 Get AirPlay Service Running - Step by Step"
echo "============================================="
echo ""
echo "This will help you get the AirPlay service actually running on your OnePlus device."
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Target device: $ANDROID_IP"
echo ""

echo "📋 STEP 1: Force Close and Restart App"
echo "======================================"
echo ""
echo "🔄 On your OnePlus device:"
echo "1. Open Recent Apps (swipe up and hold)"
echo "2. Find 'AirPlay Monitor' and swipe it away to force close"
echo "3. Go to Settings > Apps > AirPlay Monitor > Force Stop"
echo "4. Wait 5 seconds"
echo "5. Open AirPlay Monitor app from home screen"
echo ""

read -p "Press Enter after force closing and reopening the app..."

echo ""
echo "📋 STEP 2: Check App Permissions (CRITICAL)"
echo "=========================================="
echo ""
echo "🔧 On your OnePlus device:"
echo "1. Settings > Apps > AirPlay Monitor > Permissions"
echo "2. Make sure ALL permissions are granted:"
echo "   ✅ Location (set to 'Allow all the time')"
echo "   ✅ Phone"
echo "   ✅ Camera"
echo "   ✅ Microphone"
echo "   ✅ Storage"
echo "   ✅ Nearby devices"
echo "   ✅ Display over other apps"
echo ""

read -p "Press Enter after granting ALL permissions..."

echo ""
echo "📋 STEP 3: Battery Optimization (CRITICAL)"
echo "========================================"
echo ""
echo "🔋 On your OnePlus device:"
echo "1. Settings > Battery > Battery Optimization"
echo "2. Find 'AirPlay Monitor'"
echo "3. Select 'Don't optimize'"
echo "4. Also go to Settings > Apps > AirPlay Monitor > Battery"
echo "5. Set to 'No restrictions'"
echo ""

read -p "Press Enter after disabling battery optimization..."

echo ""
echo "📋 STEP 4: Start the Service"
echo "=========================="
echo ""
echo "📱 In the AirPlay Monitor app:"
echo "1. Tap the 'Start AirPlay Service' button"
echo "2. Look for notification: 'AirPlay Service Running'"
echo "3. The notification should stay visible"
echo ""

read -p "Press Enter after starting the service..."

echo ""
echo "📋 STEP 5: Test Service"
echo "====================="

# Test with multiple attempts
echo "🔍 Testing if service is now running..."

for attempt in 1 2 3 4 5; do
    echo "   Attempt $attempt/5:"
    
    if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
        echo "     ✅ HTTP port 7100: OPEN"
        SERVICE_RUNNING=true
        break
    else
        echo "     ❌ HTTP port 7100: CLOSED"
        SERVICE_RUNNING=false
        
        if [ $attempt -lt 5 ]; then
            echo "     ⏳ Waiting 10 seconds..."
            echo "     💡 Try tapping 'Start AirPlay Service' again"
            sleep 10
        fi
    fi
done

if [ "$SERVICE_RUNNING" = true ]; then
    echo ""
    echo "🎉 SUCCESS! Service is running!"
    echo "============================="
    
    # Test the HTTP response
    echo ""
    echo "🌐 Testing HTTP response..."
    if command -v curl >/dev/null 2>&1; then
        HTTP_RESPONSE=$(curl -s --connect-timeout 5 "http://$ANDROID_IP:7100/server-info" 2>/dev/null)
        if [ $? -eq 0 ] && [ -n "$HTTP_RESPONSE" ]; then
            echo "✅ HTTP server responding correctly"
            echo ""
            echo "📄 Response preview:"
            echo "$HTTP_RESPONSE" | head -15
            echo ""
            
            # Check for key fields
            if echo "$HTTP_RESPONSE" | grep -q "AppleTV6,2"; then
                echo "✅ Device model correct"
            fi
            
            if echo "$HTTP_RESPONSE" | grep -q "1553449975"; then
                echo "✅ Feature flags correct"
            fi
            
            if echo "$HTTP_RESPONSE" | grep -q "220.68"; then
                echo "✅ Version correct"
            fi
            
        else
            echo "❌ HTTP server not responding properly"
        fi
    fi
    
    echo ""
    echo "🎯 NOW TRY CONNECTING FROM MAC!"
    echo "==============================="
    echo ""
    echo "📱 On your Mac:"
    echo "1. System Settings > Displays"
    echo "2. Click 'Add Display' (+ button)"
    echo "3. Wait 30-60 seconds for 'AirPlay Monitor' to appear"
    echo "4. Select 'AirPlay Monitor'"
    echo ""
    echo "🔧 If it doesn't appear:"
    echo "• Make sure Mac's AirPlay Receiver is OFF:"
    echo "  System Settings > General > AirDrop & Handoff > AirPlay Receiver (turn OFF)"
    echo "• Check Mac firewall is disabled or allows incoming connections"
    echo "• Try refreshing the display list"
    echo ""
    echo "💡 The service is now running with the correct Apple TV protocol!"
    
else
    echo ""
    echo "❌ SERVICE STILL NOT RUNNING"
    echo "=========================="
    echo ""
    echo "The service is not starting. This could be due to:"
    echo ""
    echo "🔧 OnePlus-specific restrictions:"
    echo "1. Settings > Apps > AirPlay Monitor > Auto-start management"
    echo "   → Enable 'Auto-start'"
    echo ""
    echo "2. Settings > Privacy > App lock"
    echo "   → Disable app lock for AirPlay Monitor"
    echo ""
    echo "3. OnePlus Game Space (if installed):"
    echo "   → Add AirPlay Monitor to game list"
    echo "   → Set performance mode to 'High Performance'"
    echo ""
    echo "4. Developer Options (if enabled):"
    echo "   → Settings > System > Developer options"
    echo "   → Disable 'Don't keep activities'"
    echo "   → Set 'Background process limit' to 'Standard limit'"
    echo ""
    echo "🔄 Try restarting your OnePlus device and repeat these steps."
    echo ""
    echo "📱 Also check the app logs:"
    echo "• Open AirPlay Monitor"
    echo "• Look for any error messages"
    echo "• Check if it shows 'Service Running' notification"
fi

echo ""
echo "📊 Troubleshooting Complete"
echo "=========================="

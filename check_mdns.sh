#!/bin/bash

# Check mDNS AirPlay Service Script
echo "Checking for AirPlay Monitor mDNS service..."
echo "============================================="

# Check if dns-sd is available (macOS built-in tool)
if command -v dns-sd >/dev/null 2>&1; then
    echo "🔍 Scanning for AirPlay services using dns-sd..."
    echo "Looking for '_airplay._tcp' services..."
    echo ""
    
    # Browse for AirPlay services for 10 seconds
    timeout 10s dns-sd -B _airplay._tcp local. 2>/dev/null || {
        echo "⚠️  No AirPlay services found in 10 seconds"
        echo ""
    }
    
    echo "🔍 Looking specifically for 'AirPlay Monitor'..."
    timeout 5s dns-sd -L "AirPlay Monitor" _airplay._tcp local. 2>/dev/null || {
        echo "⚠️  'AirPlay Monitor' service not found"
    }
    
else
    echo "⚠️  dns-sd not available"
fi

echo ""
echo "🔍 Alternative: Checking with avahi-browse (if available)..."
if command -v avahi-browse >/dev/null 2>&1; then
    avahi-browse -t _airplay._tcp
else
    echo "⚠️  avahi-browse not available"
fi

echo ""
echo "📋 Troubleshooting steps:"
echo "1. Make sure the AirPlay service is running on your Android device"
echo "2. Both devices should be on the same WiFi network (192.168.0.x)"
echo "3. Try restarting the AirPlay service in the Android app"
echo "4. Check if your Mac's firewall is blocking mDNS traffic"
echo ""
echo "🔧 Manual check:"
echo "- Open System Preferences > Displays on your Mac"
echo "- Click 'Add Display' or look for AirPlay options"
echo "- You should see 'AirPlay Monitor' in the list"
echo ""

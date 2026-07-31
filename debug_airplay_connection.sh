#!/bin/bash

echo "🔍 AirPlay Connection Debug - Real Protocol Analysis"
echo "=================================================="
echo ""

# Get Android device IP
read -p "Enter your Android device's IP address (or press Enter for 192.168.0.18): " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  ANDROID_IP="192.168.0.18"
fi

echo "📱 Target device: $ANDROID_IP"
echo ""

echo "🔍 Step 1: Check if service is running"
echo "======================================"

if nc -z -w 3 "$ANDROID_IP" 7100 2>/dev/null; then
    echo "✅ HTTP port 7100: OPEN"
else
    echo "❌ HTTP port 7100: CLOSED - restart the app first!"
    exit 1
fi

echo ""
echo "🔍 Step 2: Test EXACT AirPlay discovery sequence"
echo "=============================================="

echo ""
echo "Testing /server-info (what Mac checks first)..."
curl -v -s "http://$ANDROID_IP:7100/server-info" 2>&1 | head -30

echo ""
echo "🔍 Step 3: Test what happens during pairing"
echo "=========================================="

echo ""
echo "Testing pair-setup endpoint..."
curl -v -X POST -s "http://$ANDROID_IP:7100/pair-setup" \
  -H "Content-Type: application/octet-stream" \
  -d "test" 2>&1 | head -20

echo ""
echo "🔍 Step 4: Check mDNS advertisement"
echo "================================="

echo ""
echo "Checking what's actually being advertised..."
if command -v dns-sd >/dev/null 2>&1; then
    echo "Scanning for _airplay._tcp services (10 seconds)..."
    timeout 10 dns-sd -B _airplay._tcp local. 2>/dev/null &
    SCAN_PID=$!
    sleep 10
    kill $SCAN_PID 2>/dev/null
else
    echo "dns-sd not available"
fi

echo ""
echo "🔍 Step 5: Manual service query"
echo "============================="

echo ""
echo "Querying specific service..."
if command -v dig >/dev/null 2>&1; then
    dig @224.0.0.251 -p 5353 "_airplay._tcp.local" PTR +short
else
    echo "dig not available"
fi

echo ""
echo "🔍 Step 6: Network interface check"
echo "================================"

echo ""
echo "Checking multicast routing..."
netstat -rn | grep 224.0.0.0 || echo "No multicast route found"

echo ""
echo "🔍 Step 7: Port accessibility from Mac perspective"
echo "=============================================="

echo ""
echo "Testing if Mac can actually reach the service..."
echo "From your Mac, run this command:"
echo ""
echo "  telnet $ANDROID_IP 7100"
echo ""
echo "If it connects, type: GET /server-info HTTP/1.1"
echo "Then press Enter twice"
echo ""

read -p "Press Enter after testing from Mac..."

echo ""
echo "🎯 CRITICAL ANALYSIS"
echo "==================="
echo ""
echo "Based on the tests above, the issue is likely:"
echo ""
echo "1. 🔍 mDNS Discovery Issue:"
echo "   - Service not properly advertised on network"
echo "   - Multicast not working between devices"
echo "   - Router blocking mDNS traffic"
echo ""
echo "2. 🔍 Protocol Issue:"
echo "   - Server-info response format incorrect"
echo "   - Missing required AirPlay 2 fields"
echo "   - Pairing protocol not matching Apple's expectation"
echo ""
echo "3. 🔍 Network Issue:"
echo "   - Firewall blocking specific AirPlay ports"
echo "   - AP isolation enabled on router"
echo "   - Different subnets for Mac and Android"
echo ""

echo "📋 NEXT STEPS:"
echo "============="
echo ""
echo "1. Check if Mac can telnet to port 7100"
echo "2. Verify both devices are on same subnet"
echo "3. Test with a different router/network"
echo "4. Check router settings for AP isolation"
echo ""
echo "🔧 If Mac CAN connect via telnet but AirPlay doesn't work:"
echo "   → Protocol implementation issue (I'll fix this)"
echo ""
echo "🔧 If Mac CANNOT connect via telnet:"
echo "   → Network/firewall issue (router configuration)"

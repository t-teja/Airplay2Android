#!/bin/bash

echo "Testing AirPlay Monitor Connection..."
echo "===================================="

# Get the Android device IP from user
read -p "Enter your Android device's IP address: " ANDROID_IP
if [ -z "$ANDROID_IP" ]; then
  echo "Error: Please provide the Android device IP address"
  exit 1
fi

HTTP_PORT=7100
RTSP_PORT=7101

# Test if ports are open
echo "1. Testing port accessibility:"
echo "   HTTP Port $HTTP_PORT:"
nc -z -v "$ANDROID_IP" $HTTP_PORT 2>&1 | head -1

echo "   RTSP Port $RTSP_PORT:"
nc -z -v "$ANDROID_IP" $RTSP_PORT 2>&1 | head -1

echo ""
echo "2. Testing HTTP server response:"
timeout 5 curl -v "http://$ANDROID_IP:$HTTP_PORT/server-info" 2>&1 | head -10

echo ""
echo "3. Testing RTSP server response:"
timeout 5 telnet "$ANDROID_IP" $RTSP_PORT 2>&1 | head -5 &
sleep 1
echo "OPTIONS * RTSP/1.0" | nc "$ANDROID_IP" $RTSP_PORT 2>&1 | head -5

echo ""
echo "4. Checking if any process is listening on these ports (this Mac):"
echo "   Port $HTTP_PORT:"
lsof -i :$HTTP_PORT 2>/dev/null || echo "   No local process listening on port $HTTP_PORT"

echo "   Port $RTSP_PORT:"
lsof -i :$RTSP_PORT 2>/dev/null || echo "   No local process listening on port $RTSP_PORT"

echo ""
echo "5. Network scan of the device:"
nmap -p $HTTP_PORT,$RTSP_PORT "$ANDROID_IP" 2>/dev/null | grep -E "($HTTP_PORT|$RTSP_PORT|open|closed|filtered)"

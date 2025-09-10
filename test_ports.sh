#!/bin/bash

echo "🔍 Testing AirPlay Monitor Ports"
echo "================================"

# Test if ports are open
echo "Testing port 7100 (HTTP)..."
nc -z -v 192.168.0.18 7100 2>&1

echo "Testing port 7101 (RTSP)..."
nc -z -v 192.168.0.18 7101 2>&1

echo ""
echo "Checking what's listening on these ports..."
netstat -an | grep -E ":(7100|7101)" || echo "No processes listening on ports 7100/7101"

echo ""
echo "Testing with telnet..."
timeout 3 telnet 192.168.0.18 7100 2>&1 | head -5

echo ""
echo "Please restart the AirPlay service on your Android device and run this script again."

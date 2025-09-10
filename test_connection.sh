#!/bin/bash

echo "Testing AirPlay Monitor Connection..."
echo "===================================="

# Test if ports are open
echo "1. Testing port accessibility:"
echo "   HTTP Port 7000:"
nc -z -v 192.168.0.18 7000 2>&1 | head -1

echo "   RTSP Port 7001:"
nc -z -v 192.168.0.18 7001 2>&1 | head -1

echo ""
echo "2. Testing HTTP server response:"
timeout 5 curl -v http://192.168.0.18:7000/server-info 2>&1 | head -10

echo ""
echo "3. Testing RTSP server response:"
timeout 5 telnet 192.168.0.18 7001 2>&1 | head -5 &
sleep 1
echo "OPTIONS * RTSP/1.0" | nc 192.168.0.18 7001 2>&1 | head -5

echo ""
echo "4. Checking if any process is listening on these ports:"
echo "   Port 7000:"
lsof -i :7000 2>/dev/null || echo "   No process listening on port 7000"

echo "   Port 7001:"
lsof -i :7001 2>/dev/null || echo "   No process listening on port 7001"

echo ""
echo "5. Network scan of the device:"
nmap -p 7000,7001 192.168.0.18 2>/dev/null | grep -E "(7000|7001|open|closed|filtered)"

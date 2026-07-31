#!/bin/bash

echo "📊 Checking Test Results"
echo "======================="
echo ""

echo "🔍 Looking for generated test files..."
ls -la *.txt 2>/dev/null || echo "No .txt files found"

echo ""
echo "📁 Files in current directory:"
ls -la | grep -E "\.(txt|log)$" || echo "No result files found"

echo ""
echo "🔍 Checking for working app responses..."
if ls working_app_port_*_response.txt 1> /dev/null 2>&1; then
    echo "✅ Found working app responses:"
    for file in working_app_port_*_response.txt; do
        echo ""
        echo "📄 $file:"
        echo "----------------------------------------"
        cat "$file"
        echo "----------------------------------------"
    done
else
    echo "❌ No working app responses found"
    echo "Please run: ./find_working_app_port.sh"
fi

echo ""
echo "🔍 Checking for mDNS scan results..."
if [ -f "working_app_mdns.txt" ]; then
    echo "✅ Found mDNS scan results:"
    echo "----------------------------------------"
    cat working_app_mdns.txt
    echo "----------------------------------------"
else
    echo "❌ No mDNS scan results found"
fi

echo ""
echo "🔍 Checking for service details..."
if [ -f "working_app_details.txt" ]; then
    echo "✅ Found service details:"
    echo "----------------------------------------"
    cat working_app_details.txt
    echo "----------------------------------------"
else
    echo "❌ No service details found"
fi

echo ""
echo "📋 Summary"
echo "=========="
echo "To get the comparison data, please:"
echo "1. Start the WORKING AirPlay app on your Android"
echo "2. Run: ./find_working_app_port.sh"
echo "3. Then run this script again to see the results"
echo ""
echo "This will help identify exactly what the working app does differently!"

#!/bin/bash

# Build and Install AirPlay Monitor App
echo "Building AirPlay Monitor..."

# Clean and build
./gradlew clean assembleDebug

if [ $? -eq 0 ]; then
    echo "Build successful! Installing on device..."
    
    # Install on connected device
    ./gradlew installDebug
    
    if [ $? -eq 0 ]; then
        echo "App installed successfully!"
        echo "You can now launch 'AirPlay Monitor' from your device."
    else
        echo "Installation failed!"
        exit 1
    fi
else
    echo "Build failed!"
    exit 1
fi

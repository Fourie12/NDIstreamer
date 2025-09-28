# Android NDI Camera Streamer

Real-time camera streaming from Android to NDI network using Camera2 API.

## Features
- Real-time camera capture using Camera2 API
- Optimized YUV to RGBA conversion
- NDI network streaming
- Minimal latency (~1.5s through multiple walls)

## Requirements
- Android API 21+
- Camera permission
- NDI SDK (not included)

## Setup
1. Add NDI SDK to `app/src/main/cpp/ndi/`
2. Build native library
3. Install and grant camera permissions

## Performance
- Optimized block processing YUV conversion
- ~1920x1080 streaming
- Low CPU usage with integer math optimizations
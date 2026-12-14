# Tama Pocket (Neon) - APK

Android APK build only (no ROM / .bin source files are included in this repository).

Made with **Capybara** (	amagotchi libretro core by [infinition/Capybara](https://github.com/infinition/Capybara), based on TamaLIB by Jean-Christophe Rona).

## What's included
- TamaPocket-Neon.apk - installable Android APK (arm64-v8a)
- src/ - Android Java source (UI/buttons/save/ROM picker/audio/settings/widget)
- jni/bridge.c - JNI bridge that loads the libretro core (video/audio/input/save/UART/options)
- AndroidManifest.xml, es/ - app resources

## Features
- On-screen physical buttons: **A / B / C** + dial **LEFT / PRESS / RIGHT** + **UP / DOWN**
- **SAVE / LOAD** state (auto-save every 60s + on pause/exit)
- **FF** / **SLOW** (0.5x)
- **ROM** picker (load a .bin from device storage)
- Sound ON + volume control
- **SET** (settings) button: background color (black/dark/white/custom/camera-transparent), screen transparency, UART on/off + UART log, LCD ghosting/pixel snap toggles, notification refresh
- Camera background mode (transparent screen over camera) - asks for camera permission
- Home screen widget
- Notification while running
- Shows measured/target FPS on screen (Capybara core speed)

## Install (phone direct)
Download the APK from Releases and install:
- https://github.com/2yoonkikiki-art/tama-pocket-neon-apk/releases/latest

Or via adb:
`ash
adb install -r TamaPocket-Neon.apk
`

## Build (source)
You need Android SDK (platform + build-tools), NDK (arm64 clang), and JDK.

1. Copy the Capybara tamagotchi libretro core for Android arm64 as:
   lib/arm64-v8a/libtamagotchi_libretro_android.so
2. Place your own legally obtained ROM as:
   ssets/paradise-neon-planets.bin (not included in this repo)
3. Build the JNI bridge with NDK (arch64-linux-android24-clang -shared -fPIC -O2 -o lib/arm64-v8a/libtama_bridge.so jni/bridge.c -llog -ldl)
4. Compile Java (javac against ndroid.jar), dex (d8), package with apt2, then zipalign + pksigner.

> This repo intentionally does **not** include ROM/dump .bin files.

## Credits / License
- Emulator core: [Capybara](https://github.com/infinition/Capybara) / TamaLIB (see upstream licenses)
- This app wrapper source (src/, jni/bridge.c): MIT (see LICENSE)

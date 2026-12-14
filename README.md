# Tama Pocket (Neon) - APK

Android APK build only (no ROM / .bin source files are included in this repository).

Made with **Capybara** (`tamagotchi` libretro core by [infinition/Capybara](https://github.com/infinition/Capybara), based on TamaLIB by Jean-Christophe Rona).

## What's included
- `TamaPocket-Neon.apk` - installable Android APK (arm64-v8a)
- `src/` - Android Java source (UI/buttons/save/ROM picker)
- `jni/bridge.c` - JNI bridge that loads the libretro core
- `AndroidManifest.xml`, `res/` - app resources

## Features
- On-screen buttons: **A / B / C** + dial **LEFT / PRESS / RIGHT**
- **SAVE / LOAD** state (also auto-saves on pause/exit)
- **FF** (x3 fast-forward) / **SLOW** (x0.5)
- **ROM** picker (load a `.bin` from device storage)
- No sound, direct core loop (lightweight/fast)

## Install
```bash
adb install -r TamaPocket-Neon.apk
```

## Build (source)
You need Android SDK (platform + build-tools), NDK (arm64 clang), and JDK.

1. Copy the Capybara tamagotchi libretro core for Android arm64 as:
   `lib/arm64-v8a/libtamagotchi_libretro_android.so`
2. Place your own legally obtained ROM as:
   `assets/paradise-neon-planets.bin` (not included in this repo)
3. Build the JNI bridge with NDK (`aarch64-linux-android24-clang -shared -fPIC -O2 -o lib/arm64-v8a/libtama_bridge.so jni/bridge.c -llog -ldl`)
4. Compile Java (`javac` against `android.jar`), dex (`d8`), package with `aapt2`, then `zipalign` + `apksigner`.

> This repo intentionally does **not** include ROM/dump `.bin` files.

## Credits / License
- Emulator core: [Capybara](https://github.com/infinition/Capybara) / TamaLIB (see upstream licenses)
- This app wrapper source (`src/`, `jni/bridge.c`): MIT (see `LICENSE`)

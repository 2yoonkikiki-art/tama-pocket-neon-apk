# Tama Pocket (Neon) - APK

Android APK build only (no ROM / .bin source files are included in this repository).

Made with **Capybara** (`tamagotchi` libretro core by [infinition/Capybara](https://github.com/infinition/Capybara), based on TamaLIB by Jean-Christophe Rona).

## What's included
- `TamaPocket-Neon.apk` - installable Android APK (arm64-v8a)
- `src/` - Android Java source (UI/buttons/save/ROM picker/audio/settings/widget/backup/update)
- `jni/bridge.c` - JNI bridge that loads the libretro core (video/audio/input/save/UART/options)
- `AndroidManifest.xml`, `res/` - app resources

## Features
- On-screen physical buttons: **A / B / C** + dial **LEFT / PRESS / RIGHT** + **UP / DOWN**
- **SAVE / LOAD** state + auto-save on pause/exit
- **Auto-save interval** (settings): OFF / 1 / 2 / 5 / 10 / 15 / 30 min
- **Backup export/import** (zip, via SAF) - includes save/state files
- **Update check** (GitHub Releases) from settings (auto-check on start)
- **FF** / **SLOW** (0.5x)
- **ROM** picker (load a `.bin` from device storage)
- Sound ON + volume control
- **SET** (settings) button: all settings inside (auto-save, backup, update, UART, background, transparency, LCD options, notification)
- Background color (black/dark/white/custom) + camera-transparent background mode
- Screen transparency
- UART ON/OFF + UART log view
- Home screen widget
- Notification while running
- Shows measured/target FPS on screen (Capybara core speed)

## Install (phone direct)
Download the APK from Releases and install:
- https://github.com/2yoonkikiki-art/tama-pocket-neon-apk/releases/latest

Or via adb:
```bash
adb install -r TamaPocket-Neon.apk
```

> This repo intentionally does **not** include ROM/dump `.bin` files.

## Credits / License
- Emulator core: [Capybara](https://github.com/infinition/Capybara) / TamaLIB (see upstream licenses)
- This app wrapper source (`src/`, `jni/bridge.c`): MIT (see `LICENSE`)

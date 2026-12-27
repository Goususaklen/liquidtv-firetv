# LiquidTV — iOS Liquid Glass Launcher for Fire TV

An ultra-lightweight (**~245 KB**) **iOS Liquid Glass × Apple TV (tvOS)** home screen launcher for **Amazon Fire TV** (Fire OS 6, 7 & 8 / Android TV 7.1+) with a **built-in Wi-Fi Phone Remote**.

## Features
- **iOS Liquid Glass Design:** Dual-specular refraction rims, animated aurora backdrop tinted to the focused app, Apple TV Top Shelf hero card, floating frosted glass dock, and spring-overshoot focus with diagonal light sheen.
- **5 Live Themes:** *Liquid Obsidian*, *Aurora Prism*, *Cupertino Dawn*, *Midnight Ocean*, and *Graphite Pro*.
- **Tile Styles:** Switch between *Banner Cards* and *iOS Squircles*.
- **All Apps Support:** Enumerates both official Fire TV Leanback apps and sideloaded Android apps (`QUERY_ALL_PACKAGES` for Fire OS 8), with smart default dock pinning.
- **Built-in Phone Remote (`http://<TV-IP>:8787`):** Zero PC bridge or phone app needed. Open that URL from any phone on the same Wi-Fi to launch apps, adjust volume/mute, switch themes, and navigate LiquidTV (optional 6-digit PIN lock).
- **Fire OS 6/7/8 Home-Button Watch:** Includes an AccessibilityService (`LiquidHomeWatchService`) for Fire OS 7/8 and a `UsageStats` fallback poller for Fire OS 6.

## Download & Install
Download `LiquidTV-FireTV.apk` from the [Releases](https://github.com/Goususaklen/liquidtv-firetv/releases/latest) page.

### Option 1: Direct on Fire TV (Downloader App)
1. Enable **Settings → My Fire TV → Developer Options → Install Unknown Apps → Downloader → ON**.
2. Open **Downloader** and enter the latest APK URL from Releases.
3. Install **LiquidTV**.

### Option 2: From Your Android Phone (Same Wi-Fi / Hotspot)
1. Enable **ADB Debugging** on Fire TV (**Settings → My Fire TV → Developer Options**).
2. Install **Bugjaeger Mobile ADB** or **Easy Fire Tools** on your phone.
3. Connect to your Fire TV IP (port `5555`), tap **Allow** on the TV, and install `LiquidTV-FireTV.apk`.

### Option 3: From Computer (ADB)
```bash
adb connect <TV_IP>:5555
adb install -r LiquidTV-FireTV.apk
```

### Optional: Enable Home-Button Watch on Fire OS 6/7/8
Run once via ADB (or Bugjaeger's Shell tab):
```bash
adb shell pm grant com.liquidtv.launcher android.permission.WRITE_SECURE_SETTINGS
adb shell appops set com.liquidtv.launcher SYSTEM_ALERT_WINDOW allow
adb shell appops set com.liquidtv.launcher GET_USAGE_STATS allow
```
Then open **LiquidTV → Control Center → Home Button Watch: ON** (and enable *LiquidTV Home Watch* in Accessibility Settings on Fire OS 7/8 if prompted).

## Remote Controls
- **D-Pad:** Navigate hero actions, floating dock, and full app grid
- **Hold OK / Menu (`☰`):** Open quick actions (*Open*, *Pin/Unpin Dock*, *Hide*, *App Info*, *Uninstall*)
- **Phone Remote:** Open `http://<TV-IP>:8787` on any phone on the same Wi-Fi

## Build from Source
Requires Android SDK `platforms/android-34` and `build-tools/35.0.0`, JDK 11+, and Python Pillow (for regenerating icons/banner).
```bash
python3 generate_assets.py
./build.sh
```
Output APK: `/home/antigravity/LiquidTV-FireTV.apk`

> Inspired by [Couch TV](https://github.com/Seagey/couch-tv). Note: on recent Fire OS builds (`6.7.1.1+`, `7.6.6.9+`, `8.1.0.3+`), Amazon briefly flashes its home screen before redirecting and blocks on-device loopback ADB — so volume and app launching work everywhere, while D-pad keys inside other apps require Amazon's Fire TV app or a PC ADB bridge.

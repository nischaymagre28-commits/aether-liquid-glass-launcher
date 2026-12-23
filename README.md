# Liquid Glass Launcher (Android APK)

A lightweight, 100% transparent **Liquid Glass** Android home screen launcher featuring **3D refractive crystal app icons for every installed app**, **layered Depth Wallpapers & Depth Clock**, **gyroscope parallax**, **Water Drop scrolling transitions & touch ripples**, and **no app drawer** (every app lives directly on your Home Screen pages).

Tested and optimized for **Android 8.0 through Android 17** (`minSdk 26`, `targetSdk 35`), including **Google Pixel 10a (1080×2424, 120Hz OLED)** and **Realme C83 5G (720×1570, 144Hz LCD / Realme UI 7.0)**.

---

## Download APK

**Direct Download (`5.9 MB`, signed APK v2):** **[LiquidGlassLauncher-v1.0.0.apk](https://github.com/nischaymagre28-commits/aether-liquid-glass-launcher/raw/main/releases/LiquidGlassLauncher-v1.0.0.apk)**

You can also browse the **[Releases page](https://github.com/nischaymagre28-commits/aether-liquid-glass-launcher/releases)** or [`releases/`](releases/).

**SHA-256 (`v1.0.0`):** `7339f85efd9be70df313e0a7f1c4f0d5b111749298f7e02d54d5ec8414118d2a`

---

## Visual Preview

| Home Screen Mockup | Hero + Universal Crystal Icons | 4 Depth Wallpapers & Clock |
| :---: | :---: | :---: |
| ![Home Screen](docs/launcher_mockup_preview.png) | ![Glass Icons](docs/preview_icons.png) | ![Depth Wallpapers](docs/preview_wallpapers.jpg) |

*(Note: The home screen image above is a static asset composite showing the bundled crystal peaks, hero/procedural glass icons, depth clock, and water-drop ripple ring.)*

---

## Key Features

- **3D Refractive Liquid Glass Icons for ALL Apps (`LiquidGlassIconEngine.kt`)**
  - Bespoke 3D crystal icons for **WhatsApp, YouTube, Instagram, Facebook, Calculator, and Photos/Gallery**.
  - Automatic real-time glass cube synthesis for **every other installed system and downloaded app** (Phone, Messages, Chrome, Camera, Music, Settings, Games, Play Store, etc.) using dominant jewel-color extraction, adaptive foreground isolation, concentric raytraced bevel/specular templates, inner concave recess well, micro-bubbles, and corner star-glints.
  - **5 Glass Styles:** `Jewel Crystal`, `Clear Prism`, `Frosted Tint`, `Dark Obsidian`, and `Glass Lens` (plus per-app overrides on long-press).
  - Automatic game detection (`CATEGORY_GAME`) preserves vibrant artwork inside the crystal glass frame.
- **Animated Liquid Glass Icons (`GlassIconView.kt`)**
  - Organic floating/breathing drift, gyroscope-driven diagonal specular shimmer sweep, jelly water-drop spring press bounce, and wobble edit mode.
- **Depth Wallpaper, Depth Clock & 3D Parallax (`DepthWallpaperView.kt`)**
  - 4 built-in layered scenes (`Aurora Glass`, `Emerald Lagoon`, `Sunset Obsidian`, `Crystal Bloom`) with alpha-cutout foreground crystal peaks so the **Depth Clock sits behind the peak**.
  - 5 Clock Styles (`Liquid Glass`, `Frosted Bold`, `Crystal Outline`, `Stacked Depth`, `Minimal Pill`), Date + Battery glass pill, custom Gallery photo picker with foreground mist veil, and System Live Wallpaper mode.
- **No App Drawer — Home Screen Only (`AppRepository.kt`, `LauncherActivity.kt`)**
  - Full `QUERY_ALL_PACKAGES` visibility ensures every system and downloaded app appears directly across Home Screen pages.
  - Floating translucent Liquid Glass Dock, Liquid Glass Folders, Spotlight Quick Search Pill (swipe down or tap), and Context Menu (long-press for Style, Pin to Dock, Folder, Reorder, App Info, Uninstall).
  - Newly installed apps automatically appear on the Home Screen in glass style.
- **Water Drop Scrolling & Touch Effects (`WaterDropPagerView.kt`, `WaterDropOverlayView.kt`, `DropletIndicatorView.kt`)**
  - **4 Water Drop Page Transitions:** `Liquid Meniscus`, `Water Drop Wave`, `Bubble Morph`, and `Fluid Cascade`.
  - Stretching mercury/water droplet page dots.
  - Concentric caustic ripples & splash droplets on tap/swipe (AGSL `RuntimeShader` on Android 13+ with Canvas fallback).
- **Glass Studio Customization (`SettingsActivity.kt`)**
  - Live icon preview strip, opacity/specular/curvature/size sliders, grid (`4×5` to `5×7`), dock opacity/count, clock position & peak overlap, blur/dim, transition picker, `Performance Mode` (`Auto`, `Ultra 144Hz`, `Battery Saver`), and one-tap **Set as Default Home**.

---

## Install & Setup

1. Download **`LiquidGlassLauncher.apk`** from [Releases](https://github.com/nischaymagre28-commits/aether-liquid-glass-launcher/releases) and open it on your Android phone.
2. Allow **Install unknown apps** when prompted (if Play Protect prompts for a self-signed APK, tap **More details → Install anyway**).
3. Open **Liquid Glass** → tap **Glass Studio** (or long-press empty Home Screen space) → **Layout** → **Set Liquid Glass as Default Home**.
   - **Google Pixel 10a:** `Settings → Apps → Default apps → Home app → Liquid Glass` (uses 256px crisp icons + AGSL shader + 120Hz display mode).
   - **Realme C83 5G (Realme UI 7.0):** `Settings → Apps → Default apps → Home app → Liquid Glass` (uses memory-friendly 192px cached icons + 144Hz display mode).

---

## Build from Source

Requires JDK 17+, Gradle 8.8+, and Android SDK Platform 35 (`compileSdk = 35`, `minSdk = 26`).

```bash
# Optional: create your own signing keystore
keytool -genkeypair -keystore liquidglass-release.jks -alias liquidglass -keyalg RSA -keysize 2048 -validity 10000

# Build release APK
gradle assembleRelease -x lintVitalRelease -x lintVitalAnalyzeRelease
```

The signed APK is output to `app/build/outputs/apk/release/app-release.apk`.

---

## License

Shared for personal & educational use. Feel free to customize and fork!

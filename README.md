# Captain Tools

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B%20(API%2024%2B)-green.svg)](https://developer.android.com)
[![100% Free](https://img.shields.io/badge/Cost-100%25%20Free%20%26%20Ad--Free-brightgreen.svg)](#)
[![Download APK](https://img.shields.io/badge/Download-Latest%20APK-orange.svg?logo=android)](https://github.com/AliAlNadawi/Captain-Tool/releases/latest)

**Captain Tools** is a **100% free, ad-free, offline-first, and open-source** Mobile Reverse Engineering & Modding IDE for Android, featuring a dual-pane file manager, DEX/Smali & ARSC editors, native C++ search engines, PDF studio tools, and an encrypted local vault.

---

## 📥 Direct Download (For Regular Users)

If you just want to use the app on your Android device without compiling code:

1. Go to the [**Releases**](https://github.com/AliAlNadawi/Captain-Tool/releases) page.
2. Under the latest version, click on **Assets** and download `CaptainTools-v1.0.0.apk`.
3. Install the APK on your device (Requires Android 7.0 / API 24 or higher).
4. *(Optional)* For elevated file access to Android/data and Android/obb, install and start **Shizuku**.

---

## Key Features

1. **APK Studio & Reverse Engineering**
   - DEX / Smali viewing and editing (`dexlib2`, `smali`, `baksmali`, `jadx`)
   - `AndroidManifest.xml` & `resources.arsc` editing
   - Split APK (`.apks` / `.xapk`) merging & APK signing (`apksig`)
2. **Dual-Pane Filesystem Engine**
   - Fast dual-pane file explorer with dark mode UI
   - Archive support (ZIP, 7z, RAR, TAR, Zstd, Brotli, XZ)
   - Elevated access via **Shizuku**
3. **Native C++ Core**
   - High-performance JNI search & archive engines (`CMake` + `NDK`)
4. **PDF Studio**
   - Merge, split, organize, and extract PDF documents
5. **Security Vault & System Inspector**
   - AES-256-GCM encrypted local vault (`androidx.security.crypto`)
   - App tracker detection and system inspector

---

## 100% Free & Privacy-First

- **No Ads:** Google Mobile Ads (AdMob) has been completely removed.
- **No Subscriptions / Paywalls:** All tools and Pro features are unlocked for every user.
- **No Telemetry:** Firebase Analytics, Crashlytics, and Remote Config have been removed. The app operates 100% offline unless you explicitly use network/Shizuku features.

---

## Building from Source

### Prerequisites
- **JDK 17** or newer
- **Android SDK** (Compile SDK 35, Min SDK 24)
- **Android NDK** & **CMake 3.22.1** (for native C++ JNI modules)

### Build Commands
```bash
git clone https://github.com/AliAlNadawi/Captain-Tool.git
cd Captain-Tool

# Build Debug APK
./gradlew assembleDebug
```

The output APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`

### Release Signing (Optional)
Copy `keystore.properties.example` to `keystore.properties` (ignored by Git) and fill in your own keystore credentials:
```properties
storeFile=path/to/your_release_key.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```
Then run:
```bash
./gradlew assembleRelease
```

> **Note:** `app/src/main/assets/debug23.keystore` is a public test key used strictly inside the app's APK-signing tool for quick test-signing of user-modified APKs. Never use it for production app releases.

---

## Documentation

Comprehensive technical documentation is available in the [`docs/`](docs/) directory:
- [Architecture & Data Flow](docs/ARCHITECTURE.md)
- [Component & Module Map](docs/PROJECT_MAP.md)
- [Native C++ (JNI) Bridge Reference](docs/NATIVE_BRIDGE.md)
- [Navigation & Intent Flow](docs/NAVIGATION_FLOW.md)
- [Coding Conventions & Style Guide](docs/CODING_STYLE.md)
- [Architecture Decisions (ADR)](docs/DECISIONS.md)

---

## Contributing

Contributions are welcome! Please read [CONTRIBUTING.md](CONTRIBUTING.md) and review [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) before submitting a Pull Request.

---

## Disclaimer

Captain Tools is intended strictly for **educational purposes, security research, accessibility testing, and modifying your own applications**. The authors and contributors are not responsible for any misuse of this software.

---

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.

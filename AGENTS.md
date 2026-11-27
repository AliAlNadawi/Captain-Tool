# Captain Tools — AI Development & Engineering Constitution

> [!IMPORTANT]
> This project is a **Mobile Reverse Engineering & Modding IDE**. It is NOT a standard Android app. Any AI agent modifying this codebase MUST strictly adhere to this constitution to prevent architectural decay.

---

## 🏗️ Project Identity & Core Pillars
Captain Tools is built on 5 engineering pillars:
1. **APK Studio:** DEX/Smali editing, AXML/ARSC manipulation, and Split APK merging.
2. **Filesystem Engine:** Advanced archive handling (7z, rar, etc.) and Shizuku integration.
3. **Native Core (C++):** High-performance JNI engines for search and signature verification.
4. **Security Vault:** AES-256 GCM encrypted storage and professional APK signing.
5. **System Inspector:** Tracker detection and system-level debloating.

---

## 🛡️ Single Sources of Truth (SSoT)
Before creating a new class or function, check these established managers:
- **File Operations:** Use `FileOperationManager` (UI-bound) and `FileRepository` (Data-bound).
- **APK/DEX Logic:** Use `DexParser` and `NativeEngine`.
- **Security & Vault:** Use `IntegrityStateManager` and `VaultManager`.
- **Logging:** Use `ZLog` ONLY. Never use `android.util.Log` or `println`.
- **UI Architecture:** Use `MainActivity` as the primary router and `FileFragment` for explorer views.

---

## 📜 Mandatory Rules for AI Agents
1. **Read Docs First:** Always read `/docs/ARCHITECTURE.md` and `/docs/PROJECT_MAP.md` before proposing changes.
2. **Modular Integrity:** Do not place new files in the root of `core/`. Use specific sub-packages (`dex`, `archive`, `system`, `security`).
3. **No Duplication (DRY):** If a utility exists in `util/` or `core/`, extend it. Never reinvent it.
4. **Separation of Concerns:** Business logic must reside in ViewModels or Services. Fragments and Activities are for UI coordination only.
5. **RTL Protocol:** Maintain `LAYOUT_DIRECTION_LTR` for the editor while ensuring Bidi engine is enabled for Arabic shaping.
6. **Error Handling:** Never catch exceptions silently. Errors must flow to the UI via `StateFlow` or `LiveData`.
7. **Mandatory Release Version Bumping:** Whenever requested to build or generate a Release version (`Release Build` or `assembleRelease`), any AI Agent MUST automatically increment `versionCode` by 1 and update `versionName` in `app/build.gradle.kts` before initiating the build, so the developer can send update notifications seamlessly.

---

## 🛠️ Technology Stack
- **Language:** Kotlin (Primary), Java (Legacy/Core), C++ (Native).
- **DI:** Hilt.
- **Database:** Room (Current Version: 13).
- **Editor Engine:** Sora Editor (Customized as `CaptainEditorView`).
- **Archive Engine:** Custom `ArchiveEngine` + Zip4j + LibArchive.

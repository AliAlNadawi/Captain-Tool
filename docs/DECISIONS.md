# DECISIONS.md - Architecture Decision Records (ADR)

## ADR 001: Build System Stabilization
**Date:** 2024-05-22
**Status:** Accepted
**Decision:** Downgrade AGP to 8.7.3 and Gradle to 8.10.2.
**Reason:** Experimental Alpha versions (9.x) were breaking KSP and Room code generation. Stability is preferred over cutting-edge alpha features for long-term reliability.

## ADR 002: PC Link Engine Decoupling
**Date:** 2024-05-22
**Status:** Accepted
**Decision:** Separate Netty/Ktor server into `PcLinkEngine`.
**Reason:** Adherence to the Single Responsibility Principle. The Android `Service` should only manage lifecycle and notifications, while the `Engine` handles raw networking.

## ADR 003: Version Catalog Adoption
**Date:** 2024-05-22
**Status:** Accepted
**Decision:** Use `libs.versions.toml` exclusively.
**Reason:** Prevents version fragmentation and allows models (AI) to quickly audit dependencies in a single file.

## ADR 004: Byte Formatting Centralization
**Date:** 2024-05-22
**Status:** Accepted
**Decision:** Implement `FormatterUtils.formatFileSize`.
**Reason:** Eliminated duplication of sizing logic across 5+ activities, ensuring consistent UI display of file sizes.

## ADR 005: Release Build Stabilization, R8 Minification & Crypto Service Packaging
**Date:** 2026-09-24
**Status:** Accepted
**Decision:** 
1. Enable `isMinifyEnabled = true` in the release build type.
2. Configure `packaging.resources` in `app/build.gradle.kts` to explicitly merge `META-INF/services/**` and preserve cryptographic SPI providers (`BouncyCastle` and `apksig`).
3. Ensure `proguard-rules.pro` maintains absolute isolation rules (`-keep`) for `ReAndroid`, `apksig`, `BouncyCastle`, and specifically `com.apk.**` and subclasses of `com.apk.axml.utils.Chunk` to prevent `ParameterizedType` reflection cast exceptions during AXML/Manifest parsing.
**Reason:** Release builds in Android with R8 minification strip or filter `META-INF/services/` and generic signatures used in reflection. Preserving these ensures 100% stability of Manifest Editing, Quick Edit, and App Signing features in Release mode.

## ADR 006: [Deprecated] Legacy Monetization & Third-Party SDK Integration
**Date:** 2026-09-26
**Status:** Deprecated (Superseded by ADR 008)
**Decision:** Experimental integration of rewarded ads and subscription infrastructure.
**Reason:** Deprecated in favor of a 100% free, community-driven open-source architecture.

## ADR 007: Dual-Pane UI Distinction & Crash Prevention
**Date:** 2026-09-26
**Status:** Accepted
**Decision:** 
1. Replace bright white divider line with subtle dark divider (`#1C1C1C`) and introduce top accent indicator bar (`indicatorActiveLeft`/`indicatorActiveRight`) plus inactive dark overlay (`overlayInactiveLeft`/`overlayInactiveRight`).
2. Remove infinite recursive call in `MainActivity.getOtherPane()` to eliminate `StackOverflowError` crashes.
3. Wire `btnQuickClean` in `NavigationController.kt` to launch `JunkCleanerActivity`.
**Reason:** Enhances UI clarity, aligns with professional dual-pane standards (MT Manager style), and eliminates critical crashes.

## ADR 008: Full Open-Source Transition & GPL-3.0 Adoption
**Date:** 2026-11-27
**Status:** Accepted
**Decision:** 
1. Transition the entire Captain Tools codebase to 100% Free and Open-Source Software under GNU GPL-3.0.
2. Permanently decouple and remove all proprietary analytics and ad SDKs (Firebase Auth, Firestore, Crashlytics, Google Mobile Ads).
3. Unlock all features (Pro APK Studio tools, Vault, Debloater, Split APK Merger) locally without any paywall, login requirement, or server dependency.
**Reason:** Enhances privacy, community collaboration, trust, and enables reproducible local builds without proprietary third-party dependencies.




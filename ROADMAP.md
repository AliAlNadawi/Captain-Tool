# ROADMAP.md - Development Strategy (10-Year Horizon)

## Phase 1: Stabilization & Foundation (Current)
- **Goal:** Fix all build errors, synchronize versions, and establish rules.
- **Priority:** Critical.
- **Key Tasks:** 
  - Room fix.
  - PC Link decoupling.
  - Build Audit.
- **Risk:** High (legacy alpha residue).

## Phase 2: Professional PDF Engine (Next)
- **Goal:** Replace the temporary PDF stub with a stable, high-performance engine.
- **Priority:** High.
- **Target:** Integrate `PdfBox-Android` or `Pdfium` from Maven Central.
- **Tests:** Rendering performance on 500MB+ PDF files.

## Phase 3: Vault Modernization
- **Goal:** Move from JSON-based index to Encrypted Room DB.
- **Priority:** Medium.
- **Files Affected:** `VaultManager.kt`, `AppDatabase.kt`.
- **Tests:** Data migration integrity check.

## Phase 4: Full Feature Modularity
- **Goal:** Split the `:app` module into dynamic-feature modules if necessary.
- **Priority:** Low.
- **Goal:** Improve build speed and allow plugin-based tool updates.

## Phase 5: AI-Assisted Global Search
- **Goal:** Use local embeddings (TensorFlow Lite) to allow natural language search for files.
- **Priority:** Visionary.
- **Risk:** Battery consumption.

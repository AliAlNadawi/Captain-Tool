# Contributing to Captain Tools

Thank you for your interest in contributing to **Captain Tools**!

## Architecture & Rules
Before making changes, please review:
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- [docs/PROJECT_MAP.md](docs/PROJECT_MAP.md)
- [AGENTS.md](AGENTS.md)

### Key Guidelines
1. **Logging:** Use `ZLog` instead of `android.util.Log` or `println`.
2. **Modularity:** Place new core logic in appropriate sub-packages (`core/dex`, `core/archive`, `core/system`, `core/security`).
3. **No Secrets or Telemetry:** Never commit API keys, keystores (`.jks`), `google-services.json`, or ad/tracking SDKs.
4. **Build Verification:** Ensure `./gradlew assembleDebug` passes locally before opening a Pull Request.

## Submitting a Pull Request
1. Fork the repository.
2. Create a feature branch (`git checkout -b feat/my-feature`).
3. Commit your changes with clear messages.
4. Open a Pull Request describing what was changed and how it was tested.

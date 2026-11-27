# CODING_STYLE.md - Standardized Conventions

## 1. Naming Conventions
| Element | Style | Example |
| :--- | :--- | :--- |
| **Classes** | PascalCase | `VaultManager`, `FilePaneViewModel` |
| **Functions** | camelCase | `startServer()`, `formatFileSize()` |
| **Variables** | camelCase | `currentPath`, `isServerRunning` |
| **Constants** | UPPER_SNAKE_CASE | `MAX_RETRY_COUNT`, `TAG` |
| **Layouts** | snake_case | `activity_main.xml`, `item_file_view.xml` |

## 2. File Organization
1. Package Declaration.
2. Imports (Grouped: Java/Kotlin first, AndroidX second, 3rd party third).
3. Class Header (KDoc).
4. Constants (Companion Object).
5. Fields/Properties.
6. Public Functions.
7. Private Functions.

## 3. Function Size
- Keep functions under **50 lines**. 
- If a function is too long, split it into smaller, logically named private helpers.

## 4. Resource Strings
- No hardcoded strings in layouts or code. 
- Use `strings.xml`. For Arabic/English support, always assume the project is multi-lingual.

## 5. Commenting Style
- Use `/** ... */` for public APIs.
- Use `//` for internal logic notes.
- No "commented out" code in the final commit. Delete it; we use Git for history.

# Architecture — FloatingScratchpad

- **Platform:** Android (Kotlin + Jetpack Compose + Material 3)
- **Package:** `com.shahar.floatingscratchpad`
- **State Management:** `mvvm`
- **Networking Layer:** `ktor`
- **Optional Modules:** GitHub Actions CI

## Directory Structure

- `app/src/main/kotlin/com/shahar/floatingscratchpad/ui/` — Jetpack Compose screens, ViewModels/Intents, and Material 3 theme
- `app/src/main/kotlin/com/shahar/floatingscratchpad/data/network/` — API client configuration (`ktor`)
- `app/src/test/kotlin/com/shahar/floatingscratchpad/` — Unit tests
- `docs/` — Project documentation

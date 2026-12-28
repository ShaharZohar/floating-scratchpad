# Floating Rich-Text Scratchpad

An ultra-fast, offline-first, distraction-free Android notepad designed for jotting down quick info while looking at another app.

## Screenshots

| Rich-Text Editor & Checklists | Floating App Bubble | Adaptive App Icon |
| :---: | :---: | :---: |
| ![Main Editor Demo](docs/screenshots/main-editor-demo.png) | ![Floating Bubble Demo](docs/screenshots/floating-bubble-demo.png) | ![App Icon Preview](docs/screenshots/app-icon-preview.png) |

## Features
- **Always-Reachable Bubble (Android 17 App Bubbles)**: Embedded `BubbleActivity` + `BubbleNotificationManager` (long-lived `ShortcutInfoCompat` + `NotificationCompat.BubbleMetadata`) + `ScratchpadTileService` Quick Settings tile to keep floating scratchpad notes docked on the edge of your screen over any browser, call, or video. Tap the in-app **`+`** button to spawn additional independent floating note bubbles.
- **Native Inline Formatting (`BasicTextField`)**: Built on Jetpack Compose's modern `BasicTextField(state = TextFieldState, outputTransformation = ScratchpadOutputTransformation)` for instant **Bold**, **Highlight**, and **Bulleted Checklists** (`☐ ` / `☑ ` with Enter auto-continuation and completed-line strikethrough) persisted cleanly across configuration changes and process death via Jetpack DataStore.
- **Auto-Clear Option (Ephemeral Mode)**: Optional midnight auto-clear powered by WorkManager (`MidnightClearWorker`) plus an on-resume `MidnightResetPolicy` safety net and one-tap session **Undo** recovery.
- **Custom Adaptive & Floating Note Icons**: Material You adaptive launcher icon (`ic_launcher` + monochrome) and dedicated circular floating-note bubble badge (`ic_floating_note_badge`).

## Build & Verification
```bash
JAVA_HOME=/opt/homebrew/Cellar/openjdk@17/17.0.20/libexec/openjdk.jdk/Contents/Home \
  ./gradlew ktlintCheck testDebugUnitTest assembleDebug --no-daemon
```

## License

Copyright (c) 2026 Shahar Zohar — Licensed under the **MIT License**. See [LICENSE](LICENSE) for details.

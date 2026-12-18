# AutoLock

An Android app for user-controlled WhatsApp usage limits and printed QR-key unlocking.

## Stack
- Kotlin
- Jetpack Compose
- Android Accessibility Service (explicitly enabled by the user)
- Local-only credential verification (planned)

## Current status: Phase 1
- Android Gradle project foundation
- Dark Compose dashboard
- Accessibility service declaration restricted to WhatsApp foreground-window events
- No screen-content retrieval or network transmission

## Build
Open this repository in Android Studio and let Gradle sync. The project uses JDK 17 and Android SDK 35.

The Gradle wrapper is not included yet. If building from a machine with Gradle installed, run:

```bash
gradle wrapper --gradle-version 8.11.1
./gradlew assembleDebug
```

## Roadmap
1. Project foundation
2. Usage timer and persistent state
3. Visible, user-controlled blocking experience
4. Printed QR key generation and scanning
5. Recovery and security testing

AutoLock is not yet enforcing app restrictions. The current accessibility service only observes WhatsApp foreground events after the user enables it in Android Settings.

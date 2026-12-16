# Life OS

A free, offline-first Android app that manages daily life in one place:
family health and medicines, smart scanning of bills and prescriptions,
assets and documents, private chat and calls, and an offline AI assistant.
The whole app is themed by the user's profession.

- Product: [`docs/PRD.md`](docs/PRD.md)
- Architecture: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- Backlog: [`docs/BACKLOG.md`](docs/BACKLOG.md) · Progress: [`docs/PROGRESS.md`](docs/PROGRESS.md)
- Design screens: [`docs/design/`](docs/design/)

## Build

Requires JDK 17+ and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
Every push also builds it on GitHub Actions; download it from the run's artifacts.

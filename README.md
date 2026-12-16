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

## Screenshots

Drawn automatically by the screenshot tests (`./gradlew recordRoborazziDebug`), so they always match the code.

| Home · Doctor | Home · Engineer | Home · Homemaker | Health | Life AI |
|---|---|---|---|---|
| ![](docs/screenshots/home_doctor.png) | ![](docs/screenshots/home_engineer.png) | ![](docs/screenshots/home_homemaker.png) | ![](docs/screenshots/health.png) | ![](docs/screenshots/assistant.png) |

| Home · Student | Home · Business | Home · Teacher | Home · Other | Profile | Settings |
|---|---|---|---|---|---|
| ![](docs/screenshots/home_student.png) | ![](docs/screenshots/home_business.png) | ![](docs/screenshots/home_teacher.png) | ![](docs/screenshots/home_other.png) | ![](docs/screenshots/onboarding.png) | ![](docs/screenshots/settings.png) |

| Medical record | Record viewer | Vitals · sugar | Vitals · BP | Appointments | Vaccinations | Emergency |
|---|---|---|---|---|---|---|
| ![](docs/screenshots/records.png) | ![](docs/screenshots/record_viewer.png) | ![](docs/screenshots/vitals_sugar.png) | ![](docs/screenshots/vitals_bp.png) | ![](docs/screenshots/appointments.png) | ![](docs/screenshots/vaccines.png) | ![](docs/screenshots/emergency.png) |

| Scan · camera | Scan · corners | Scan · bill fields | Scan · prescription | Scan · review |
|---|---|---|---|---|
| ![](docs/screenshots/scan_camera.png) | ![](docs/screenshots/scan_crop.png) | ![](docs/screenshots/scan_page.png) | ![](docs/screenshots/scan_prescription.png) | ![](docs/screenshots/scan_review.png) |

| Things | Asset | Add asset | Bills | Bill | Add bill |
|---|---|---|---|---|---|
| ![](docs/screenshots/things.png) | ![](docs/screenshots/asset.png) | ![](docs/screenshots/asset_edit.png) | ![](docs/screenshots/things_bills.png) | ![](docs/screenshots/bill.png) | ![](docs/screenshots/bill_edit.png) |

| Documents | Document | Add document | Money | Add expense | Worth |
|---|---|---|---|---|---|
| ![](docs/screenshots/things_docs.png) | ![](docs/screenshots/document.png) | ![](docs/screenshots/document_edit.png) | ![](docs/screenshots/money.png) | ![](docs/screenshots/money_edit.png) | ![](docs/screenshots/worth.png) |

App icon and splash: ![](docs/screenshots/app_icon.png)

More in [`docs/screenshots/`](docs/screenshots/).

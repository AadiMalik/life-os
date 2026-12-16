# Turning on sign-in (email + Google)

Sign-in uses Firebase Authentication. It is free for email/password and Google.
The app builds and works without it; the Account screen then says "Not set up yet".

1. Open https://console.firebase.google.com and create a project (any name, e.g. "Life OS").
   Google Analytics is not needed.
2. Add an **Android app**:
   - Package name: `com.lifeos.app`
   - Debug signing certificate SHA-1 (every build uses this fixed key, `app/debug.keystore`):
     `C9:E0:55:70:20:FA:35:00:07:65:34:00:99:D8:B1:82:36:C1:74:86`
   - Optionally also add the SHA-256:
     `DA:58:11:F8:AB:04:F6:B8:8D:9B:D2:00:E1:F9:C6:74:91:93:36:7E:57:B6:89:3D:DA:D1:40:52:8A:E1:3C:2D`
3. Download **google-services.json** and put it in the repository at
   `app/google-services.json` (on GitHub: open the `app` folder → Add file → Upload files).
4. In Firebase: **Build → Authentication → Get started → Sign-in method**, enable
   **Email/Password** and **Google** (choose a support email).
5. The next build turns sign-in on automatically.

Notes
- `google-services.json` identifies the app; it is not a password. Firebase
  security comes from the SHA-1 restriction and Firebase rules.
- The release build will use a separate private key later; its SHA-1 must be
  added in Firebase too (tracked in the backlog).

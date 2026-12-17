# Signed release builds (owner steps, once)

Every push to `main` already publishes a debug APK. To also get a **signed release APK and
AAB** (the AAB is what Google Play takes), make a release key once and give it to GitHub as
secrets. The key never goes into the repository.

## 1. Make the key (on your computer, needs Java)

```bash
keytool -genkeypair -v -keystore life-os-release.jks -alias lifeos -keyalg RSA -keysize 4096 -validity 10000
```

Choose a strong password. **Keep `life-os-release.jks` and the password safe (two copies).**
If it is lost, updates to the Play app can only continue through Play App Signing's key reset.

## 2. Add four secrets on GitHub

Repository → Settings → Secrets and variables → Actions → New repository secret:

| Name | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | output of `base64 -w0 life-os-release.jks` (macOS: `base64 -i life-os-release.jks`) |
| `RELEASE_STORE_PASSWORD` | the keystore password |
| `RELEASE_KEY_ALIAS` | `lifeos` |
| `RELEASE_KEY_PASSWORD` | the key password (same as the store password if you pressed Enter) |

The next push to `main` runs the **release** job: `life-os-N.apk` (signed) and `life-os-N.aab`
are added to that build's GitHub release and kept as a workflow artifact.

## 3. Google sign-in with the release key

Open the release job's log, step "Name the files and print the key's SHA-1", and copy the
`SHA1:` line. Add it in Firebase console → Project settings → your Android app → Add fingerprint.
If you upload to Play with **Play App Signing**, also add the **app signing key** SHA-1 from
Play Console → Setup → App integrity. Then download the new `google-services.json` and
replace `app/google-services.json`.

## Version numbers

CI sets `versionCode` to the workflow run number and `versionName` to `0.9.<run>`, so each
build installs over the previous one and Play always sees a higher number.

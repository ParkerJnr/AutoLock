# AutoLock

AutoLock is an Android app for setting a daily WhatsApp allowance and using a printed QR key to reset the allowance after it runs out.

## Features

- Set a daily WhatsApp allowance from 15 minutes to 8 hours.
- Count usage while WhatsApp is the foreground app.
- Save the allowance and usage locally on the phone.
- Show a full-screen lock overlay when the daily allowance reaches zero.
- Generate a QR unlock key, print it through Android's print service, and scan it with the phone camera.
- Store only a SHA-256 hash of the QR secret; the secret is not saved in app preferences.
- No account or remote analytics service is used by the app.

## Android permissions and setup

AutoLock uses an Accessibility Service because ordinary Android apps cannot reliably detect another app's foreground state or display an accessibility overlay over it.

1. Install AutoLock.
2. Open AutoLock and choose the daily allowance.
3. Tap **Enable AutoLock monitoring**.
4. In Android Accessibility settings, enable AutoLock.
5. Return to AutoLock, create a QR key, and print it.

The service listens for window changes to identify whether WhatsApp is foreground. It does not read message text, inspect screen contents, or click WhatsApp controls.

## QR key security

The printed QR is a reusable physical key. Anyone who gets a photo or copy of it can redeem it. Creating a replacement key invalidates the old key on this installation. Keep the print private. The key is stored locally as a hash; there is no cloud recovery.

## Build and release signing

Every push to `main` starts the **Build AutoLock APK** workflow. Releases are built as signed release APKs. The same permanent Android release keystore must be used for every version distributed to users. Losing or replacing that keystore prevents in-place updates for existing installations.

The private keystore is not stored in this repository. GitHub Actions reads these repository secrets:

- `AUTOLOCK_KEYSTORE_BASE64`: the keystore file encoded as one Base64 string.
- `AUTOLOCK_STORE_PASSWORD`: the keystore password.
- `AUTOLOCK_KEY_ALIAS`: the key alias inside the keystore.
- `AUTOLOCK_KEY_PASSWORD`: the key password.

Never commit the keystore, passwords, or their Base64 contents. Keep an encrypted offline backup of the original keystore and its passwords. Do not regenerate it for future builds.

After adding all four secrets in **Settings → Secrets and variables → Actions → New repository secret**, push to `main` or run the workflow manually. The workflow deliberately fails instead of publishing an unsigned or debug-signed release if a required secret is missing.

## Important limitations

- Android/OEM battery management can stop background accessibility services; test behavior on target phones.
- Usage is tracked while the accessibility service is active and receiving foreground-window events. It is not a tamper-proof parental-control system.
- A static printed QR can be copied. It is intended as a physical reminder/key, not an uncopyable security token.
- Uninstalling AutoLock or clearing its app data removes the locally stored settings and QR verifier.

## Project

- Package: `com.parker.autolock`
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Kotlin + Jetpack Compose

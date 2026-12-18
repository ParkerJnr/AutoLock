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

## Build and temporary signing

Every push to `main` starts the **Build AutoLock APK** workflow. It builds a debug APK and publishes it as a GitHub Release.

GitHub Actions currently reuses a debug signing keystore through its Actions cache. This is a temporary phone-only arrangement, not a permanent production signing system. GitHub may evict caches, and losing the signing key can prevent users from installing updates over an existing copy. Before broad public distribution, replace this with a permanent release keystore stored securely in GitHub Actions secrets and backed up offline.

Do not publish a build if the signing-key cache has unexpectedly been lost or regenerated after users have installed a previous release. Verify signing continuity before distributing updates.

## Important limitations

- This is currently a debug-signed build, not a Play Store release.
- Android/OEM battery management can stop background accessibility services; test behavior on target phones.
- Usage is tracked while the accessibility service is active and receiving foreground-window events. It is not a tamper-proof parental-control system.
- A static printed QR can be copied. It is intended as a physical reminder/key, not an uncopyable security token.
- Uninstalling AutoLock or clearing its app data removes the locally stored settings and QR verifier.

## Project

- Package: `com.parker.autolock`
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Kotlin + Jetpack Compose

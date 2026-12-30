# Changelog

## Unreleased

### Fixed

- `availability()` completes when the platform call fails. The PHP side used to decode the
  failure message as a wire map, so the callback never ran and the app got a "Wire payload is
  truncated." error instead. A failure now completes with `Unavailable`.

### Documentation

- README: the PAM Native row of the requirements table says 1.46.0 to < 2.0.0, the range of
  `pam-native.plugin.json`. It said 0.8.0 to < 2.0.0, so a project on an older core read that the
  plugin was compatible and Composer and `pam` refused it (push-in/pam-team#147).

## 0.3.1 - 2026-12-10

### Fixed

- Android 9-13: Health Connect was always unavailable. There, Health Connect is the separate
  `com.google.android.apps.healthdata` app, and package visibility hid it from the app, so `availability` said
  unavailable and `read`, `write`, `needsAuthorization` and the `requestAuthorization()` answer failed with
  "Service not available". The plugin's manifest now queries that package, as the Health Connect guide asks.

## 0.3.0 - 2026-12-10

### Changed

- Android: the plugin no longer declares any health data permission. It declared all 10 (`READ_`/`WRITE_` of steps,
  heart rate, weight, active calories and sleep) in every app, and Google Play's health permissions policy says an
  app must not request data types it does not need; each declared type also goes into the Play Console's Health apps
  declaration. The app now lists the permissions of the types it uses in `android.permissions` (table in the README).
- Android: `requestAuthorization()` answers when the Health Connect screen closes, through the PAM Native activity's
  result. `$granted` is `true` only when every requested type was granted, and a third callback argument,
  `HealthAuthorization`, lists the requested types the user granted. It used to answer `true` as soon as the screen
  was started, before the user decided.
- Android 14 and later: `requestAuthorization()` opens Health Connect's permission screen. It failed whenever a
  requested type was not granted yet: health permissions are runtime permissions there, and the plugin started the
  permission contract's intent, which only an `ActivityResultRegistry` can start (`ActivityNotFoundException`). The
  plugin now requests them through the PAM Native activity, which hands them to Health Connect.
- Android: requesting a type the app does not declare fails before the screen opens, with a `configuration:` error
  naming the lines to add to `pam-native.json`.
- Android: the plugin provides the privacy policy screen Health Connect requires before it shows its permission
  screen (`ACTION_SHOW_PERMISSIONS_RATIONALE`, and `VIEW_PERMISSION_USAGE` with the `HEALTH_PERMISSIONS` category from
  Android 14). It opens in the browser the https URL registered with the new `Health::privacyPolicy()`; Android's
  `requestAuthorization()` fails with `HealthError::Configuration` until one is registered.
- `HealthError` (`Configuration`, `Platform`) reads the `"<code>: <detail>"` failures, like `LocationError`.
- Requires PAM Native 1.46 or later (`pushinbr/pam-native` `^1.46`, plugin `minimum` `1.46.0`): the authorization goes
  through the core's `ActivityResultHost` and `PermissionHost.requestPamPermissionsAgain()`, which 1.46 introduced.
  Composer keeps older apps on 0.2.x.
- The Android module has a standalone Gradle harness (`android/`) for compiling, linting and its JVM and
  instrumented tests. `.github/scripts/run-instrumented-tests.sh` runs the instrumented ones on a device with nothing
  granted at install (Gradle's `connectedDebugAndroidTest` grants every declared permission).

### Upgrading

1. Add the permissions of the types the app requests to `android.permissions` in `pam-native.json` (README,
   "Permissions and requirements"). Without them `requestAuthorization()` fails with a `configuration:` error.
2. Call `$health->privacyPolicy('https://…')` at boot; on Android `requestAuthorization()` fails until it is set.
3. On Android, `$granted` now means the user granted every requested type. Code that read it as "the screen opened"
   gets `false` after a denial or a partial grant; use the third argument for the granted types.
4. Update `pushinbr/pam-native` to 1.46 or later first.
5. iOS does not change.

## 0.1.2 - 2026-08-24

- Expand the plugin contract through the complete pre-1.0 PAM Native line.

## 0.1.1 - 2026-08-24

- Certify PAM Native 0.9.1 while preserving the supported 0.8 line.

## 0.1.0 - 2026-08-01

- Initial public release of the documented PAM Native package contract.
- Add bounded input validation, sequential integer protocol enums, automated
  package tests, and PHP 8.4/8.5 continuous integration.

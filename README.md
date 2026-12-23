<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/banner-dark.svg">
  <img src=".github/assets/banner-light.svg" width="880" alt="pam-native-health: Health Connect and HealthKit authorization, reads and writes for PAM Native.">
</picture>

**One strict PHP contract for Health Connect and HealthKit.**<br>
Request scoped authorization and read or write health records through privacy-conscious, lifecycle-safe native operations.

[![Packagist](https://img.shields.io/packagist/v/pushinbr/pam-native-health?label=packagist&color=f53003)](https://packagist.org/packages/pushinbr/pam-native-health)
[![Latest release](https://img.shields.io/github/v/release/push-in/pam-native-health?label=release&color=e3a008)](https://github.com/push-in/pam-native-health/releases/latest)
![PHP 8.5](https://img.shields.io/badge/php-8.5-777bb4)
[![CI](https://img.shields.io/github/actions/workflow/status/push-in/pam-native-health/ci.yml?branch=main&label=ci)](https://github.com/push-in/pam-native-health/actions/workflows/ci.yml)
[![License](https://img.shields.io/github/license/push-in/pam-native-health?color=1f6feb)](LICENSE)

[Install](#install) · [Quick example](#quick-example) · [Platforms](#platform-support) · [Permissions](#requirements) · [Reference](docs/reference.md) · [Issues](https://github.com/push-in/pam-native-health/issues)

</div>

<a id="install"></a>
## <picture><img src=".github/assets/icons/terminal.svg" width="22" height="22" alt=""></picture> Install

Inside a PAM Native project, add only this capability:

```sh
pam composer require pushinbr/pam-native-health
pam doctor --fix
```

PAM Native autolinks Health Connect on Android and HealthKit, usage descriptions, and entitlements on iOS. The application still controls when the system authorization UI appears.

New to PAM? Create a project with `pam init my-app --template native` (see the [PAM Native overview](https://pamphp.com/native/overview/)), then come back here.

<a id="quick-example"></a>
## <picture><img src=".github/assets/icons/code.svg" width="22" height="22" alt=""></picture> Quick example

```php
use Pam\Native\Health\Health;
use Pam\Native\Health\HealthAuthorization;
use Pam\Native\Health\HealthDataType;

$health = new Health();
// Once, at boot: Health Connect links to it from its permission screen (Android needs it first).
$health->privacyPolicy('https://example.com/privacy');
$types = [HealthDataType::Steps, HealthDataType::HeartRate];

$health->requestAuthorization($types, [], function (bool $granted, ?string $error, ?HealthAuthorization $authorization) use ($health): void {
    // Android answers when the Health Connect screen closes; $authorization lists the granted types.
    if (!$granted) {
        return;
    }

    $health->read(
        HealthDataType::Steps,
        (time() - 86400) * 1000,
        time() * 1000,
        fn (array $samples) => renderDailySteps($samples),
    );
});
```

Supported typed data: steps, heart rate, weight, active calories and sleep. On Android, `$granted` is `true` only when the user granted every requested type, and `$authorization` lists the requested types they granted. HealthKit intentionally does not reveal denied read access: on iOS `$granted` is `true` once the sheet closes, `$authorization` is `null`, and `needsAuthorization()` tells whether to ask again. Empty reads may mean no data or no accessible data.

<a id="platform-support"></a>
## <picture><img src=".github/assets/icons/grid.svg" width="22" height="22" alt=""></picture> Platform support

| Platform | Support | Notes |
| --- | --- | --- |
| Android | API 26+ | Health Connect client 1.1.0 |
| iOS | 15.0+ | HealthKit, with entitlements |
| PAM Native | 1.46.0 to < 2.0.0 | From `pam-native.plugin.json`; PHP 8.5+ |

<a id="requirements"></a>
## <picture><img src=".github/assets/icons/shield.svg" width="22" height="22" alt=""></picture> Permissions and requirements

| Platform | Declared by the plugin |
| --- | --- |
| Android | No health data permission: the app declares the types it uses (below) |
| iOS | `NSHealthShareUsageDescription` ("Allow this app to read the health data you choose."), `NSHealthUpdateUsageDescription` ("Allow this app to save health data you choose."), HealthKit entitlement (`ios/App.entitlements`) |

Authorization is granular and requested only for the enum types the app supplies. Treat all health data as sensitive, minimize retention, and never log samples by default.

**Android: declare the data types the app uses.** Google Play's [health permissions policy](https://support.google.com/googleplay/android-developer/answer/12991134) says an app that does not need a data type must not request it, and every declared type goes into the app's Health apps declaration in the Play Console. The plugin therefore declares none: list exactly the permissions the app requests in `android.permissions` of `pam-native.json`.

| `HealthDataType` | Read (`requestAuthorization($read, …)`) | Write (`requestAuthorization(…, $write, …)`) |
| --- | --- | --- |
| `Steps` | `android.permission.health.READ_STEPS` | `android.permission.health.WRITE_STEPS` |
| `HeartRate` | `android.permission.health.READ_HEART_RATE` | `android.permission.health.WRITE_HEART_RATE` |
| `Weight` | `android.permission.health.READ_WEIGHT` | `android.permission.health.WRITE_WEIGHT` |
| `ActiveCalories` | `android.permission.health.READ_ACTIVE_CALORIES_BURNED` | `android.permission.health.WRITE_ACTIVE_CALORIES_BURNED` |
| `Sleep` | `android.permission.health.READ_SLEEP` | `android.permission.health.WRITE_SLEEP` |

```json
{
    "android": {
        "permissions": [
            "android.permission.health.READ_STEPS",
            "android.permission.health.READ_HEART_RATE"
        ]
    }
}
```

Requesting a type the app does not declare fails before the Health Connect screen opens, with `$error` naming the lines to add (`configuration: the app does not declare …`, `HealthError::Configuration`).

**Android: privacy policy.** Health Connect shows its permission screen only to an app with a privacy policy screen, and links to it from that screen and from its settings. The plugin provides the screen: it opens in the browser the https URL the app registers with `privacyPolicy()`, which is kept on the device. Call `privacyPolicy()` at boot; until a URL is registered, `requestAuthorization()` fails with `HealthError::Configuration` before the screen opens. iOS has no such screen and accepts the call.

Failures reach `$error` as `"<code>: <detail>"`; `HealthError::fromFailure($error)` returns `HealthError::Configuration` for a setup mistake (a type missing from `android.permissions`, no privacy policy) and `HealthError::Platform` otherwise.

<a id="what-you-can-build"></a>
## <picture><img src=".github/assets/icons/sparkle.svg" width="22" height="22" alt=""></picture> What you can build

- Fitness and recovery applications
- Connected wellness devices and dashboards
- User-consented health data synchronization

| | |
| --- | --- |
| **Native path** | Health Connect · HealthKit |
| **Application model** | Composer package + generated native integration |
| **Design rule** | Independent module; no feed, vertical, or application template bundled |

| API | Responsibility |
| --- | --- |
| `Health` | Check availability, request authorization, read, and write samples. |
| `HealthDataType` | Typed steps, heart rate, weight, calories, and sleep identifiers. |
| `HealthSample` | Normalized timestamped health value. |
| `HealthAvailability` | Typed platform availability result. |

<a id="production-checklist"></a>
## <picture><img src=".github/assets/icons/shield.svg" width="22" height="22" alt=""></picture> Production checklist

- Request only the data types required by the current feature.
- Explain the value before opening the operating-system permission sheet.
- Minimize retention and exclude health values from logs and analytics.
- Run `pam doctor`, `pam test`, and a signed release build on every supported platform.
- Exercise denial, cancellation, backgrounding, process restart, and offline behavior on physical devices before release.

Platform SDKs, credentials, entitlements, physical hardware, and store configuration remain application responsibilities. Report security vulnerabilities through GitHub private vulnerability reporting, not a public issue.

<a id="docs"></a>
## <picture><img src=".github/assets/icons/book.svg" width="22" height="22" alt=""></picture> Docs

- [Reference](docs/reference.md): install details, API guide, troubleshooting
- [PAM Native overview](https://pamphp.com/native/overview/)
- [Plugin and native capability model](https://pamphp.com/native/plugins/)
- [Changelog](CHANGELOG.md)
- [Report an issue](https://github.com/push-in/pam-native-health/issues)

<a id="pam-ecosystem"></a>
## <picture><img src=".github/assets/icons/plug.svg" width="22" height="22" alt=""></picture> Part of the PAM ecosystem

<p align="center"><picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/assets/pam-wordmark-dark.svg">
  <img src=".github/assets/pam-wordmark-light.svg" height="56" alt="PAM">
</picture></p>

PAM runs PHP natively on servers, desktops and phones. This repository is one piece of it.

| [**PAM**](https://github.com/push-in/pam) | [**PAM Desktop**](https://github.com/push-in/pam-desktop) | [**PAM Native**](https://github.com/push-in/pam-native) | [**Ecosystem**](https://github.com/push-in/pam#ecosystem) |
| --- | --- | --- | --- |
| the runtime and CLI | native desktop apps in PHP | native Android and iOS apps in PHP | every official package and plugin |

<sub>Docs: [pamphp.com](https://pamphp.com/introduction/) · [Issues](https://github.com/push-in/pam-native-health/issues)</sub>

<p align="center"><sub><a href="LICENSE">Apache License 2.0</a> · Made in Brazil by Pushin</sub></p>

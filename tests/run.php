<?php

declare(strict_types=1);

use Pam\Native\Health\Health;
use Pam\Native\Health\HealthAuthorization;
use Pam\Native\Health\HealthAvailability;
use Pam\Native\Health\HealthDataType;
use Pam\Native\Health\HealthError;
use Pam\Native\Health\HealthSample;
use Pam\Native\Internal\Runtime;
use Pam\Native\Internal\Wire;
use Pam\Native\ModuleResultStatus;

require __DIR__.'/harness.php';

$assert(array_map(static fn (HealthDataType $type) => $type->value, HealthDataType::cases()) === [1, 2, 3, 4, 5], 'HealthDataType wire values changed.');
try {
    new HealthSample('x', HealthDataType::Steps, NAN, 1, 0);
    $assert(false, 'HealthSample must reject a non-finite value.');
} catch (InvalidArgumentException) {
    $assert(true, 'HealthSample rejects a non-finite value.');
}

$health = new Health();

// authorize: the payload names the types; the answer comes when the screen closes.
$answer = null;
$request = $health->requestAuthorization(
    [HealthDataType::Steps, HealthDataType::HeartRate],
    [HealthDataType::Steps],
    static function (bool $granted, ?string $error, ?HealthAuthorization $authorization = null) use (&$answer): void {
        $answer = [$granted, $error, $authorization];
    },
);
$call = $lastCall();
$assert(
    $call['module'] === 'health' && $call['method'] === 'authorize'
        && Wire::decodeMap($call['payload']) === ['read' => '[1,2]', 'write' => '[1]'],
    'requestAuthorization must send the requested read and write types.',
);
$assert($answer === null, 'requestAuthorization must not answer before the native side does.');

// Android, the user granted only part of it.
Runtime::dispatchModuleResult($request, ModuleResultStatus::Success->value, Wire::map(['read' => '[1]', 'write' => '[1]']));
$assert(
    is_array($answer) && $answer[0] === false && $answer[1] === null
        && $answer[2] instanceof HealthAuthorization
        && $answer[2]->read === [HealthDataType::Steps] && $answer[2]->write === [HealthDataType::Steps],
    'A partial grant must answer granted=false with the types the user granted.',
);

// Android, the user denied everything.
$answer = null;
$request = $health->requestAuthorization([HealthDataType::Weight], [], static function (bool $granted, ?string $error, ?HealthAuthorization $authorization = null) use (&$answer): void {
    $answer = [$granted, $error, $authorization];
});
Runtime::dispatchModuleResult($request, ModuleResultStatus::Success->value, Wire::map(['read' => '[]', 'write' => '[]']));
$assert(
    is_array($answer) && $answer[0] === false && $answer[1] === null
        && $answer[2] instanceof HealthAuthorization && $answer[2]->read === [] && $answer[2]->write === [],
    'A denial must answer granted=false with no granted types, not an error.',
);

// Android, everything granted.
$answer = null;
$request = $health->requestAuthorization([HealthDataType::Sleep], [HealthDataType::Weight], static function (bool $granted, ?string $error, ?HealthAuthorization $authorization = null) use (&$answer): void {
    $answer = [$granted, $error, $authorization];
});
Runtime::dispatchModuleResult($request, ModuleResultStatus::Success->value, Wire::map(['read' => '[5]', 'write' => '[3]']));
$assert(is_array($answer) && $answer[0] === true && $answer[2]?->covers([HealthDataType::Sleep], [HealthDataType::Weight]) === true, 'A full grant must answer granted=true.');

// Android, a type the app does not declare: the configuration error reaches $error.
$answer = null;
$message = 'configuration: the app does not declare android.permission.health.READ_STEPS: add it to "android.permissions" in pam-native.json';
$request = $health->requestAuthorization([HealthDataType::Steps], [], static function (bool $granted, ?string $error, ?HealthAuthorization $authorization = null) use (&$answer): void {
    $answer = [$granted, $error, $authorization];
});
Runtime::dispatchModuleResult($request, ModuleResultStatus::Failure->value, $message);
$assert($answer === [false, $message, null], 'The configuration error must reach the callback.');

// A failed availability() completes once with Unavailable: the failure is the
// platform's message, not a wire map. App::onError() sees what a callback
// throws; the render after a dispatch fails here only because no app is booted.
$errors = [];
Pam\Native\App::onError(static function (mixed $error) use (&$errors): void {
    if (!$error instanceof LogicException || $error->getMessage() !== 'Pam Native has not been booted.') {
        $errors[] = $error;
    }
});
foreach ([
    [ModuleResultStatus::Failure, 'Health Connect is not installed.', [HealthAvailability::Unavailable]],
    [ModuleResultStatus::Success, Wire::map(['availability' => HealthAvailability::Available->value]), [HealthAvailability::Available]],
] as [$status, $payload, $expected]) {
    $answers = [];
    $request = $health->availability(static function (HealthAvailability $availability) use (&$answers): void {
        $answers[] = $availability;
    });
    Runtime::dispatchModuleResult($request, $status->value, $payload);
    $assert($answers === $expected, "availability() on {$status->name} must complete once with {$expected[0]->name}.");
}
$assert($errors === [], 'A failed availability() must not reach App::onError().');

// iOS answers with no types: HealthKit hides read denials, so the sheet closing is the answer.
$answer = null;
$request = $health->requestAuthorization([HealthDataType::Steps], [], static function (bool $granted, ?string $error, ?HealthAuthorization $authorization = null) use (&$answer): void {
    $answer = [$granted, $error, $authorization];
});
Runtime::dispatchModuleResult($request, ModuleResultStatus::Success->value, Wire::map([]));
$assert($answer === [true, null, null], 'iOS must keep answering granted=true with no authorization.');

// Callbacks written for 0.2 (two parameters) keep working.
$legacy = null;
$request = $health->requestAuthorization([HealthDataType::Steps], [], static function (bool $granted, ?string $error) use (&$legacy): void {
    $legacy = [$granted, $error];
});
Runtime::dispatchModuleResult($request, ModuleResultStatus::Success->value, Wire::map(['read' => '[]', 'write' => '[]']));
$assert($legacy === [false, null], 'A two-parameter callback must still be called.');

// privacyPolicy(): https only, validated before the native call; the answer reaches the optional callback.
$saved = null;
$request = $health->privacyPolicy('https://example.com/privacy', static function (bool $ok, ?string $error) use (&$saved): void {
    $saved = [$ok, $error];
});
$call = $lastCall();
$assert($call['method'] === 'privacyPolicy' && Wire::decodeMap($call['payload']) === ['url' => 'https://example.com/privacy'], 'privacyPolicy must send the URL.');
Runtime::dispatchModuleResult($request, ModuleResultStatus::Success->value, Wire::map([]));
$assert($saved === [true, null], 'privacyPolicy must report the native answer.');
$health->privacyPolicy('https://example.com/privacy');
$assert($lastCall()['method'] === 'privacyPolicy', 'privacyPolicy works without a callback.');
foreach (['http://example.com/privacy', 'https:///nohost', 'javascript:alert(1)', '', 'https://example.com/'.str_repeat('a', 2048), 'example.com/privacy'] as $bad) {
    TestDiagnostics::$moduleCall = null;
    try {
        $health->privacyPolicy($bad);
        $assert(false, "privacyPolicy({$bad}) must be refused.");
    } catch (InvalidArgumentException) {
        $assert(TestDiagnostics::$moduleCall === null, 'A refused privacy policy must not reach the native side.');
    }
}

// HealthError reads the "<code>: <detail>" failures.
$missing = "configuration: call Health::privacyPolicy('https://…') before requestAuthorization(): Health Connect opens the app's privacy policy from its permission screen";
$assert(HealthError::fromFailure($missing) === HealthError::Configuration && str_starts_with(HealthError::detail($missing), 'call Health::privacyPolicy('), 'A configuration failure maps to HealthError::Configuration.');
$assert(HealthError::fromFailure('Health authorization requires the PAM Native activity.') === HealthError::Platform && HealthError::detail('x') === 'x', 'Other failures map to HealthError::Platform.');

// Unknown wire values from a newer native side are ignored, not fatal.
$assert(HealthAuthorization::decodeTypes('[1,99,"2"]') === [HealthDataType::Steps] && HealthAuthorization::decodeTypes('nope') === [], 'decodeTypes must keep only known integer types.');

// Android permissions: the plugin declares no health data type; the app lists the ones it uses.
$plugin = json_decode((string) file_get_contents(dirname(__DIR__).'/pam-native.plugin.json'), true, flags: JSON_THROW_ON_ERROR);
$pluginHealth = array_filter($plugin['android']['permissions'] ?? [], static fn (string $p) => str_starts_with($p, 'android.permission.health.'));
$assert($pluginHealth === [], 'pam-native.plugin.json must not declare health permissions: '.implode(', ', $pluginHealth));
$manifest = new DOMDocument();
$manifest->load(dirname(__DIR__).'/android/src/main/AndroidManifest.xml');
$aarHealth = [];
foreach ($manifest->getElementsByTagName('uses-permission') as $element) {
    $name = $element->getAttributeNS('http://schemas.android.com/apk/res/android', 'name');
    if (str_starts_with($name, 'android.permission.health.')) {
        $aarHealth[] = $name;
    }
}
$assert($aarHealth === [], 'The AAR manifest must not declare health permissions: '.implode(', ', $aarHealth));

// Android 9-13: Health Connect is the separate com.google.android.apps.healthdata app, which package visibility
// hides unless the manifest queries it (the Health Connect "Get started" guide, step 3).
$queried = [];
foreach ($manifest->getElementsByTagName('queries') as $queries) {
    foreach ($queries->getElementsByTagName('package') as $package) {
        $queried[] = $package->getAttributeNS('http://schemas.android.com/apk/res/android', 'name');
    }
}
$assert(in_array('com.google.android.apps.healthdata', $queried, true), 'The AAR manifest must query com.google.android.apps.healthdata, or Health Connect is unavailable on Android 9-13.');

echo "PASS health authorization, types and samples validate\n";
echo "{$tests} tests, 0 failures\n";

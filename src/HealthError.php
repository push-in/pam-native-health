<?php

declare(strict_types=1);

namespace Pam\Native\Health;

/**
 * Why a health call failed. Native failures arrive as "<code>: <detail>" (for example
 * "configuration: the app does not declare android.permission.health.READ_STEPS: …"); the callbacks keep
 * receiving that string and fromFailure() turns it into this enum. The detail is English diagnostics for
 * the developer, not user copy.
 */
enum HealthError: int
{
    /**
     * The app is not set up for the request: a health type missing from `android.permissions`, or no
     * privacy policy registered with Health::privacyPolicy(). Fix the app; asking the user again does not help.
     */
    case Configuration = 1;
    /** Anything else the platform reported (Health Connect missing or outdated, no activity, a platform error). */
    case Platform = 2;

    public static function fromFailure(string $failure): self
    {
        return str_starts_with($failure, 'configuration:') ? self::Configuration : self::Platform;
    }

    /** The diagnostic text after the "configuration: " prefix (the whole string for other failures). */
    public static function detail(string $failure): string
    {
        return self::fromFailure($failure) === self::Configuration
            ? ltrim(substr($failure, strlen('configuration:')))
            : $failure;
    }
}

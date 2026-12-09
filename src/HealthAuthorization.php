<?php

declare(strict_types=1);

namespace Pam\Native\Health;

/**
 * The requested types the user granted when the Android authorization screen closed.
 *
 * iOS does not report it: HealthKit never reveals whether read access was denied.
 */
final readonly class HealthAuthorization
{
    /**
     * @param list<HealthDataType> $read
     * @param list<HealthDataType> $write
     */
    public function __construct(public array $read, public array $write)
    {
    }

    /**
     * @param list<HealthDataType> $read
     * @param list<HealthDataType> $write
     */
    public function covers(array $read, array $write): bool
    {
        foreach ($read as $type) {
            if (!in_array($type, $this->read, true)) {
                return false;
            }
        }
        foreach ($write as $type) {
            if (!in_array($type, $this->write, true)) {
                return false;
            }
        }

        return true;
    }

    /** @return list<HealthDataType> */
    public static function decodeTypes(mixed $json): array
    {
        $values = is_string($json) ? json_decode($json, true) : null;
        if (!is_array($values)) {
            return [];
        }
        $types = [];
        foreach ($values as $value) {
            $type = is_int($value) ? HealthDataType::tryFrom($value) : null;
            if ($type !== null) {
                $types[] = $type;
            }
        }

        return $types;
    }
}

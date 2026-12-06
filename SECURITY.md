# Security policy

## Supported versions

Only the latest release receives security fixes. The project is pre-1.0, so
fixes are shipped as new `0.x` releases.

| Version | Supported |
| --- | --- |
| 0.1.x | Yes |

## Reporting a vulnerability

Do not open a public issue. Use GitHub's private vulnerability reporting:
<https://github.com/benyamin-git/lethe/security/advisories/new>.

Include the affected version, the platform, reproduction steps and any relevant
logs with tokens and personal data removed. You will get an acknowledgement as
soon as possible; a fix and a release follow once the report is confirmed.

## Scope

The app and the sync server both handle personal data. Reports about token
handling, path traversal in file sync, tag-write safety, backup archives,
brute-force protection or data loss are especially relevant.

The app deliberately contains no telemetry, analytics or crash-reporting SDK.
Unexpected network traffic is a security bug.

## Disclosure

Please allow time for a fix before publishing details. Credit is given in the
release notes unless you prefer to stay anonymous.

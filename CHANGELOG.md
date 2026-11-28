# Changelog

## 2.1 — 2026-11-28

- Renamed the app to Amphetamine.
- New adaptive icon: orange gradient with an amber capsule, plus a monochrome icon.
- One-time root bootstrap enables the watcher, grants the timeout fallback and whitelists the app
  from battery optimization.
- Root bootstrap retries automatically if Android resets the watcher.
- Added optional system-timeout fallback in Advanced.
- 5-second release grace, screen-off handling, and filtering for keyboards, system dialogs and the
  notification shade.
- No internet permission.

## 2.0

- Root-only setup replacing the manual Accessibility toggle.
- App picker, live status, wake lock and 5-second grace period.

## 1.0

- Initial accessibility-service build with manual setup.

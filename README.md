<p align="center">
  <img src="docs/icon.png" width="120" alt="Amphetamine icon" />
</p>

<h1 align="center">Amphetamine</h1>

<p align="center">
  Keeps the screen awake while the apps you choose are open.<br />
  Root-only &middot; Android 8+ &middot; developed on LineageOS 22 / Android 15
</p>

<p align="center">
  <a href="https://github.com/youssefeghaly/amphetamineapp/releases/latest"><strong>Download the latest APK</strong></a>
</p>

---

Amphetamine is a small, local-only Android utility for rooted phones. Pick apps once; whenever one
of them comes to the foreground, Amphetamine holds a screen wake lock. Five seconds after you leave
it, the lock is released and your normal screen timeout is back.

It is built for people who use LineageOS's Caffeine tile but want the "infinity" state to follow
their apps automatically.

## Why root?

Android does not let one app observe which app is in the foreground without a special access. This
project deliberately avoids making you toggle Accessibility or WRITE_SETTINGS by hand:

1. On first launch it asks Magisk/KernelSU for superuser **once**.
2. Through that root shell it enables its own accessibility watcher, grants its settings access, and
   whitelists itself from battery optimization.
3. You never open Accessibility settings or see a permission dialog.

There is no notification and no background polling loop. The watcher is event-driven.

> Root is powerful. Review the setup commands in [How it works](#how-it-works) before granting
> access, and only install builds you trust.

## Features

- Per-app whitelist with search.
- Screen stays on indefinitely while a selected app is in front.
- 5-second grace period when leaving an app; switching between two selected apps does not flicker.
- Keyboards, permission dialogs, the notification shade, the volume panel and the share sheet do
  not count as leaving the app.
- Screen off releases the lock immediately; unlocking with the app still open re-arms it.
- Optional system-timeout fallback for ROMs that ignore screen wake locks.
- No internet permission. No analytics. No cloud.
- Silent operation: no persistent notification.

## Requirements

- A rooted device with Magisk or KernelSU.
- Android 8.0 or newer. The current build targets Android 15 (API 35) and was developed for
  LineageOS 22.
- ADB or a file manager for the initial install.

## Install

Download `Amphetamine-2.1.apk` from the [latest release](https://github.com/youssefeghaly/amphetamineapp/releases/latest)
and install it:

```sh
adb install -r Amphetamine-2.1.apk
```

The published APK is signed with a private release key. If you previously installed a
self-built version, uninstall it first; Android will not update across different signatures.

## First run

1. Open **Amphetamine**. Approve the Magisk/KernelSU prompt.
2. Tick the apps that should keep the screen on.
3. Leave **Automation** on.

If the card ever says **Root access needed** (for example after a ROM update), tap **Retry root
setup**. The same one-time bootstrap runs again.

Recommended: **Advanced &rarr; Battery optimization settings** &rarr; **Unrestricted**. The root
setup already whitelists the app, but ROMs differ.

## How it works

The watcher is an Android accessibility service, but it only subscribes to window-state changes and
cannot read screen content (`canRetrieveWindowContent=false`). Root enables it for you on first run.

The bootstrap runs roughly this, as root:

```sh
appops set com.youssef.caffeineauto ACCESS_RESTRICTED_SETTINGS allow
appops set com.youssef.caffeineauto WRITE_SETTINGS allow
settings put secure enabled_accessibility_services <existing>:com.youssef.caffeineauto/.WatchService
settings put secure accessibility_enabled 1
dumpsys deviceidle whitelist +com.youssef.caffeineauto
```

When a selected package receives a foreground window event:

- a `SCREEN_BRIGHT_WAKE_LOCK` is acquired with no timeout;
- a 5-second release timer starts when a non-selected app takes over;
- the timer is cancelled if a selected app returns;
- the lock is released immediately on screen-off, service stop, or pausing automation.

If the ROM ignores the wake lock, **Advanced &rarr; Also extend the system screen timeout** writes
`SCREEN_OFF_TIMEOUT` to "never" while active and restores the previous value afterwards.

## Build

Requirements: JDK 17+, Android SDK platform 35 and build-tools 35. The Gradle wrapper uses 8.11.1.

```sh
git clone https://github.com/youssefeghaly/amphetamineapp.git
cd amphetamineapp

# Point at your SDK (or use ANDROID_HOME)
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

./gradlew assembleRelease
```

Without a keystore the output is unsigned:

```
app/build/outputs/apk/release/app-release-unsigned.apk
```

To sign, copy `keystore.properties.example` to `keystore.properties`, create a keystore inside
`app/`, and rebuild. Both files are gitignored.

```sh
keytool -genkeypair -v -keystore app/amphetamine-release.jks -alias amphetamine \
  -keyalg RSA -keysize 2048 -validity 10000
```

## Project layout

```
app/src/main/java/com/youssef/caffeineauto/
  MainActivity.kt      app picker, live status, one-time root bootstrap
  RootManager.kt       runs the setup script through su
  WatchService.kt      accessibility watcher, 5s state machine, wake lock, timeout fallback
  Prefs.kt             local SharedPreferences only
  AmphetamineState.kt  in-process status shared with the UI
design/icon_preview.py renders docs/icon.png and docs/icon-preview.png
```

The application ID is `com.youssef.caffeineauto` (kept stable so updates install over earlier
builds); the public product name is Amphetamine.

## Limitations

- Only the top-most window counts. Split-screen with a selected app in the unfocused pane does not
  keep the screen on.
- Keeping an OLED screen on for hours risks burn-in.
- Third-party apps cannot press LineageOS's Caffeine tile or change its icon. Amphetamine holds its
  own wake lock; your manual Caffeine tile keeps working independently.
- `SCREEN_BRIGHT_WAKE_LOCK` is deprecated (but still functional) since API 17; the fallback exists
  for ROMs that suppress it.
- Tested on LineageOS 22. Other ROMs may hide or ignore parts of the setup.

## Changelog

See [CHANGELOG.md](CHANGELOG.md).

---

Not affiliated with LineageOS, Magisk or KernelSU. Use at your own risk.

# Einfach Start

A German-language home screen for one person on a Galaxy Tab S10 FE (Android 17). Everything works by tapping.

## Install on the tablet

1. Settings > About tablet > Software information: tap "Build number" 7 times, then enable USB debugging
   under Developer options. (If Samsung's Auto Blocker is on, switch it off first.)
2. `./gradlew assembleDebug`
3. `adb devices -l`, then `./setup.sh <serial>`. The script only talks to the device you name.
4. On the tablet: Alle Apps > hold "Für Helfer" for 2 seconds > set the town for the weather.
5. Install WhatsApp, ZDF and ARD Mediathek. Star the family members in Contacts:
   only starred contacts with WhatsApp appear under "Familie anrufen" (all of them if none is starred).
6. Pair the hearing aid once in Android's Bluetooth settings.

## ChatGPT

Install ChatGPT, sign in, allow the microphone, and switch off "Background conversations" in its voice
settings, so it stops listening when she goes home. The tile opens https://chatgpt.com/voice inside the app.

## Button bar, calls, live TV, TeamViewer

- `BarService` (accessibility service) lays our six buttons over Android's navigation bar in every app; in
  full-screen video the floating Start button appears instead. It cannot read other apps' content.
- `CallActivity` shows incoming calls full screen, using the call app's own answer/decline actions.
  Practise it under "Für Helfer" > "Anruf üben".
- "Fernsehen live" plays the public Das Erste and ZDF streams. If one moves, change its address in `TvScreen.kt`.
- `RemoteHelp` stays bound to TeamViewer Host so Android does not discard it. `setup.sh` sets PROJECT_MEDIA
  to allow, so connecting needs no confirmation. Run it again if TeamViewer is ever reinstalled.

## Good to know

- Tiles always open an app's start page (its old screens are closed first, except during a call), and video
  apps are paused on returning home. Android does not let an app shut down other apps; it frees memory itself.

- `targetSdk` must stay at 32. From 33 on, Android ignores apps that switch Bluetooth, so the app
  cannot go into the Play Store either.
- "Lautsprecher" turns Bluetooth off completely. A Bluetooth keyboard or mouse would disconnect too;
  a keyboard cover connected through the pogo pins is unaffected.
- System apps' notifications (updates, tips) are hidden by default; see "Nachrichten anzeigen von" in the settings.
- Weather comes from open-meteo.com; only the town's coordinates are sent.

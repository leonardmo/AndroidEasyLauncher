# Einfach Start

A German home screen for people who need an accessible one and do not swipe, drag or long-press. One app, two devices:
a tablet and a phone. Which layout is shown is data (`config/`), never a second code path or build.

## Where things are

| Path | What |
| --- | --- |
| `config/` | Default layouts, packed into the app as they are. `common.json`, then `phone.json` or `tablet.json` |
| `app/src/main/java/de/einfach/start/` | The app, one package (component names must stay stable, see below) |
| `Layout.kt`, `Config.kt` | Meaning of the config; loading, live reload, saving |
| `HomeScreen.kt`, `Ui.kt`, `Look.kt` | Home screen and tiles; shared building blocks; colours, font and surfaces |
| `Phone.kt`, `CallActivity.kt`, `PhoneScreens.kt`, `People.kt` | Calls: telephone, full-screen ringing, dial pad, contacts |
| `CallMenu.kt` | "Anrufen", the one calling page (favourites, all by first letter, list of the last calls with everybody once, search), the same for writing over WhatsApp, and the page of one person |
| `Video.kt`, `VideoCall.kt`, `VideoScreen.kt`, `VideoInfo.kt`, `Doorbell.kt` | Video calls of our own with the family's browser: ringing and calling; sound and picture (LiveKit); the page; what "Info" on the family's page shows; connection to `server/` and the keys |
| `Landline.kt`, `TalkScreen.kt` | Tablet as one more telephone on the landline (SIP, Linphone library); page during a call. `Phone` decides which way a call goes |
| `CallSound.kt`, `cpp/callsound.c`, `cpp/callclean.c` | Where a landline call plays and records: hearing aid over its music channel, microphone of the tablet |
| `Listen.kt`, `ListenScreen.kt`, `cpp/listen.c`, `cpp/rnnoise/` | "Zuhören": microphone of the tablet, cleaned by a small model (RNNoise), in the hearing aid; its page |
| `Search.kt`, `SearchScreen.kt` | The one search page (people, apps, films), typed or spoken; `SearchButton(Where.…)` leads there |
| `Mediathek.kt`, `TvScreen.kt` | Films and programmes of ARD, ZDF and regional channels; "Sendungen" (favourite programmes), live TV and player |
| `Guide.kt`, `GuideScreen.kt` | The page "Fernsehen" opens with, the programme: what is on, day by day, as in a printed magazine; from a past programme to its recording |
| `Internet.kt`, `InternetScreen.kt` | Google and websites inside the app: browser with its limits, articles as our own page (`assets/reader/`, Mozilla Readability, unchanged), reading aloud |
| `Ads.kt`, `assets/ads/` | The ad blocker of the browser: what is not loaded and what is hidden (lists made by `scripts/dev/ads/build.py`; run it again now and then) |
| `Chats.kt`, `WhatsApp.kt` | WhatsApp chats, read as home screen app; pressing its call and send buttons |
| `Agent.kt`, `Tools.kt` | The assistant: a language model that works with a list of tools until the wish is fulfilled; the list itself and its instructions |
| `Assistant.kt`, `Conversation.kt`, `AssistantScreen.kt` | "Sprechen": rules for the usual sentences (no model needed), connection to OpenRouter; one conversation; its page with answer and proposals, confirmation pages |
| `Protocol.kt` | What was asked and answered, word for word, kept 60 days on the device only: `scripts/log.sh <serial> assistant` |
| `Aloud.kt` | The voice of the assistant (speech model at OpenRouter, otherwise Android's) |
| `Dictation.kt`, `DictationUi.kt` | The one way of speaking: "Sprechen", think as long as you like, "Fertig", then text; its button and sign for our pages |
| `TypingService.kt`, `Words.kt`, `assets/words/` | The keyboard in all apps: "Sprechen" and large words above the keys (alone when a real keyboard is attached); what it suggests and learns (made by `scripts/dev/words/build.py`) |
| `Safe.kt`, `cpp/safe.c` | What happens when the app breaks: it ends by itself before Android sees a crash; after three in ten minutes only a page with the bare necessities |
| `Update.kt` | A new version without a cable: the newest release on GitHub (`scripts/release.sh`), fetched and installed from the helper's settings or the page of `Safe` |
| `Signal.kt` | Whether the phone can telephone at all: airplane mode, SIM card, network; the red sign on the home screen |
| `Diary.kt`, `Report.kt` | What the app did, a text file a day kept for two weeks; "Problem": picture of the screen and the last lines to the helper over WhatsApp |
| `Photos.kt`, `PhotoScreens.kt` | "Fotos": the folders of `photoFolders` as albums, whatever lies in them; names with a date, years; one photo on the whole screen |
| `Weather.kt`, `WeatherScreen.kt` | Forecast from open-meteo.com; its page |
| `Alarms.kt`, `AlarmService.kt`, `AlarmActivity.kt`, `AlarmScreens.kt` | Alarm clock and radio |
| `Timer.kt` | The timer: its page and the one that asks. It rings as an alarm (`Alarms.timer`, `Alarms.isTimer`) |
| `Both.kt`, `Standby.kt` | Hearing aid and loudspeaker at the same time; letting go of the hearing aid when the screen has been off for long |
| `Hotspot.kt`, `Sound.kt`, `HearingAid.kt`, `Keyboard.kt`, `Notices.kt`, `BarService.kt`, `CloseApps.kt`, `RemoteHelp.kt` | Hotspot, Bluetooth/volume, connecting the hearing aid again, whether a keyboard is attached and which of its keys do nothing, messages, bar over other apps, closing all apps, TeamViewer (kept running, sign beside the battery) |
| `scripts/` | `setup.sh` (install), `release.sh` (publish a version for devices far away), `config.sh` (change the layout live), `log.sh` (read the diary of a device), `video.sh` (give a device the keys of the video calls), `dev/` (emulators, UI driver), `check-privacy.sh` and `install-hooks.sh` (nothing private gets published) |
| `server/` | Video calls of our own: the page the family opens, and the doorbell that rings the tablet; its own `README.md` |
| `docs/` | `config.md`, `setup.md` (setting up, limits, what is sent where), pictures |

## Rules for the interface

- **Less is the rule, before all others.** Every page has only what is needed for what she wants to do there, with as few pages, buttons and taps
  as possible. Rather leave something out and add it when it is asked for, than offer it in advance: no options "just in case", no second way to the
  same thing, no settings on her pages (one good default, changed in the helper settings if at all). A new feature starts with the question what can be left out.
- Nothing looks chosen before she has chosen it: green is never a preselection. What finishes a page stands apart (`APART`) from what is changed on it.
- The buttons of a page always stand in the same place: on a wide screen in one column at the side (`Sided`, `Centred`, `Beside`), as wide on every page, those that turn
  pages at the bottom of it; on the phone and held upright below. Right is the default, the helper settings change it to the left (`controlsLeft`), the bar included.
  Never a row of buttons under the content of a wide page. Exceptions: watching a film and calls, whose bar has its own arrangement, and the programme,
  where "Früher" lies above and "Später" below the list, as wide as it is and with the time they lead to.
- The bar shows only what the page needs (`barShows`): sound and volume everywhere except on pages that never have to do with sound (`silent`: alarm, timer, weather,
  photos, settings), so that she can choose the hearing aid before a call or a film begins; "Alles zu" on the home screen. What is left out leaves its place empty, nothing moves up.
  "Problem", "Start" and "Zurück" are always there; over other apps the bar is complete.
- Everything works with single taps. Nothing may need a swipe, drag, scroll or long press. Two exceptions: a website
  (`WebScreen`) is scrolled with the finger, so that it gets the room its buttons would take; and holding "Lautsprecher"
  for 3 seconds adds it to the hearing aid (an extra for whoever sits beside her; the button fills up meanwhile).
- Whatever takes longer than a moment shows the turning circle: `Waiting` on a page, `Circle` in a button, `showSign` over
  other apps. Never only a text with dots, and never an empty page.
- No menu, question or message with a button closes or changes by a timer: it waits for her. Only a call or an alarm may
  take its place. Signs without a button (`showSign`) all stay for the same time, `SIGN_TIME`; one action has one sign.
- The same button does the same thing everywhere. Symbol first and large, then one word; no explaining
  sentences. Symbols people know from old telephones. Without a word only: house, back arrow, volume, erase, battery (with its percentage), "Problem" (small, so that it is not
  pressed by mistake), and on the phone "close all".
- Colours have a meaning: green = the main action or "is on", red = ends, removes or is new, blue = everything else.
  Only the first two (and "Start") are strong; other buttons are pale. Each home tile keeps its one colour.
  The two sound buttons are the exception: green where the sound comes out, red where it does not.
  Text needs a contrast of at least 4.5:1. The page itself stays plain (`Paper`).
- Material 3, flat: surfaces differ by tone (`pale`/`deep`), never by border, gradient or shadow.
- Buttons of the bar lie where a hand holds the device: they use `onlyMeant()` (no brush, no resting hand, no second tap).
  What cannot be undone ("Alles zu") asks first, away from the bar. Never ask for a double tap.
- Speaking always works the same: "Sprechen" begins, "Fertig" in the same place ends. Never Android's listening window, never an end
  by itself after a pause, and only one "Sprechen" on the screen at a time (`speakingBelow`).
- On a page with a search field an attached keyboard types into it at once, without a tap (`Typing`, part of `SearchField`).
- Messages open in the app they came from; there is no second page for reading or answering them. Only a missed call opens the page of that person, with "Anrufen".
- Nothing half-finished is handed to her: if sending fails, her text is still there, with the one tap that is left.
- Nothing jumps: things that come and go keep their place, and tiles of one shape share one arrangement.
- UI text is German, formal ("Sie"), short. No technical words, except on the helper's settings page.
- If something fails, say so in words and offer the next step. Never leave her on a page without a way out.
- Phone and tablet share every screen. Use `narrow()` for arrangement only, not for different behaviour.

## Technical rules

- `targetSdk` stays 32: from 33 on Android ignores `BluetoothAdapter.enable()/disable()`. `minSdk` stays 31
  (Galaxy S10, Android 12), so newer APIs need a version check.
- Do not rename or move `MainActivity`, `BarService`, `NoticeService` or `TypingService`: Android stores these names when the
  home app, accessibility service, notification access and keyboard are granted, and a new name loses the grant (so does `am force-stop`, for bar and keyboard).
- After Bluetooth was switched off by a button Android connects nothing again, and apps may not ask for it. `HearingAid.kt`
  taps the device on Android's Bluetooth page behind a sign. Samsung puts invisible characters around the name there.
- One crash that Android sees is enough: it forgets the home app and asks "Select a Home app", after two the bar stays off as well.
  `Safe.kt` therefore ends the app itself. Never pass an exception on to Android's own handler. Test: `adb shell am crash de.einfach.start`, and
  `kill -SEGV` for the libraries. Whatever starts with the app gets its own `part(…)` in `App.kt`, and writing a file may fail (storage full).
- A device takes a new version only if its number (`versionCode`, the count of commits) is higher and it is signed with the same key:
  the debug key of the computer that installed it. `scripts/release.sh` builds from `origin/main` and publishes; CI builds have another key.
  Android's window "Aktualisieren" shows its button only to real fingers and tools for accessibility (`isAccessibilityTool` in `bar_service.xml`), not to TeamViewer: `Update.confirm` presses it.
  Installing ends the app for a moment, so never during a call or just before an alarm. Test: `./gradlew assembleDebug -PversionCode=1`.
- "Ablehnen" presses the button of the device's phone app. Android's `endCall()` ends the call that is going on, not the one that rings.
- Go home only with `goHome()`. Starting `MainActivity` like an app creates a second home page beside the real one, and both react.
- Alarms must survive everything: they live in device-protected storage and may not use `Config` before unlock.
- New config fields: `common.json` (default), `Layout.kt` (parse), `docs/config.md`, a case in `LayoutTest`.
- The assistant only opens pages. Calling, sending and setting an alarm always need her tap on the green button.
- A new ability of the assistant is one more entry in `Tools.all`: `Look` finds something out, `Do` does something and can then also be
  proposed as a button. What a button says comes from the app, not from the model. No special cases in `Agent.kt`.
- A `Look` that brings in text by strangers is `foreign`. From then on the conversation can do nothing by itself, only propose; this is decided
  in `Agent.kt`, not by the model. The internet is read by a request of its own that has no tools for the device.
- Tools never return names or numbers from Contacts, or messages: what they return goes to the model. (Names of installed apps do, if one is not found.)
  A telephone number needs a source: she said it, or the app itself found it on the website (`Tools.checked`); expensive and foreign ones are refused.
- The key has a weekly limit. A step of the model costs about 0.1 cent, a research 1 to 2, an answer read aloud half a cent: test sparingly.
- The phone only calls over its SIM card. The tablet calls by "Anrufen" (its landline) or "Mit Bild" (always video). Never "Festnetz" on her pages: it sounds like the landline number of the other one.
- The landline is shared with ordinary telephones: never send a refusal (`decline`, `terminate` while ringing), it could
  silence them too. "Ablehnen" is only silent here. Test with `scripts/dev/festnetz-test/fake-exchange.py`, which reports it.
- In a landline call the hearing aid may only be used over its music channel (A2DP). Over the telephone channel (SCO) Samsung
  records from the hearing aid, while Android still reports the tablet's microphone. Only the driver's log tells the truth:
  `adb logcat | grep audio_hw_route` (recording: "mic" or "speaker-mic", never "bt-sco-headset-in"; playing: "bt-a2dp-headphone").
  With a hearing aid the call therefore stays in `MODE_NORMAL`: in `MODE_IN_COMMUNICATION` Samsung plays it on the loudspeaker.
- A landline call on the loudspeaker does the same, as Samsung's own recording for calls sounds muffled: it plays as music and records as for speech
  recognition (`audio_hw_route`: "device(mic) for usage(recognition)"). The echo is removed by the library (`MSWebRTCAEC`), which has to know how long it takes
  (`ECHO_DELAY` in `callsound.c`: 30 to 60 ms work, 10 and 100 do not). A sound played by the tablet itself says nothing about Samsung's own recording: it removes it.
  Behind that the hiss of the microphone is removed (`callclean.c`, RNNoise), never before it: the echo would no longer be found.
  After an update of Linphone compare `struct sound_device` again and make a test call: a wrong field ends the app when a call begins.
- During a landline call the two sound buttons show where the voice really comes out (`CallSound.heardInAid`), not what was asked for; until both agree the
  circle turns and the sound is opened anew. A headphone shows its telephone channel first and its music channel half a second later (`Sound.telephoneOnly`).
- During a landline call the two sound buttons move only the call (`Sound.callAloud`, `Landline.route`): the hearing aid stays connected.
  Bluetooth goes off after the call, if she had chosen "Lautsprecher". Outside of it they switch Bluetooth, as other apps' sound cannot be moved.
- Video calls of our own sound like landline calls on purpose: played as music, recorded as for speech recognition, echo removed by WebRTC. LiveKit hides its
  sound; `VideoCall.sound` finds it by reflection, so after an update of LiveKit check in the diary that "spielt auf" is still a number (2 loudspeaker, 8 hearing aid).
  Test the echo with speech, not with the beep of a browser's made-up microphone: that one comes back although speech does not.
- Only one device can use the tablet's key for the doorbell, a second one throws it out. On an emulator use a doorbell of your own: `server/README.md`, "Trying it".
- The family's room (tile "Videoanruf", `@family`, `Video.join`) is always the same room and rings nobody. Alone in it she only waits: no camera, no LiveKit, and any call may take its place.
  Her tap writes to the chat that also gets "Problem", if nobody is there yet (not twice within a minute).
  So never test it on a real device: the real chat gets a message.
- The room gets a new key by itself (`Video.renew`): with that message, if nobody of the family was there for 24 hours. So the link in the chat is the good one, and the keys made on the
  tablet (`no_backup/family.json`) exist nowhere else; running `people.mjs family` and `video.sh` replaces them.
- "Info" on the family's page shows how tablet, hearing aid and line are (`VideoInfo`, words in `server/public/info.js`). It goes through the doorbell, outside the encryption
  of the call: bare values only, never anything about people, messages or other apps. A new value needs an entry on both sides; an old app without it must still work.
- "Mit Bild" calls people who have a personal link (their name is entered in the helper's settings) by a link over WhatsApp, everybody else by WhatsApp itself.
- Android plays media on one device only. `Both.kt` records the playing sound inside the device and plays it a second time on the
  loudspeaker. It needs `appops PROJECT_MEDIA allow` (`setup.sh`), or Android asks every time; it ends when the device is locked or
  TeamViewer shows the screen, and must never carry calls or "Zuhören". `adb logcat -s Both` shows what it does.
- The assistant speaks German like a German only over DeepInfra; Together, the other provider of the same voice, sounds American even when told the
  language (`Ai.speak`). `Aloud` pushes the last word out with silence and waits for it: never `AudioTrack.stop()`, after it the position reads 0.
- `Dictation` records with the built-in microphone only (a hearing aid would change to its telephone channel). Recordings are never kept or
  written to the diary, and what the keyboard learned (`no_backup/said.json`) never leaves the device. Test without key and voice:
  `scripts/dev/fake-openrouter.py <emulator> "sentence"` or `--fail`.
- "Zuhören" plays only over the hearing aid's music channel (A2DP), never on the loudspeaker (it would howl). What waits to be played
  is delay she hears: keep it short. `adb logcat -s Listen` shows delay and gaps; 30 to 45 ms up to Bluetooth is normal.
- Films and live television play with Media3 (ExoPlayer), not `VideoView`: Arte sends a format (CMAF) that Android's own player refuses (error -1007).
- The programme of ARD, WDR and most others comes from programm-api.ard.de, that of ZDF from its press pages (its own interface wants a key). Both hosts ask crawlers
  to stay away: fetch a day only when she opens it, never ahead or in the background. If the press pages fail, `Guide.shown` makes the past out of mediathekviewweb.de.
  `Guide.recording` rather finds nothing than another episode.
- Websites are for reading: no downloads, other apps, windows or permissions. One exception: a tapped link to Google Maps opens its app (`Internet.map`),
  as its website does nothing but ask for it. No website's script may run in the article page
  (its Content-Security-Policy). `onRenderProcessGone` must stay handled, or a bad page closes the home screen.
- No key of an attached keyboard opens another app (`Keyboard.leadsAway`, called by `BarService` for every key while a keyboard is attached: keep it short, typing waits for it).
  `adb shell input` goes past this filter; test with a made-up keyboard: `scripts/dev/test-keys.sh <serial>`.
- "Keine Fernhilfe" means that TeamViewer's lasting notification is missing for 15 seconds. `RemoteHelp.kt` then connects anew, which makes
  TeamViewer wait and show it again. Test with `scripts/dev/fake-teamviewer/`; `adb logcat -s RemoteHelp` shows every try.
- Whatever can fail writes one line into the diary: `Diary.note("Festnetz", "…")`, in German, failures in CAPITALS; states that change are watched
  in `Diary.watch`. Never names, numbers, or what somebody wrote, said or searched for (that is only in `Protocol`, which is never sent anywhere). When something "did not work": `scripts/log.sh <serial>` first.
- Never place emergency calls in tests. Test WhatsApp only with `scripts/dev/fake-whatsapp/`.

## Checking

`./gradlew testDebugUnitTest assembleDebug`, then try it on both `scripts/dev/emulator.sh phone` and `tablet`.
Real devices: always name the serial, and check the model first.

## The repository is public

No names, serials, towns, telephone numbers or addresses of real people in tracked files, commit messages, branch names, pictures or on
GitHub (issues, pull requests, releases). Nothing about the people who use it beyond what a feature needs to be understood. Test data is made up
("Anna Muster", `030 123456`, `<serial>`); notes about one installation go into `CLAUDE.local.md`.

- `scripts/install-hooks.sh` once per clone. Then every commit and push runs `scripts/check-privacy.sh`: keys, serials, network addresses,
  email addresses, and the private list in `.git/info/privacy-denylist` (names, families, towns, numbers: never committed). CI runs the same.
- Commits are made with the GitHub noreply address. A hook that stops you is right: fix the commit, never pass `--no-verify`.
- Look at every screenshot before committing it: real contacts, messages, numbers or the town in the weather must not be on it. Take them on an emulator.
- What was pushed stays public even after it is deleted. If something private got out: tell the owner at once, then rewrite, not hide.
- Never commit an APK, a signing key, `local.properties` or a file pulled from a device (`config.sh pull`, `log.sh`).

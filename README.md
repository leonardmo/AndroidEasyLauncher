# Einfach Start

An Android home screen for people who need an accessible one. Everything works with single taps: no swiping, no long presses, no hidden menus.
One app for tablet and phone. The interface is in German.

![Home screen on tablet and phone](docs/home.png)

## Ideas

- **Less is the rule.** A page has only what is needed on it. Large symbol, one word, no explanations.
- **Same button, same place, same effect.** "Start" and "Zurück" stay in reach, also in other apps.
- **Colours mean something.** Green is the main action or "on", red ends or removes, blue is everything else.
- **Nothing happens by itself.** Calls, messages and alarms wait for a tap on a green button, also when they were spoken.
- **Nothing runs away.** No question disappears after a few seconds, and there is always a way out.

## Features

![Phone: incoming call, people, weather, photos](docs/phone-pages.png)

- **Calls**: favourites, everybody by first letter, recent calls; full-screen ringing with two buttons
- **Landline**: the tablet rings and calls as one more telephone on a Telekom line
- **Video calls**: the family calls from a browser, without app or account, end-to-end encrypted
- **WhatsApp**: new messages on the home screen, one tap into the chat
- **Hearing aid or loudspeaker**: two fixed buttons on the tablet; it can also serve as a microphone for the hearing aid

![Tablet: TV programme, internet](docs/tablet-pages.png)

- **Television**: the programme like in a printed magazine; live, or from the media libraries of ARD and ZDF
- **Internet**: articles as large plain text, read aloud on request, with an ad blocker
- **"Sprechen"**: an assistant that answers, searches, and opens pages
- **Also**: alarm clock with radio, timer, weather, photo albums, a keyboard with large word suggestions

For whoever helps: the [layout is a file](docs/config.md) that can be changed while the app runs, and
updates install [without a cable](docs/setup.md#after-installing).

## Install

Needs Android 12 or newer and a computer with `adb`. The app is not in the Play Store.

1. On the device, enable USB debugging. (On Samsung, switch Auto Blocker off first.)
2. `./gradlew assembleDebug`
3. `adb devices -l`, then `scripts/setup.sh <serial>`
4. On the device: "Alle Apps" (phone: "Apps"), hold "Für Helfer" for 3 seconds, and set the town for the weather.

Landline, assistant, video calls, hotspot and known limits: [docs/setup.md](docs/setup.md).

## Privacy

No account, no tracking. Contacts and messages from others are never sent to the language model. The assistant is optional and needs your own
[OpenRouter](https://openrouter.ai) key. What each feature sends, and where: [docs/setup.md](docs/setup.md#good-to-know).

## Development

```sh
./gradlew testDebugUnitTest assembleDebug
scripts/dev/emulator.sh tablet    # or phone
scripts/install-hooks.sh          # once per clone: keeps private data out of commits
```

Conventions are in [AGENTS.md](AGENTS.md). All names and messages in the pictures are made up.

## Licence

GPLv3, see [LICENSE](LICENSE); the telephone library (Linphone) requires it. Parts by others keep their own licences:
RNNoise (BSD), Mozilla Readability (Apache 2.0), the word list (CC BY-SA 4.0, `app/src/main/assets/words/LICENSE.md`),
the lists of the ad blocker (EasyList, GPLv3 or CC BY-SA 3.0, `app/src/main/assets/ads/LICENSE.md`),
Open Sans (SIL OFL, `docs/font-license.txt`).

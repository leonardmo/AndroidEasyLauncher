# Einfach Start

A German home screen for people who need an accessible one, on tablet and phone. Everything works by tapping: no
swiping, no hidden buttons, no pulling down for messages. Both devices run the same app; only the layout differs.

| Phone | Tablet |
| --- | --- |
| ![Phone home screen](docs/phone.png) | ![Tablet home screen](docs/tablet.png) |

- **Calls**: one page on phone and tablet: favourites, everybody by the first letter of the first or last name, the people of the last calls, search, dial pad that shows whose number it is; incoming calls full screen with two buttons
- **Landline on the tablet**: calls and rings as one more telephone on a Telekom line, sound in the hearing aid
- **Video calls**: the family calls from a page in the browser, without app or account; sound and picture are encrypted and the sound is
  as good as the line allows. The other way they get a link over WhatsApp.
  "Videoanruf" leads to a room everybody has the same link to: one tap and she is in it, and the family's chat hears of it. Needs a small service of your own: [server/README.md](server/README.md)
- **Timer**: set like the alarm clock, the time left stands on the home screen
- **Alarm clock**: one page, the time and "once" or "every day"; with a tone or the radio; one button ends it
- **Hotspot for the tablet** (phone): one tap. Not on the home screen by default; add
  `{ "id": "@hotspot", "label": "Tablet" }` to `tiles`
- **Messages**: only WhatsApp and missed calls; as a list on the tablet, as a red number on the tile on the phone
- **Hearing aid / loudspeaker** as two fixed buttons (tablet); the hearing aid is connected again by itself and let go
  after an hour without use; holding "Lautsprecher" for 3 seconds plays on both
- **"Sprechen"**: an assistant that opens and does things at once, asks back, answers aloud with a natural voice, searches the
  internet and the media libraries, and proposes calls, films and pages as buttons. After reading the internet it can only propose
- **"Zuhören"**: the tablet as a microphone near whoever speaks, without the noise around, in the hearing aid (music channel, full quality)
- **Weather**: now and the next days; time, symbol and rain in columns above one temperature line, one tap for another day
- **WhatsApp**: the same page as for calling, with the latest chats; one tap leads straight into the chat
- **Photos**: any folders on the device as albums with large pictures; names like `2016-12` become "Dezember 2016" and are put together by year; one photo at a time on the whole screen
- **Television**: the programme of each day as in a printed magazine (the channel plays live, what is over plays from the media library), news and favourite programmes behind "Sendungen", fills the screen with its own bar (sound, pause, skip, back)
  and goes on where she stopped
- **One search** for people, apps and films, spoken or typed
- **Internet**: Google and favourite websites in one tap. Articles open as one large column of text, without advertising, and can be read
  aloud; "Original" shows the website itself. Websites fill the screen and are scrolled with the finger. Advertising is blocked (EasyList). No downloads, a warning before passwords and payments
- **Keyboard** in every app with large words above the keys and "Sprechen"
- Calls, messages and alarms always wait for one tap on a green button, also when they were spoken
- Photos, WhatsApp
- The same button bar at the bottom of every app
- **Close all apps**: one tap and a "Ja", from every page and every app
- **Layout from a file** that can be changed while the app runs: [docs/config.md](docs/config.md)

## Install

1. On the device: Settings > About > Software information, tap "Build number" 7 times, then enable USB
   debugging under Developer options. (Switch Samsung's Auto Blocker off first if it is on.)
2. `./gradlew assembleDebug`
3. `adb devices -l`, then `scripts/setup.sh <serial>`. It only talks to the device you name.
4. Open the most important people under "Anrufen" and tap "Favorit" (a star in Contacts works too, until then).
5. Alle Apps > hold "Für Helfer" for 3 seconds > set the town for the weather.

**Phone:** to use the hotspot tile, set the hotspot's name and password once (helper settings > "Hotspot: Name und Passwort") and connect
the tablet to it; after that it reconnects by itself.
**Tablet:** pair the hearing aid once in Android's Bluetooth settings.
For the landline: helper settings > "10. Festnetz", number and login from Telekom's page on SIP clients.
For the assistant: a key of openrouter.ai, helper settings > "9. Sprechen" or `scripts/config.sh key <serial>`.

**Later, without a cable:** `scripts/release.sh` publishes what is on `main` as a release here on GitHub. On the device (over
TeamViewer, for example): helper settings > "Neue Version" > "Nach neuer Version suchen", then install. It has to be built on the
computer that installed the app, as Android only accepts an update signed with the same key.

## Good to know

- `targetSdk` must stay at 32, otherwise Android refuses to switch Bluetooth. So it cannot go into the Play Store.
- The phone's own telephone app stays the default one and shows the running call. Emergency numbers are handed to
  it with the number filled in, because Android lets no other app call them.
- The landline works only in the Wi-Fi of that line. "Ablehnen" silences the tablet, the other telephones ring on. 110 and
  112 are not dialled from the tablet; it says to use the telephone. While signed in, processor and Wi-Fi stay awake,
  which costs battery. The login stays on the device, outside the layout file.
- The telephone library (Linphone) is GPLv3 or commercial: whoever passes the app on has to publish it under GPLv3 or buy a licence.
- The noise reduction is RNNoise 0.2 (BSD licence, `app/src/main/cpp/rnnoise/COPYING`).
- Android has no official way to switch the hotspot. `setup.sh` unlocks the internal one with a developer setting
  (`hidden_api_blacklist_exemptions`, this one class only). It works up to Android 15 and is gone after a factory
  reset; run `setup.sh` again then. If a phone refuses, the button opens the hotspot settings page.
- "Sehr laut" (default, helper settings) sets the alarm volume to maximum (and back afterwards), vibrates and blinks the torch once a second.
  The tone is a 520 Hz square wave, which wakes hard-of-hearing people far better than a high beep.
- A radio alarm changes to the tone when the station cannot be heard for 12 seconds or nobody reacts for 3 minutes.
- "Lautsprecher" switches Bluetooth off completely, so a Bluetooth keyboard would disconnect too.
- `setup.sh <serial> --teamviewer` allows TeamViewer Host to connect without confirmation on the device.
- Weather comes from open-meteo.com; only the town's coordinates are sent.
- Films are found through mediathekviewweb.de; only the search words are sent (never for contacts or apps alone).
- The television programme comes from ARD (programm-api.ard.de) and ZDF (presseportal.zdf.de); only the channel and the day are sent.
- Internet pages run in Android's WebView. Questions typed or spoken on the page "Internet" go to Google only, never to the language model.
  The article view is Mozilla's Readability (Apache 2.0). Recipes always open as the original, because it loses the ingredients.
  Banners that only offer "accept" or "settings" have to be answered once per website by a helper.
- WhatsApp calls start directly if WhatsApp may read the contacts. Otherwise the app opens the chat and presses WhatsApp's
  own call button, after checking the name at the top. A message is handed to WhatsApp already written, and after "Senden"
  its arrow is pressed.
- A running WhatsApp call can be ended from the bar: "Auflegen" stands in the place of "Alles zu".
- Usual sentences are understood on the device. Everything else goes to models at openrouter.ai if a key is stored: one
  that thinks and looks things up, one that writes down what was said, one that speaks the answer. Set a spending limit
  for the key there. Sent are what she says to the assistant, the time, her town and the names of channels, stations and
  favourite programmes; never names or numbers from Contacts, and never what others have written to her. Without a key
  or internet Android's own speech recognition listens.
- "Problem" appears only when a helper (a person or a WhatsApp group) is named in the layout. After a question it sends a picture of the screen and the
  last lines of the app's diary to that person over WhatsApp. The diary holds no names, numbers or texts.

## Development

`./gradlew testDebugUnitTest assembleDebug`. `scripts/dev/emulator.sh phone|tablet` starts a private test device,
`scripts/dev/ui.py` drives it. `scripts/dev/fake-whatsapp/install.sh` puts a stand-in for WhatsApp on an emulator.
Conventions are in [AGENTS.md](AGENTS.md).

The repository is public and the app runs on the devices of real people. Run `scripts/install-hooks.sh` once after cloning: every
commit and push is then checked for keys, serials, addresses and the names in your own private list
(`scripts/check-privacy.sh`). Test data is always made up.

## Licence

GPLv3, see [LICENSE](LICENSE); the telephone library (Linphone) requires it. Parts by others keep their own licences:
RNNoise (BSD), Mozilla Readability (Apache 2.0), the word list (CC BY-SA 4.0, `app/src/main/assets/words/LICENSE.md`),
the lists of the ad blocker (EasyList, GPLv3 or CC BY-SA 3.0, `app/src/main/assets/ads/LICENSE.md`),
Open Sans (SIL OFL, `docs/font-license.txt`).

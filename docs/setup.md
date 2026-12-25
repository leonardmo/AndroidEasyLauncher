# Setting it up, and good to know

The first steps are in the [README](../README.md#install). Here is the rest.

## After installing

**Phone:** to use the hotspot tile, set the hotspot's name and password once (helper settings > "Hotspot: Name und Passwort") and connect
the tablet to it; after that it reconnects by itself.
**Tablet:** pair the hearing aid once in Android's Bluetooth settings.
For the landline: helper settings > "10. Festnetz", number and login from Telekom's page on SIP clients.
For the assistant: a key of openrouter.ai, helper settings > "9. Sprechen" or `scripts/config.sh key <serial>`.

**Later, without a cable:** `scripts/release.sh` publishes what is on `main` as a release here on GitHub. On the device (over
TeamViewer, for example): helper settings > "Neue Version" > "Nach neuer Version suchen", then install. It has to be built on the
computer that installed the app, as Android only accepts an update signed with the same key.

**Hotspot for the tablet** (phone): not on the home screen by default; add `{ "id": "@hotspot", "label": "Tablet" }` to `tiles`, see [config.md](config.md).
**Video calls:** need a small service of your own: [server/README.md](../server/README.md).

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

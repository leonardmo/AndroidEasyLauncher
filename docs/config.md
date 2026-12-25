# Changing the layout

The app contains default layouts: `config/common.json` for everything, plus `config/phone.json` or
`config/tablet.json`. Each device can have its own file on top, which only lists what should be different.
A change shows within a second, without building or restarting:

```sh
scripts/config.sh edit <serial>              # opens the device's own file in $EDITOR
scripts/config.sh push <serial> my.json      # or sends one
scripts/config.sh show <serial>              # the complete layout in use
scripts/config.sh reset <serial>             # back to the defaults
```

The device needs USB debugging. The app's own helper settings ("Alle Apps", hold "Für Helfer") write to the
same file. If a file has a mistake, the script says which one and the last good layout stays on screen.
Changing the files in `config/` changes the defaults and does need a build.

## Example

```json
{
  "columns": 2,
  "tiles": [
    { "id": "@people", "label": "Anrufen", "color": "#146C2E", "wide": true },
    "@alarm",
    "@radio",
    "com.whatsapp",
    "@all"
  ]
}
```

## Fields

| Field | Meaning |
| --- | --- |
| `device` | `"phone"`, `"tablet"` or `"auto"` (default: by screen size). Picks the default layout |
| `tiles` | Home screen, in order. Either an id, or `{ "id", "label", "color", "wide" }`. A list replaces the default list |
| `columns` | Tiles per row; a wide tile takes two |
| `bar` | Buttons at the bottom: from left to right: `hearing`, `speaker`, `quieter`, `louder`, `report` ("Problem", only if there is a `helper`), `close` (closes all apps after asking; "Auflegen" during a call), `start`, `back` |
| `messages` | `"list"` (messages beside the tiles), `"strip"` (one button above them) or `"tiles"` (a red number on the tile of the app and on `@recent` for missed calls) |
| `textScale` | `1.0` is normal, `0.7` to `1.6` |
| `barInApps` | Show the button bar over other apps |
| `controlsLeft` | The buttons for the left hand: those of every page, "Start" and "Zurück" in the bar, and the floating Start button in full-screen video stand on the left instead of the right |
| `callsOnSpeaker` | Calls she makes start on the loudspeaker |
| `ringerAlwaysLoud` | Whenever it rings, then at full volume (phone default: on). Silent stays silent: the bell on the home screen shows and changes that |
| `hearingAidOffMinutes` | Let go of the hearing aid when the screen has been off this long and nothing is playing (default 60, `0`: never) |
| `helper` | Who gets the button "Problem": a person as in Contacts, or a WhatsApp chat or group this device is in, by its exact name (default: nobody, and no button). After a question it sends a picture of the screen and the last lines of the diary over WhatsApp. Easier to set in the helper settings |
| `weatherPlace` | `{ "name", "lat", "lon" }`; easier to set in the helper settings |
| `radioStations` | `[{ "name", "stream" }]` for radio and alarm |
| `alarmVolume` | How loud alarm clock and timer ring, `10` to `100` percent (default `100`: then it also vibrates and blinks). Easier to set in the helper settings, 7. |
| `alarmStation` | What the radio alarm plays: a name from `radioStations` (default "WDR 5"). Any other word: no radio alarm |
| `tvChannels` | The channels of the programme on the page "Fernsehen", in this order, at most four: names from `tvChannelList`, for example `["Das Erste", "ZDF", "WDR"]`. Easier to choose in the helper settings, 5. Internet, Fernsehen und Fotos. A channel that is not in the list is written out like its entries |
| `tvChannelList` | All channels to choose from: `[{ "name", "stream", "guide", "app", "page" }]`. `guide` says where the programme comes from: `"zdf"`, or the channel's name at programm-api.ard.de; app and page are the fallback if the stream fails |
| `tvShows` | Programmes on the page "Sendungen", which the programme leads to: `[{ "name", "search", "newest" }]`. `search` is the programme's name in the media libraries (default: `name`); `"newest": true` plays the latest one at once |
| `websites` | Favourites on the page "Internet": `[{ "name", "url" }]`, only `https://`. The button "Favorit" on a website changes this list, and so do the helper settings, 5. Internet |
| `photoFolders` | Folders on the page "Fotos", in this order, with everything below them: `["Fotos", "DCIM/Camera"]`, as they are called in the device's storage (default: `Fotos`). One alone opens at once; if none of them exists, all photos are shown, the newest first. Easier to choose in the helper settings, 5. Subfolders can lie as deep as you like. A name like `2016-12`, `2016-12-24` or `2021-08_Garten` is shown as a date in words and sorted by it; more than ten in one folder are put together by year |
| `adBlocker` | Websites come without advertising (default: on). Some refuse to be read that way; then switch it off here or in the helper settings, 5. Internet |
| `callPeople` | The favourites on the page "Anrufen", in this order, for example `["Erika", "Max Muster"]`: a first name or the full name as in Contacts or WhatsApp. The button "Favorit" on a person's page changes this list. `[]`: none. Not set (default): the contacts with a star |
| `telephone` | `false`: call over WhatsApp even if the device could telephone (a tablet with a SIM card, or the tablet emulator) |
| `landline` | A device without a SIM card telephones over the landline (tablet default: on). Does nothing until number and login are entered in the helper settings, 10. Festnetz; they are not in this file |
| `assistantModel` | Language model at openrouter.ai for the assistant ("Sprechen"); it must be able to use tools. It also does the research on the internet. The key is not in this file: helper settings, or `scripts/config.sh key <serial>` |
| `voiceModel` | Transcription model at openrouter.ai that turns what was said into text, everywhere there is "Sprechen". Without a key or internet Android's own recognition listens |
| `speechModel`, `speechVoice` | Speech model at openrouter.ai and the voice of it that the assistant answers with (default: Qwen3 TTS, "serena"; a male one: `mistralai/voxtral-mini-tts-3-1` with `voice_3150`). It must deliver `pcm`. If it cannot be reached, Android's voice reads |
| `messageApps` | Apps whose messages are shown (default: WhatsApp). Calls and missed calls are always shown, everything else never |

## Tile ids

`@people` call somebody · `@dial` dial pad · `@recent` recent calls · `@hotspot` hotspot on/off · `@alarm` alarm
clock · `@timer` timer · `@radio` radio · `@weather` · `@tv` live TV and media libraries · `@internet` Google and websites · `@search` search · `@assistant` speak to the assistant: everything on this device, questions, research, recommendations · `@listen` microphone of the tablet, without noise, in the hearing aid · `@family` the family's video room, one tap to join (only shows once `scripts/video.sh` gave the device its key) · `@photos` folders with photos · `@camera` · `@all` all apps (always present); our own pages without a tile are listed there first.
Any other app by its package name, for example `com.whatsapp`; list them with
`adb -s <serial> shell pm list packages -3`.

# Einfach Start

A German home screen for people who need an accessible one, on tablet and phone. Everything works by tapping: no
swiping, no hidden buttons, no pulling down for messages. Both devices run the same app; only the layout differs.

| Phone | Tablet |
| --- | --- |
| ![Phone home screen](docs/phone.png) | ![Tablet home screen](docs/tablet.png) |

- **Calls**: one page on phone and tablet: favourites, everybody by the first letter of the first or last name, the people of the last calls, search, dial pad that shows whose number it is; incoming calls full screen with two buttons
- **Landline on the tablet**: calls and rings as one more telephone on a Telekom line, sound in the hearing aid
- **Alarm clock**: one question per page; "very loud" for people who take out their hearing aid; radio alarm
- **Hotspot for the tablet** (phone): one tap. Not on the home screen by default; add
  `{ "id": "@hotspot", "label": "Tablet" }` to `tiles`
- **Messages**: only WhatsApp and missed calls; as a list on the tablet, as a red number on the tile on the phone
- **Hearing aid / loudspeaker** as two fixed buttons (tablet); the hearing aid is connected again by itself and let go
  after an hour without use; holding "Lautsprecher" for 5 seconds plays on both
- **"Sprechen"**: an assistant that opens and does things at once, asks back, answers aloud with a natural voice, searches the
  internet and the media libraries, and proposes calls, films and pages as buttons. After reading the internet it can only propose
- **"Zuhören"**: the tablet as a microphone near whoever speaks, without the noise around, in the hearing aid (music channel, full quality)

# Video calls: doorbell and page

What the family opens to make a video call to the tablet, and the small service that rings there. Runs on
[Cloudflare Workers](https://workers.cloudflare.com) (free plan); sound and picture go over [LiveKit](https://livekit.io).

| File | What |
| --- | --- |
| `public/` | The page behind a personal link: "Anrufen", then the call. Behind the family's link: "Beitreten", then their room. No app, no account, nothing loaded from other websites |
| `public/keys.js` | What is made of the secret in a link: one part says who is calling, the other encrypts and never leaves the two devices |
| `public/info.js` | What the small "i" shows during a call, for whoever helps: hearing aid, sound, battery, Wi-Fi, speeds. Asked of the tablet only while it is open |
| `src/index.js` | The doorbell: who may call, ringing, answering, and access to one room for one call. Kept in the EU |
| `scripts/people.mjs` | The guest list, for the helper |
| `test/bell.mjs`, `test/page.mjs` | `npm test` tries the doorbell; `page.mjs` holds a whole call in a browser with a made-up camera |

A link is a key: whoever has it can ring the tablet, but sees and hears nothing before "Annehmen". Links made for one call work once.
The link to the family's room (`#f.`) is one for all: whoever has it can enter at any time and sees whoever is there; the tablet is only there after a tap on "Videoanruf".
If nobody of the family was there for 24 hours, the next tap on "Videoanruf" makes a new key: the message brings everybody the new link, and the old one ends. So the newest link
stands in the chat, and the one in `calls.json` is only the first. The tablet makes the key, the doorbell decides whether it is time (`rekey`) and gets only its hash.
If a link got into the wrong hands: step 5 again for `family`, then step 6, and everybody gets the new one.
Cloudflare runs the page as well, so the encryption protects against everybody who only passes the call on, not against a changed page.

## Setting it up

1. `npm install`, then `npx wrangler login` (it needs `account:read user:read workers:write workers_scripts:write`).
2. `npx wrangler deploy` (then `LIVE=1 node test/page.mjs` tries it, after step 4)
3. `npx wrangler secret bulk <file>` with `LIVEKIT_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET` and a long random `ADMIN_KEY`.
4. `../EinfachStart-private/calls.json` beside the repository: `{ "url": "https://…workers.dev", "admin": "<ADMIN_KEY>" }`
5. `node scripts/people.mjs tablet`, `node scripts/people.mjs add caller-1`, and for the room of the whole family `node scripts/people.mjs family`

6. `scripts/video.sh <serial>` gives the tablet its keys. Then enter on the tablet who has which link: helper settings, "Videoanrufe".

## Trying it on an emulator

Never with the keys of the real tablet: it would lose its doorbell.

1. `npx wrangler dev --port 8787 --env-file <file>` with the values of step 3 and `LOCAL=1`
2. A `calls.json` of its own with `{ "url": "http://localhost:8787", "admin": "<ADMIN_KEY>" }`; name it in `EINFACH_CALLS` for all that follows
3. Step 5 as above, `adb -s emulator-5580 reverse tcp:8787 tcp:8787`, `scripts/video.sh emulator-5580`

## What the tablet and the doorbell say to each other

WebSocket `/api/bell`, JSON. First `{type: hello, auth}`; then `ping` every minute, answered with `pong`.

| Tablet hears | Tablet says |
| --- | --- |
| `ring {call, person}` | `answer {call}`, `decline {call}` or `busy {call}` |
| `talk {call, url, token}` | `end {call}` |
| `there {count}`: so many are in the family's room | `room`: access to it, answered with `room {call, url, token}` or `noroom` |
| `family {hash}`: the key of the room that is good now | `rekey {hash}`: a new one, if it is time; `unkey`: the message did not go out, the old one again. Both answered with `family` |
| `info`: somebody has "Info" open | `info {state}`: goes to everybody who asked in the last 15 seconds |
| `gone`, `left`, `ended` | `invite {hash}` (answered with `invited {call}`): a link for one call |

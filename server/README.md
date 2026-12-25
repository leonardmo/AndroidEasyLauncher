# Video calls: doorbell and page

What the family opens to make a video call to the tablet, and the small service that rings there. Runs on
[Cloudflare Workers](https://workers.cloudflare.com) (free plan); sound and picture go over [LiveKit](https://livekit.io).

| File | What |
| --- | --- |
| `public/` | The page behind a personal link: "Anrufen", then the call. No app, no account, nothing loaded from other websites |
| `public/keys.js` | What is made of the secret in a link: one part says who is calling, the other encrypts and never leaves the two devices |
| `src/index.js` | The doorbell: who may call, ringing, answering, and access to one room for one call. Kept in the EU |
| `scripts/people.mjs` | The guest list, for the helper |
| `test/bell.mjs`, `test/page.mjs` | `npm test` tries the doorbell; `page.mjs` holds a whole call in a browser with a made-up camera |

A link is a key: whoever has it can ring the tablet, but sees and hears nothing before "Annehmen". Links made for one call work once.
Cloudflare runs the page as well, so the encryption protects against everybody who only passes the call on, not against a changed page.

## Setting it up

1. `npm install`, then `npx wrangler login` (it needs `account:read user:read workers:write workers_scripts:write`).
2. `npx wrangler deploy` (then `LIVE=1 node test/page.mjs` tries it, after step 4)
3. `npx wrangler secret bulk <file>` with `LIVEKIT_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET` and a long random `ADMIN_KEY`.
4. `../EinfachStart-private/calls.json` beside the repository: `{ "url": "https://…workers.dev", "admin": "<ADMIN_KEY>" }`
5. `node scripts/people.mjs tablet`, `node scripts/people.mjs add caller-1`

## What the tablet and the doorbell say to each other

WebSocket `/api/bell`, JSON. First `{type: hello, auth}`; then `ping` every minute, answered with `pong`.

| Tablet hears | Tablet says |
| --- | --- |
| `ring {call, person}` | `answer {call}`, `decline {call}` or `busy {call}` |
| `talk {call, url, token}` | `end {call}` |
| `gone`, `left`, `ended` | `invite {hash}` (answered with `invited {call}`): a link for one call |

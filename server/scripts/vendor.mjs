// The page loads nothing from other websites: LiveKit's library is served from here.
import fs from 'node:fs'
const root = new URL('..', import.meta.url).pathname
fs.mkdirSync(root + 'public/vendor', { recursive: true })
for (const f of ['livekit-client.umd.js', 'livekit-client.e2ee.worker.js']) fs.copyFileSync(`${root}node_modules/livekit-client/dist/${f}`, `${root}public/vendor/${f}`)

#!/usr/bin/env node
// Gives a device access to the test room, and opens the test app there. Nothing connects before somebody taps "Verbinden".
//   node scripts/dev/video-test/call.mjs <serial> <tablet|caller> [--tone] [--no-camera] [--new]
// --tone sends a test tone instead of the microphone, --no-camera no picture (the camera of an emulator can freeze it), --new makes a new room and a new key (then do it for both devices).
// Keys are read from $EINFACH_LIVEKIT, or from ../EinfachStart-private/livekit.env beside the repository. Never from inside it.
import fs from 'node:fs'
import path from 'node:path'
import crypto from 'node:crypto'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const [serial, who] = process.argv.slice(2)
if (!serial || !['tablet', 'caller'].includes(who)) { console.error('call.mjs <serial> <tablet|caller> [--tone] [--no-camera] [--new]'); process.exit(1) }
const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../..')
const file = process.env.EINFACH_LIVEKIT || path.join(root, '../EinfachStart-private/livekit.env')
const env = Object.fromEntries(fs.readFileSync(file, 'utf8').split('\n').map(l => l.match(/^\s*(\w+)\s*=\s*["']?(.*?)["']?\s*$/)).filter(Boolean).map(m => [m[1], m[2]]))

const place = path.join(path.dirname(file), 'test-call.json')
if (process.argv.includes('--new') || !fs.existsSync(place)) {
  fs.writeFileSync(place, JSON.stringify({ room: 'test-' + crypto.randomBytes(8).toString('hex'), key: crypto.randomBytes(24).toString('base64url') }), { mode: 0o600 })
}
const { room, key } = JSON.parse(fs.readFileSync(place, 'utf8'))

const part = o => Buffer.from(JSON.stringify(o)).toString('base64url')
const now = Math.floor(Date.now() / 1000)
const body = part({ alg: 'HS256', typ: 'JWT' }) + '.' + part({
  iss: env.LIVEKIT_API_KEY, sub: who, nbf: now - 60, exp: now + 24 * 3600,
  video: { room, roomJoin: true, canPublish: true, canSubscribe: true },
})
const token = body + '.' + crypto.createHmac('sha256', env.LIVEKIT_API_SECRET).update(body).digest('base64url')

const adb = path.join(process.env.ANDROID_HOME || path.join(process.env.HOME, 'Library/Android/sdk'), 'platform-tools/adb')
const quoted = s => `'${s}'` // none of the three can contain a quote
try {
  execFileSync(adb, ['-s', serial, 'shell', 'am', 'start', '-n', 'de.einfach.videotest/.MainActivity',
    '--es', 'url', quoted(env.LIVEKIT_URL), '--es', 'token', quoted(token), '--es', 'key', quoted(key),
    '--ez', 'tone', String(process.argv.includes('--tone')), '--ez', 'camera', String(!process.argv.includes('--no-camera'))], { stdio: 'pipe' })
} catch { console.error('The test app could not be opened. Installed?'); process.exit(1) } // the message would contain the token
console.log(`${serial} is ready as "${who}"`)

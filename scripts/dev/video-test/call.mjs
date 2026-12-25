#!/usr/bin/env node
// Gives the test app on a device the tablet's key of the doorbell, and opens it there. Then call it with a personal link.
//   node scripts/dev/video-test/call.mjs <serial> [--tone] [--no-camera]
// --tone sends a test tone instead of the microphone, --no-camera no picture (the camera of an emulator can freeze it).
// Reads ../EinfachStart-private/calls.json beside the repository (server/scripts/people.mjs), or $EINFACH_CALLS.
import fs from 'node:fs'
import path from 'node:path'
import { execFileSync } from 'node:child_process'
import { fileURLToPath } from 'node:url'

const serial = process.argv[2]
if (!serial) { console.error('call.mjs <serial> [--tone] [--no-camera]'); process.exit(1) }
const file = process.env.EINFACH_CALLS || path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../../../EinfachStart-private/calls.json')
const { url, keys: { tablet, ...people } } = JSON.parse(fs.readFileSync(file, 'utf8'))

const adb = path.join(process.env.ANDROID_HOME || path.join(process.env.HOME, 'Library/Android/sdk'), 'platform-tools/adb')
const quoted = s => `'${s}'` // none of them can contain a quote
try {
  execFileSync(adb, ['-s', serial, 'shell', 'am', 'start', '-n', 'de.einfach.videotest/.MainActivity',
    '--es', 'url', quoted(url), '--es', 'key', quoted(tablet), '--es', 'people', quoted(JSON.stringify(people)),
    '--ez', 'tone', String(process.argv.includes('--tone')), '--ez', 'camera', String(!process.argv.includes('--no-camera'))], { stdio: 'pipe', timeout: 20_000 })
} catch { console.error('The test app could not be opened. Installed?'); process.exit(1) } // the message would contain the keys
console.log(`${serial} waits for a call`)

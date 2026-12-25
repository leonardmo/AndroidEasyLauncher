// A whole call in a browser with a made-up camera: the real page, a stand-in for the tablet, and the real LiveKit project.
//   node server/test/page.mjs [picture.png]      uses about a minute of the free plan
//   LIVE=1 node server/test/page.mjs             the same with the published doorbell (only before a real tablet uses it)
import { spawn } from 'node:child_process'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import { authOf, hashOf, newSecret } from '../public/keys.js'

const root = new URL('..', import.meta.url).pathname, port = 8798
const live = process.env.LIVE && JSON.parse(fs.readFileSync(path.resolve(root, '../../EinfachStart-private/calls.json'), 'utf8'))
const at = live?.url ?? `http://127.0.0.1:${port}`, admin = live?.admin ?? 'test-admin'
const file = process.env.EINFACH_LIVEKIT || path.resolve(root, '../../EinfachStart-private/livekit.env')
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'page-test-'))
fs.writeFileSync(tmp + '/vars', fs.readFileSync(file, 'utf8') + '\nLOCAL=1\nADMIN_KEY=test-admin\n', { mode: 0o600 })
const children = [
  ...live ? [] : [spawn(root + 'node_modules/.bin/wrangler', ['dev', '--port', port, '--persist-to', tmp + '/state', '--env-file', tmp + '/vars'], { cwd: root, stdio: 'ignore', detached: true, env: { ...process.env, WRANGLER_SEND_METRICS: 'false' } })],
  spawn(process.env.CHROME || '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', ['--headless=new', '--remote-debugging-port=9333', `--user-data-dir=${tmp}/chrome`, '--no-first-run', '--mute-audio',
    '--use-fake-device-for-media-stream', '--use-fake-ui-for-media-stream', '--autoplay-policy=no-user-gesture-required', '--window-size=412,860', 'about:blank'], { stdio: 'ignore', detached: true }),
]
process.on('exit', () => { for (const c of children) try { process.kill(-c.pid) } catch {} ; fs.rmSync(tmp, { recursive: true, force: true, maxRetries: 5 }) })
const pause = ms => new Promise(r => setTimeout(r, ms))
async function until(what, f, seconds = 40) { for (let i = 0; i < seconds * 2; i++) { try { const v = await f(); if (v) return v } catch {} await pause(500) } throw Error('waited for ' + what) }

async function tab(url) {
  const t = await (await fetch('http://127.0.0.1:9333/json/new?' + encodeURIComponent(url), { method: 'PUT' })).json()
  const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r)
  let n = 0; const open = new Map()
  ws.onmessage = e => { const m = JSON.parse(e.data); open.get(m.id)?.(m); if (m.method === 'Runtime.exceptionThrown') console.log('page error:', m.params.exceptionDetails.exception?.description); if (m.method === 'Runtime.consoleAPICalled' && m.params.type === 'error') console.log('page says:', ...m.params.args.map(a => a.value ?? a.description)) }
  const cdp = (method, params = {}) => new Promise(r => { open.set(++n, r); ws.send(JSON.stringify({ id: n, method, params })) })
  await cdp('Runtime.enable'); await cdp('Page.enable')
  return { cdp, run: async expression => { const r = (await cdp('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true })).result; if (r.exceptionDetails) throw Error(r.exceptionDetails.exception?.description); return r.result.value } }
}

let tablet, caller, forget
try {
  await until('server', () => fetch(at)); await until('browser', () => fetch('http://127.0.0.1:9333/json/version'))
  const list = (method, body) => fetch(at + '/api/keys', { method, headers: { Authorization: 'Bearer ' + admin }, body: body && JSON.stringify(body) })
  if (live && (await (await list('GET')).json()).tablet) throw Error('a tablet is connected, not testing here')
  forget = () => Promise.all(['test-tablet', 'test-caller', 'test-family'].map(id => list('DELETE', { id })))
  const keys = {}
  for (const [id, kind] of [['test-tablet', 'tablet'], ['test-caller', 'person'], ['test-family', 'family']]) {
    keys[id] = newSecret()
    const r = await list('PUT', { id, kind, hash: await hashOf(await authOf(keys[id])) })
    if (!r.ok) throw Error('keys ' + r.status)
  }
  tablet = await tab(at + '/'); caller = await tab(at + '/#' + keys['test-caller'])
  await until('tablet page', () => tablet.run('!!window.LivekitClient'))
  await tablet.run(`(async () => {
    const k = await import('/keys.js'), L = LivekitClient
    const ws = window.ws = new WebSocket('${at.replace('http', 'ws')}/api/bell'); window.seen = []
    ws.onopen = async () => ws.send(JSON.stringify({ type: 'hello', auth: await k.authOf('${keys['test-tablet']}') }))
    ws.onmessage = async e => { const m = JSON.parse(e.data); seen.push(m.type)
      if (m.type === 'ring') ws.send(JSON.stringify({ type: 'answer', call: m.call }))
      if (m.type === 'talk') { const p = new L.ExternalE2EEKeyProvider(); await p.setKey(await k.callKey('${keys['test-caller']}', m.call))
        const r = window.room = new L.Room({ e2ee: { keyProvider: p, worker: new Worker('/vendor/livekit-client.e2ee.worker.js') } })
        r.on('trackSubscribed', t => document.body.append(t.attach())); await r.setE2EEEnabled(true); await r.connect(m.url, m.token); await r.localParticipant.enableCameraAndMicrophone() } }
  })()`)
  await until('tablet ready', () => tablet.run('seen.includes("ready")'))
  await until('button', () => caller.run('!document.getElementById("begin").hidden'))
  await caller.cdp('Page.bringToFront')
  await caller.run('document.getElementById("begin").click()')
  const size = '(v => v && v.videoWidth && v.currentTime > 1 && v.videoWidth + "x" + v.videoHeight)'
  console.log('the caller sees', await until('picture at the caller', () => caller.run(size + '(document.querySelector("#others video"))')))
  console.log('the tablet sees', await until('picture at the tablet', () => tablet.run(size + '([...document.querySelectorAll("body > video")].at(-1))')))
  const sound = () => tablet.run(`(async () => { const t = [...[...room.remoteParticipants.values()][0].audioTrackPublications.values()][0]; let s; (await t.track.getRTCStatsReport()).forEach(x => { if (x.type === 'inbound-rtp') s = x })
    return s.totalAudioEnergy > 0 && 'energy ' + s.totalAudioEnergy.toFixed(3) + ', encrypted: ' + t.isEncrypted })()`)
  console.log('the tablet hears', await until('sound', sound))
  if (process.argv[2]) fs.writeFileSync(process.argv[2], Buffer.from((await caller.cdp('Page.captureScreenshot')).result.data, 'base64'))
  await caller.run('document.getElementById("end").click()')
  await until('the tablet hears of the end', () => tablet.run('seen.some(x => x === "ended" || x === "left")'), 5)

  // The family's room: two of them, then one more, and the last one is told that nobody is left.
  const people = []
  for (let i = 0; i < 3; i++) {
    const p = await tab(at + '/?' + i + '#f.' + keys['test-family']); people.push(p)
    await until('button', () => p.run('!document.getElementById("begin").hidden')); await p.cdp('Page.bringToFront'); await p.run('document.getElementById("begin").click()')
    await until('in the room', () => p.run('!document.getElementById("mute").hidden'))
    if (!i) console.log('alone:', JSON.stringify(await until('words', () => p.run('document.getElementById("words").textContent'))))
  }
  for (const p of people) { await p.cdp('Page.bringToFront'); await until('two pictures', () => p.run('[...document.querySelectorAll("#others video")].filter(v => v.videoWidth && v.currentTime > 1).length === 2')) }
  console.log('three in the room see each other')
  if (process.argv[2]) fs.writeFileSync(process.argv[2].replace('.png', '-room.png'), Buffer.from((await people[2].cdp('Page.captureScreenshot')).result.data, 'base64'))
  for (const p of people.slice(0, 2)) await p.run('document.getElementById("end").click()')
  await until('nobody left', () => people[2].run('!document.querySelector("#others video") && document.getElementById("words").textContent.startsWith("Gerade ist niemand")'))
  await people[2].run('document.getElementById("end").click()')
  await forget(); console.log('ok: page'); process.exit(0)
} catch (e) { console.error(e.message); await forget?.(); console.error('caller:', await caller?.run('document.getElementById("words").textContent + " | " + document.querySelectorAll("audio,video").length'), '| tablet:', await tablet?.run('JSON.stringify([seen, window.room?.state, [...(room?.remoteParticipants.values() ?? [])].map(p => [...p.trackPublications.values()].map(t => [t.kind, t.isSubscribed]))])').catch(x => x.message)); process.exit(1) }

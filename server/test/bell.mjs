// Tries the doorbell without LiveKit, Cloudflare or a device:  npm test
import { spawn } from 'node:child_process'
import assert from 'node:assert/strict'
import { table } from '../public/info.js'
import { authOf, callKey, hashOf, newSecret } from '../public/keys.js'

const port = 8799, at = `127.0.0.1:${port}`, root = new URL('..', import.meta.url).pathname
const dev = spawn(root + 'node_modules/.bin/wrangler', ['dev', '--port', port, '--persist-to', `/tmp/bell-test-${process.pid}`,
  ...Object.entries({ LOCAL: '1', UNUSED: '1500', ADMIN_KEY: 'test-admin', LIVEKIT_URL: 'wss://example.invalid', LIVEKIT_API_KEY: 'test', LIVEKIT_API_SECRET: 'test' }).flatMap(([k, v]) => ['--var', `${k}:${v}`])],
  { cwd: root, stdio: ['ignore', 'pipe', 'pipe'], detached: true, env: { ...process.env, WRANGLER_SEND_METRICS: 'false' } })
let log = ''
dev.stdout.on('data', d => log += d); dev.stderr.on('data', d => log += d)
const stop = () => { try { process.kill(-dev.pid) } catch {} }
process.on('exit', stop)

const admin = (method, body, key = 'test-admin') => fetch(`http://${at}/api/keys`, { method, body: body && JSON.stringify(body), headers: { Authorization: 'Bearer ' + key } })
async function add(kind, id) { const s = newSecret(); assert.equal((await admin('PUT', { kind, id, hash: await hashOf(await authOf(s)) })).status, 200); return s }
class Side {
  constructor(secret) {
    this.got = []; this.wait = []
    this.ws = new WebSocket(`ws://${at}/api/bell`)
    this.ws.onmessage = e => { const m = e.data === 'pong' ? { type: 'pong' } : JSON.parse(e.data); const w = this.wait.shift(); w ? w(m) : this.got.push(m) }
    this.ws.onopen = async () => this.say({ type: 'hello', auth: await authOf(secret) })
  }
  say(m) { this.ws.send(JSON.stringify(m)) }
  async hear(type) {
    const m = this.got.shift() ?? await new Promise((ok, no) => { this.wait.push(ok); setTimeout(() => no(Error('waited for ' + type)), 5000).unref() })
    assert.equal(m.type, type); return m
  }
}

try {
  for (let i = 0; ; i++) { try { await fetch(`http://${at}/`); break } catch { if (i > 60) throw Error('no server\n' + log); await new Promise(r => setTimeout(r, 500)) } }
  assert.equal((await admin('GET', null, 'wrong')).status, 403)
  const [t, p, q] = [await add('tablet', 'tablet'), await add('person', 'caller-1'), await add('person', 'caller-2')]

  await new Side('wrong-secret-wrong-secret').hear('unknown')
  await new Side(p).hear('away')

  const tablet = new Side(t); await tablet.hear('ready'); assert.equal((await tablet.hear('there')).count, 0)
  tablet.ws.send('ping'); await tablet.hear('pong')

  let caller = new Side(p); await caller.hear('ringing')
  caller.say({ type: 'info' }) // before she answered: nobody is asked, nothing is told
  let ring = await tablet.hear('ring'); assert.equal(ring.person, 'caller-1'); assert.equal(ring.token, undefined)
  await new Side(q).hear('busy')
  tablet.say({ type: 'answer', call: ring.call })
  const [a, b] = [await tablet.hear('talk'), await caller.hear('talk')]
  const access = x => JSON.parse(Buffer.from(x.token.split('.')[1], 'base64url'))
  assert.equal(access(a).video.room, access(b).video.room); assert.notEqual(access(a).sub, access(b).sub)
  assert.equal(await callKey(p, a.call), await callKey(p, b.call)); assert.notEqual(await callKey(p, a.call), await callKey(q, a.call))
  caller.say({ type: 'info' }); await tablet.hear('info')
  tablet.say({ type: 'end', call: a.call }); await caller.hear('ended')

  caller = new Side(p); await caller.hear('ringing'); ring = await tablet.hear('ring')
  tablet.say({ type: 'decline', call: ring.call }); await caller.hear('declined')

  caller = new Side(p); await caller.hear('ringing'); await tablet.hear('ring')
  caller.ws.close(); await tablet.hear('gone')

  // The tablet loses the connection while it rings: it rings on.
  caller = new Side(p); await caller.hear('ringing'); await tablet.hear('ring')
  const again = new Side(t); await again.hear('ready'); await again.hear('there'); await again.hear('ring')
  caller.say({ type: 'end' }); await again.hear('gone')

  // She calls: a link for this one call, which works once.
  const link = newSecret()
  again.say({ type: 'invite', hash: await hashOf(await authOf(link)) }); const { call } = await again.hear('invited')
  await new Side(p).hear('busy')
  const guest = new Side(link); await guest.hear('talk'); assert.equal((await again.hear('talk')).call, call)
  await new Side(link).hear('unknown')
  guest.ws.close(); await again.hear('left')

  // She gives up waiting: the link is dead.
  again.say({ type: 'invite', hash: await hashOf(await authOf(link)) }); const second = await again.hear('invited')
  again.say({ type: 'end', call: second.call }); await new Promise(r => setTimeout(r, 200)); await new Side(link).hear('unknown')

  // The family's room: several at once, she comes and goes, and it is nobody's call.
  again.say({ type: 'room' }); await again.hear('noroom')
  const f = await add('family', 'family')
  const one = new Side(f), r1 = await one.hear('room'); assert.equal((await again.hear('there')).count, 1)
  const two = new Side(f), r2 = await two.hear('room'); assert.equal((await again.hear('there')).count, 2)
  again.say({ type: 'room' }); const r3 = await again.hear('room')
  assert.deepEqual([r1, r2, r3].map(x => access(x).video.room), Array(3).fill(r1.call)); assert.equal(new Set([r1, r2, r3].map(x => access(x).sub)).size, 3)
  assert.equal(r1.call, r3.call); assert.equal(access(r3).sub, 'tablet')
  // "Info": only for whoever asked, and the tablet is asked no more often than that.
  one.say({ type: 'info' }); await again.hear('info'); again.say({ type: 'info', state: { battery: 50 } })
  assert.equal((await one.hear('info')).state.battery, 50); await new Promise(r => setTimeout(r, 200)); assert.equal(two.got.length, 0)
  one.say({ type: 'end' }); assert.equal((await again.hear('there')).count, 1)
  two.ws.close(); assert.equal((await again.hear('there')).count, 0)
  one.ws.close(); await new Promise(r => setTimeout(r, 200)); assert.equal(again.got.length, 0)

  // A new key for the room: not soon after somebody was there, not while somebody is, and taken back if the message did not go out.
  const g = newSecret(), [hf, hg] = [await hashOf(await authOf(f)), await hashOf(await authOf(g))]
  const rekey = async (type = 'rekey') => { again.say({ type, hash: hg }); return (await again.hear('family')).hash }
  assert.equal(await rekey(), hf)
  await new Promise(r => setTimeout(r, 1700))
  const sits = new Side(f); await sits.hear('room'); await again.hear('there'); await new Promise(r => setTimeout(r, 1700))
  assert.equal(await rekey(), hf); sits.say({ type: 'end' }); await again.hear('there'); assert.equal(await rekey(), hf)
  await new Promise(r => setTimeout(r, 1700))
  assert.equal(await rekey(), hg); await new Side(f).hear('unknown')
  assert.equal(await rekey('unkey'), hf); assert.equal(await rekey(), hg)
  const late = new Side(g), other = await late.hear('room'); await again.hear('there'); assert.notEqual(other.call, r1.call)
  again.say({ type: 'room' }); assert.equal((await again.hear('room')).call, other.call)
  assert.equal(await rekey('unkey'), hg) // somebody used it: it stays
  late.say({ type: 'end' }); await again.hear('there')

  // Somebody is taken off the list.
  assert.equal((await admin('DELETE', { id: 'caller-1' })).status, 200); await new Side(p).hear('unknown')
  const words = (state, me) => table(state, me).map(r => r[1] === undefined ? '# ' + r[0] : `${r[0]}: ${r[1]}${r[2] ? ' !' : ''}`)
  assert.ok(words(null).includes('Verbindung: nicht erreichbar !'))
  const state = { version: 1, aid: { bluetooth: true, connected: true, battery: 15 }, volume: 2, volumes: 12, battery: 80, screen: true, seen: true, rings: false, landline: true, remote: true,
    wifi: { dbm: -75, mbit: 100 }, call: { inAid: false, wantsAid: true, losses: 1, size: '1280x720', fps: 8, limit: 'cpu', videoUp: 1500, audioUp: 100, gaps: 0.2, level: 0.1 } }
  for (const row of ['Akku: 15 % !', 'Ton kommt aus: Lautsprecher !', 'Im Anruf abgerissen: 1-mal !', 'Lautstärke: 2 von 12 !', 'WLAN: schwach (-75 dBm, 100 Mbit/s) !', 'Klingel: lautlos !',
    'Bild von dort: 1280x720, 8/s, 1,5 Mbit/s !', 'Bild gebremst: Tablet überlastet !', 'Mikrofon: -20 dB']) assert.ok(words(state).includes(row), row + ' missing in ' + words(state).join(' | '))
  console.log('ok: doorbell')
  process.exit(0)
} catch (e) { console.error(e); console.error(log.slice(-1500)); process.exit(1) }

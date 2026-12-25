// Tries the doorbell without LiveKit, Cloudflare or a device:  npm test
import { spawn } from 'node:child_process'
import assert from 'node:assert/strict'
import { authOf, callKey, hashOf, newSecret } from '../public/keys.js'

const port = 8799, at = `127.0.0.1:${port}`, root = new URL('..', import.meta.url).pathname
const dev = spawn(root + 'node_modules/.bin/wrangler', ['dev', '--port', port, '--persist-to', `/tmp/bell-test-${process.pid}`,
  ...Object.entries({ LOCAL: '1', ADMIN_KEY: 'test-admin', LIVEKIT_URL: 'wss://example.invalid', LIVEKIT_API_KEY: 'test', LIVEKIT_API_SECRET: 'test' }).flatMap(([k, v]) => ['--var', `${k}:${v}`])],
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
  let ring = await tablet.hear('ring'); assert.equal(ring.person, 'caller-1'); assert.equal(ring.token, undefined)
  await new Side(q).hear('busy')
  tablet.say({ type: 'answer', call: ring.call })
  const [a, b] = [await tablet.hear('talk'), await caller.hear('talk')]
  const access = x => JSON.parse(Buffer.from(x.token.split('.')[1], 'base64url'))
  assert.equal(access(a).video.room, access(b).video.room); assert.notEqual(access(a).sub, access(b).sub)
  assert.equal(await callKey(p, a.call), await callKey(p, b.call)); assert.notEqual(await callKey(p, a.call), await callKey(q, a.call))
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
  one.say({ type: 'end' }); assert.equal((await again.hear('there')).count, 1)
  two.ws.close(); assert.equal((await again.hear('there')).count, 0)
  one.ws.close(); await new Promise(r => setTimeout(r, 200)); assert.equal(again.got.length, 0)

  // Somebody is taken off the list.
  assert.equal((await admin('DELETE', { id: 'caller-1' })).status, 200); await new Side(p).hear('unknown')
  console.log('ok: doorbell')
  process.exit(0)
} catch (e) { console.error(e); console.error(log.slice(-1500)); process.exit(1) }

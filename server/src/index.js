// The doorbell of the video calls: it knows who may call, rings the tablet, and hands out access to one room for one call.
// It sees neither sound nor picture, and not the key they are encrypted with (public/keys.js).
import { DurableObject } from 'cloudflare:workers'

const RING_ALIVE = 150_000 // the tablet, and everybody in the family's room, says "ping" every minute; silent for longer means it is not there
const INVITED = 2 * 3600_000 // how long a link in a message can be used
const CHECK = 60_000 // a phone that lost the internet does not say goodbye
const ASKED = 15_000 // so long after a question for "Info" the answers go there
const UNUSED = 24 * 3600_000 // so long without anybody in the family's room, and the tablet may give it a new key
const MOST = 8 // of the family in their room at once

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname
    if (path !== '/api/bell' && path !== '/api/keys') return new Response('Not found', { status: 404 })
    if (path === '/api/keys' && !(await isAdmin(request, env))) return new Response('Forbidden', { status: 403 })
    const homes = env.LOCAL ? env.HOME : env.HOME.jurisdiction('eu')
    return homes.get(homes.idFromName('home')).fetch(request)
  },
}

/** One home: one tablet, the people who may call it, at most one call at a time, and the family's room, which is always open. */
export class Home extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env)
    this.sql = ctx.storage.sql
    this.sql.exec('CREATE TABLE IF NOT EXISTS keys (hash TEXT PRIMARY KEY, kind TEXT NOT NULL, id TEXT NOT NULL, expires INTEGER)')
    this.sql.exec('CREATE TABLE IF NOT EXISTS call (one INTEGER PRIMARY KEY CHECK (one = 1), id TEXT, room TEXT, person TEXT, state TEXT)')
    this.sql.exec('CREATE TABLE IF NOT EXISTS family (one INTEGER PRIMARY KEY CHECK (one = 1), hash TEXT, used INTEGER, before TEXT, beforeUsed INTEGER)')
    ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping', 'pong'))
  }

  async fetch(request) {
    if (new URL(request.url).pathname === '/api/keys') return this.keys(request)
    if (request.headers.get('Upgrade') !== 'websocket') return new Response('WebSocket only', { status: 426 })
    if (this.ctx.getWebSockets().length > 40) return new Response('Too many', { status: 429 })
    const [theirs, ours] = Object.values(new WebSocketPair())
    this.ctx.acceptWebSocket(ours)
    return new Response(null, { status: 101, webSocket: theirs })
  }

  /** For the helper: scripts/people.mjs. Only hashes are kept here, so nobody can call with what is stored. */
  async keys(request) {
    if (request.method === 'GET') return Response.json({ keys: this.sql.exec("SELECT kind, id FROM keys WHERE kind != 'invited' ORDER BY id").toArray(), tablet: !!this.tablet() })
    const { kind, id, hash } = await request.json()
    if (!/^[a-z0-9-]{1,40}$/.test(id ?? '')) return new Response('Bad id', { status: 400 })
    if (request.method === 'DELETE') {
      this.sql.exec('DELETE FROM keys WHERE id = ?', id)
      for (const ws of this.ctx.getWebSockets()) if (who(ws).id === id) ws.close(4003, 'removed')
      return Response.json({ ok: true })
    }
    if (request.method !== 'PUT' || !['person', 'tablet', 'family'].includes(kind) || !isHash(hash)) return new Response('Bad request', { status: 400 })
    this.sql.exec('DELETE FROM keys WHERE id = ?', id)
    this.sql.exec('INSERT INTO keys VALUES (?, ?, ?, NULL)', hash, kind, id)
    return Response.json({ ok: true })
  }

  async webSocketMessage(ws, text) {
    let m
    try { if (typeof text !== 'string' || text.length > 2000) throw 0; m = JSON.parse(text) } catch { return ws.close(4000, 'bad message') }
    const me = who(ws)
    if (!me.kind) return this.enter(ws, m)
    if (me.kind === 'tablet') return this.fromTablet(ws, m)
    if (m.type === 'info') return this.ask(ws, me)
    if (m.type !== 'end') return
    if (me.kind === 'family') this.leaves(ws); else this.end(ws)
  }

  async enter(ws, m) {
    if (m.type !== 'hello' || typeof m.auth !== 'string') return ws.close(4001, 'unknown')
    this.sql.exec('DELETE FROM keys WHERE expires < ?', Date.now())
    const key = this.sql.exec('SELECT * FROM keys WHERE hash = ?', await sha256(m.auth)).toArray()[0]
    if (!key) { send(ws, { type: 'unknown' }); return ws.close(4001, 'unknown') }
    if (key.kind === 'tablet') {
      for (const old of this.ctx.getWebSockets()) if (old !== ws && who(old).kind === 'tablet') { old.serializeAttachment({ kind: 'replaced' }); old.close(4002, 'replaced') }
      ws.serializeAttachment({ kind: 'tablet', id: key.id, since: Date.now() })
      send(ws, { type: 'ready' })
      if (this.key()) send(ws, { type: 'family', hash: this.key().hash })
      send(ws, { type: 'there', count: this.family().length })
      const call = this.call()
      if (call?.state === 'ringing' && this.caller(call.id)) send(ws, { type: 'ring', call: call.id, person: call.person })
      return
    }
    if (key.kind === 'family') { // nobody has to answer: she comes by herself, or is there already
      if (this.family().length >= MOST) { send(ws, { type: 'full' }); return ws.close(1000, 'full') }
      ws.serializeAttachment({ kind: 'family', id: key.id, since: Date.now() })
      this.use()
      send(ws, await this.room(key.hash, 'family-' + crypto.randomUUID()))
      await this.ctx.storage.setAlarm(Date.now() + CHECK)
      return this.tell()
    }
    const tablet = this.tablet()
    const call = this.call()
    if (key.kind === 'invited') { // the tablet is waiting for exactly this person
      if (!tablet || call?.state !== 'inviting' || call.id !== key.id) { send(ws, { type: 'over' }); return ws.close(1000, 'over') }
      ws.serializeAttachment({ kind: 'invited', id: key.id, call: call.id })
      this.sql.exec('DELETE FROM keys WHERE hash = ?', key.hash)
      return this.join(call)
    }
    if (!tablet) { send(ws, { type: 'away' }); return ws.close(1000, 'away') }
    if (call) { send(ws, { type: 'busy' }); return ws.close(1000, 'busy') }
    const id = this.begin(key.id, 'ringing')
    ws.serializeAttachment({ kind: 'person', id: key.id, call: id })
    send(ws, { type: 'ringing' })
    send(tablet, { type: 'ring', call: id, person: key.id })
  }

  async fromTablet(ws, m) {
    if (m.type === 'room') {
      const key = this.key()
      return send(ws, key ? await this.room(key.hash, 'tablet') : { type: 'noroom' })
    }
    const call = this.call()
    if (m.type === 'rekey' || m.type === 'unkey') {
      if (m.type === 'rekey') this.rekey(m.hash); else this.unkey()
      return send(ws, { type: 'family', hash: this.key()?.hash })
    }
    if (m.type === 'invite') { // she calls: the page behind a link in a message is the other side
      if (!isHash(m.hash)) return
      if (call) this.over(call, 'ended')
      const id = this.begin('invited', 'inviting')
      this.sql.exec("DELETE FROM keys WHERE kind = 'invited'")
      this.sql.exec("INSERT INTO keys VALUES (?, 'invited', ?, ?)", m.hash, id, Date.now() + INVITED)
      return send(ws, { type: 'invited', call: id })
    }
    if (m.type === 'info') {
      for (const one of this.ctx.getWebSockets()) if (Date.now() - who(one).asked < ASKED) send(one, { type: 'info', state: m.state })
      return
    }
    if (!call || m.call !== call.id) return
    if (m.type === 'answer' && call.state === 'ringing') return this.join(call)
    if (m.type === 'decline' && call.state === 'ringing') return this.over(call, 'declined', ws)
    if (m.type === 'busy' && call.state === 'ringing') return this.over(call, 'busy', ws)
    if (m.type === 'end') return this.over(call, 'ended', ws)
  }

  async webSocketClose(ws) { this.leaves(ws); this.left(ws) }
  async webSocketError(ws) { this.leaves(ws); this.left(ws) }

  /** "Info" is open on somebody's page: the tablet says how it is, and only as long as it is asked. Before she answered, a caller learns nothing. */
  ask(ws, me) {
    const call = this.stored()
    if (me.kind !== 'family' && !(call?.state === 'talking' && call.id === me.call)) return
    ws.serializeAttachment({ ...me, asked: Date.now() })
    const tablet = this.tablet()
    send(tablet ?? ws, tablet ? { type: 'info' } : { type: 'info', state: null })
  }

  // ---------- The family's room ----------

  /** Always the same room, so that a phone or the tablet can come back to it after a lost connection. */
  async room(hash, identity) {
    const id = 'family-' + (await sha256('room ' + hash)).slice(0, 32)
    return { type: 'room', call: id, url: this.env.LIVEKIT_URL, token: await access(this.env, id, identity) }
  }

  /** The key of the room, and when somebody of the family was there last (or it was made). */
  key() {
    const hash = this.sql.exec("SELECT hash FROM keys WHERE kind = 'family'").toArray()[0]?.hash
    if (!hash) return
    const now = this.sql.exec('SELECT * FROM family').toArray()[0]
    if (now?.hash === hash) return now
    this.sql.exec('INSERT OR REPLACE INTO family VALUES (1, ?, ?, NULL, NULL)', hash, Date.now()) // made by the helper
    return this.key()
  }

  use() { if (this.key()) this.sql.exec('UPDATE family SET used = ?, before = NULL', Date.now()) }

  /** The tablet made a new key, and is about to send the link. Only if nobody can be surprised by it: otherwise the old one stays. */
  rekey(hash) {
    const now = this.key()
    this.sql.exec('UPDATE family SET before = NULL') // what is taken back is only this one
    if (!now || !isHash(hash) || this.family().length || Date.now() - now.used < (this.env.LOCAL && +this.env.UNUSED || UNUSED)) return
    this.sql.exec("UPDATE keys SET hash = ? WHERE kind = 'family'", hash)
    this.sql.exec('UPDATE family SET hash = ?, used = ?, before = ?, beforeUsed = ?', hash, Date.now(), now.hash, now.used)
  }

  /** The message with the new link did not go out: the old one, which everybody has, is good again. */
  unkey() {
    const now = this.key()
    if (!now?.before || this.family().length) return
    this.sql.exec("UPDATE keys SET hash = ? WHERE kind = 'family'", now.before)
    this.sql.exec('UPDATE family SET hash = ?, used = ?, before = NULL', now.before, now.beforeUsed)
  }

  family() { return this.ctx.getWebSockets().filter(ws => who(ws).kind === 'family' && this.alive(ws)) }

  tell() { const tablet = this.tablet(); if (tablet) send(tablet, { type: 'there', count: this.family().length }) }

  leaves(ws) {
    if (who(ws).kind !== 'family') return
    ws.serializeAttachment({ kind: 'gone' })
    this.use()
    this.tell()
  }

  async alarm() {
    const all = this.ctx.getWebSockets().filter(ws => who(ws).kind === 'family')
    for (const ws of all) if (!this.alive(ws)) { this.leaves(ws); ws.close(1000, 'silent') }
    if (this.family().length) await this.ctx.storage.setAlarm(Date.now() + CHECK)
  }

  /** The caller gave up or lost the connection. A call that is going on goes on: its sound does not come through here. */
  left(ws) {
    const call = this.stored()
    if (call && who(ws).call === call.id) this.over(call, call.state === 'ringing' ? 'gone' : 'left', ws)
  }

  end(ws) {
    const call = this.call()
    if (call && who(ws).call === call.id) this.over(call, call.state === 'ringing' ? 'gone' : 'ended', ws)
  }

  /** Both get access at the same moment; before that nobody can see or hear her. */
  async join(call) {
    this.sql.exec("UPDATE call SET state = 'talking' WHERE id = ?", call.id)
    const caller = this.caller(call.id)
    const tablet = this.tablet()
    if (!caller || !tablet) return this.over(call, 'ended')
    const [a, b] = await Promise.all([access(this.env, call.room, 'tablet'), access(this.env, call.room, 'caller')])
    send(tablet, { type: 'talk', call: call.id, url: this.env.LIVEKIT_URL, token: a })
    send(caller, { type: 'talk', call: call.id, url: this.env.LIVEKIT_URL, token: b })
  }

  begin(person, state) {
    const id = crypto.randomUUID()
    this.sql.exec('INSERT OR REPLACE INTO call VALUES (1, ?, ?, ?, ?)', id, 'call-' + crypto.randomUUID(), person, state)
    return id
  }

  over(call, why, except) {
    this.sql.exec('DELETE FROM call')
    this.sql.exec("DELETE FROM keys WHERE kind = 'invited'")
    for (const ws of [this.tablet(), this.caller(call.id)]) if (ws && ws !== except) send(ws, { type: why, call: call.id })
  }

  stored() { return this.sql.exec('SELECT * FROM call').toArray()[0] }

  /** A call whose two sides are both gone is no reason to be busy. */
  call() {
    const call = this.stored()
    if (!call || this.caller(call.id) || (call.state === 'inviting' && this.tablet())) return call
    this.sql.exec('DELETE FROM call')
  }

  caller(call) { return this.ctx.getWebSockets().find(ws => who(ws).call === call && ws.readyState === 1) }

  tablet() {
    return this.ctx.getWebSockets().find(ws => who(ws).kind === 'tablet' && this.alive(ws))
  }

  alive(ws) {
    return ws.readyState === 1 && Date.now() - Math.max(who(ws).since, this.ctx.getWebSocketAutoResponseTimestamp(ws)?.getTime() ?? 0) < RING_ALIVE
  }
}

const who = ws => ws.deserializeAttachment() ?? {}
const send = (ws, m) => { try { ws.send(JSON.stringify(m)) } catch { /* just closed */ } }
const isHash = h => /^[0-9a-f]{64}$/.test(h ?? '')
const bytes = s => new TextEncoder().encode(s)
const sha256 = async s => [...new Uint8Array(await crypto.subtle.digest('SHA-256', bytes(s)))].map(b => b.toString(16).padStart(2, '0')).join('')

async function isAdmin(request, env) {
  const given = request.headers.get('Authorization')?.replace(/^Bearer /, '') ?? ''
  if (!env.ADMIN_KEY) return false
  return (await sha256(given)) === (await sha256(env.ADMIN_KEY)) // hashes, so that the time it takes tells nothing
}

/** LiveKit's access: this room only, and to be used within ten minutes. */
async function access(env, room, identity) {
  const part = o => btoa(JSON.stringify(o)).replace(/=+$/, '').replaceAll('+', '-').replaceAll('/', '_')
  const now = Math.floor(Date.now() / 1000)
  const body = part({ alg: 'HS256', typ: 'JWT' }) + '.' + part({
    iss: env.LIVEKIT_API_KEY, sub: identity, nbf: now - 60, exp: now + 600,
    video: { room, roomJoin: true, canPublish: true, canSubscribe: true, canPublishData: false },
  })
  const key = await crypto.subtle.importKey('raw', bytes(env.LIVEKIT_API_SECRET), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign'])
  const sign = new Uint8Array(await crypto.subtle.sign('HMAC', key, bytes(body)))
  return body + '.' + btoa(String.fromCharCode(...sign)).replace(/=+$/, '').replaceAll('+', '-').replaceAll('/', '_')
}

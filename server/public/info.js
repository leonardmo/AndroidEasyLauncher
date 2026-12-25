// The words for the button "Info": what the tablet says about itself (VideoInfo.kt), and what this browser measures.
// A row is [name, value, bad]; a heading only [name].
const speed = k => k == null ? '…' : k >= 1000 ? (k / 1000).toFixed(1).replace('.', ',') + ' Mbit/s' : k + ' kbit/s'
const comma = n => String(n).replace('.', ',')
const LIMITS = { bandwidth: 'Leitung zu langsam', cpu: 'Tablet überlastet' }

export function table(s, me) {
  if (!s) return [['Tablet'], ['Verbindung', 'nicht erreichbar', true], ...my(me)]
  const a = s.aid ?? {}, c = s.call
  const rows = [['Hörgerät']]
  const add = (name, value, bad = false) => rows.push([name, value, bad])
  add('Verbindung', a.connected ? (a.telephoneOnly ? 'nur Telefonkanal' : 'verbunden') : a.searching ? 'wird gesucht' : a.bluetooth ? 'nicht gefunden' : 'getrennt, Bluetooth aus', !a.connected || a.telephoneOnly)
  if (a.name) add(a.connected ? 'Gerät' : 'Zuletzt', a.name)
  if (a.battery != null) add('Akku', a.battery + ' %', a.battery < 20)
  if (c) {
    if (c.inAid != null) add('Ton kommt aus', c.inAid ? 'Hörgerät' : 'Lautsprecher', c.inAid !== !!(a.connected && c.wantsAid))
    add('Im Anruf abgerissen', c.losses + '-mal', c.losses > 0)
    if (c.stutter != null) add('Wiedergabe gestockt', c.stutter + '-mal')
  }
  rows.push(['Tablet'])
  add('Lautstärke', `${s.volume} von ${s.volumes}`, s.volume < s.volumes / 3)
  if (c?.level != null) { const db = Math.round(20 * Math.log10(Math.max(c.level, 0.001))); add('Mikrofon', c.level <= 0.001 ? 'still' : db + ' dB') }
  add('Zeigt', !s.screen ? 'Bildschirm aus' : s.seen ? 'den Anruf' : 'etwas anderes', !!c && !(s.screen && s.seen))
  add('Akku', s.battery + ' %' + (s.charging ? ', lädt' : ''), s.battery < 20 && !s.charging)
  if (s.wifi) add('WLAN', `${s.wifi.dbm >= -60 ? 'gut' : s.wifi.dbm >= -70 ? 'mittel' : 'schwach'} (${s.wifi.dbm} dBm, ${s.wifi.mbit} Mbit/s)`, s.wifi.dbm < -70)
  if (s.heat >= 2) add('Wärme', s.heat >= 3 ? 'heiß' : 'warm', true)
  add('Klingel', s.rings ? 'laut' : 'lautlos', !s.rings)
  add('Festnetz', s.landline ? 'angemeldet' : 'nicht angemeldet', !s.landline)
  add('Fernhilfe', s.remote ? 'bereit' : 'nicht bereit', !s.remote)
  add('Version', String(s.version))
  if (!c) { rows.push(['Anruf']); add('Tablet', 'nicht im Raum'); return [...rows, ...my(me)] }
  rows.push(['Leitung des Tablets'])
  add('Bild von dort', `${c.size}, ${c.fps}/s, ${speed(c.videoUp)}`, c.fps < 12)
  if (LIMITS[c.limit]) add('Bild gebremst', LIMITS[c.limit], true)
  add('Ton von dort', speed(c.audioUp) + (c.lossUp ? `, ${comma(c.lossUp)} % verloren` : ''), c.lossUp > 5)
  add('Bild dorthin', speed(c.videoDown))
  add('Ton dorthin', speed(c.audioDown) + (c.gaps == null ? '' : `, ${comma(c.gaps)} % Lücken`), c.gaps > 3)
  if (c.rtt != null) add('Hin und zurück', c.rtt + ' ms', c.rtt > 300)
  return [...rows, ...my(me)]
}

function my(me) {
  if (!me) return []
  const rows = [['Bei mir']]
  if (me.size) rows.push(['Bild vom Tablet', `${me.size}, ${me.fps}/s, ${speed(me.videoDown)}`, me.fps < 12])
  if (me.audioDown != null) rows.push(['Ton vom Tablet', speed(me.audioDown) + (me.gaps == null ? '' : `, ${comma(me.gaps)} % Lücken`), me.gaps > 3])
  rows.push(['Ich sende', speed(me.up)])
  if (me.rtt != null) rows.push(['Hin und zurück', me.rtt + ' ms', me.rtt > 300])
  return rows
}

let before = {}

/** What arrives here from the tablet, and what leaves. Speeds are those since the last time. */
export async function mine(room) {
  const reports = async p => p ? Promise.all([...p.trackPublications.values()].map(async t => [...(await t.track?.getRTCStatsReport())?.values() ?? []])).then(x => x.flat()).catch(() => []) : []
  const tablet = [...room.remoteParticipants.values()].find(p => p.identity === 'tablet') ?? (room.remoteParticipants.size === 1 ? [...room.remoteParticipants.values()][0] : null)
  const [there, own] = await Promise.all([reports(tablet), reports(room.localParticipant)])
  const see = there.find(x => x.type === 'inbound-rtp' && x.kind === 'video'), hear = there.find(x => x.type === 'inbound-rtp' && x.kind === 'audio')
  const now = { at: Date.now(), video: see?.bytesReceived, audio: hear?.bytesReceived, samples: hear?.totalSamplesReceived, gaps: hear?.concealedSamples, up: own.filter(x => x.type === 'outbound-rtp').reduce((n, x) => n + x.bytesSent, 0) }
  const old = before, seconds = (now.at - old.at) / 1000
  before = now
  const since = k => seconds > 0.5 && seconds < 20 && now[k] >= old[k] ? now[k] - old[k] : null
  const rate = k => since(k) == null ? null : Math.round(since(k) * 8 / 1000 / seconds)
  const pair = own.find(x => x.type === 'candidate-pair' && x.nominated && x.currentRoundTripTime != null)
  return {
    size: see?.frameWidth && `${see.frameWidth}x${see.frameHeight}`, fps: Math.round(see?.framesPerSecond ?? 0), videoDown: rate('video'), up: rate('up'),
    audioDown: hear ? rate('audio') : null, gaps: since('samples') ? Math.round(since('gaps') / since('samples') * 1000) / 10 : null,
    rtt: pair && Math.round(pair.currentRoundTripTime * 1000),
  }
}

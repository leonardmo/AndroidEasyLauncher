import { authOf, callKey } from './keys.js'
import { mine, table } from './info.js'

const $ = id => document.getElementById(id)
const say = words => { $('words').textContent = words }
const invited = location.hash.startsWith('#i.') // she calls, and is waiting: the link is good for this one call
const family = location.hash.startsWith('#f.') // the room that is always open: whoever comes is there, nobody has to answer
const secret = location.hash.slice(invited || family ? 3 : 1)
const ALONE = 15 * 60_000 // then the camera goes off by itself
let bell, room, key, tracks = [], front = true, alone

const MESSAGES = {
  away: 'Das Tablet ist gerade nicht erreichbar.\nBitte später noch einmal versuchen.',
  busy: 'Es wird gerade gesprochen.',
  declined: 'Gerade passt es nicht.',
  over: 'Dieser Anruf ist schon vorbei.',
  unknown: 'Dieser Link gilt nicht mehr.',
  renewed: 'Dieser Link gilt nicht mehr.\nDer neueste steht im Chat.',
  ended: 'Aufgelegt.',
  lost: 'Die Verbindung ist abgebrochen.',
  full: 'Es sind schon zu viele da.',
  nobody: 'Es ist niemand gekommen.',
}

function show(state) {
  $('begin').hidden = state !== 'ready'
  $('end').hidden = state === 'ready'
  $('mute').hidden = $('turn').hidden = $('more').hidden = state !== 'talking'
  if (state !== 'talking') $('info').hidden = true
}

async function begin() {
  show('calling')
  say('Kamera und Mikrofon …')
  const now = room = makeRoom()
  try {
    // Asked before it rings, so that she never answers somebody who still has to allow the microphone.
    const made = await now.localParticipant.createTracks({ audio: true, video: true })
    if (now !== room) return made.forEach(t => t.stop()) // hung up meanwhile
    tracks = made
    showOwn()
  } catch (e) {
    console.error(e)
    if (now !== room) return
    return finish('Bitte Kamera und Mikrofon erlauben\nund noch einmal versuchen.')
  }
  say('Verbinde …')
  const auth = await authOf(secret)
  if (now !== room) return
  ring(auth)
}

function ring(auth) {
  const mine = bell = new WebSocket(location.origin.replace(/^http/, 'ws') + '/api/bell')
  mine.onopen = () => mine.send(JSON.stringify({ type: 'hello', auth }))
  mine.onmessage = e => { if (mine === bell && e.data !== 'pong') heard(JSON.parse(e.data)).catch(x => { console.error(x); if (mine === bell) finish(MESSAGES.lost) }) }
  mine.onclose = () => {
    if (mine !== bell) return
    // The call itself does not need the doorbell; but it has to know who is in the family's room.
    if (family && room?.state === 'connected') setTimeout(() => { if (mine === bell) ring(auth) }, 5000)
    else if (room?.state !== 'connected') finish(MESSAGES.lost)
  }
}

async function heard(m) {
  if (m.type === 'info') return inform(m.state)
  if (m.type === 'ringing') say('Es klingelt …')
  else if (m.type === 'talk' || m.type === 'room') {
    if (room.state === 'connected') return // only the doorbell was lost
    say('Verbinde …')
    await key.setKey(await callKey(secret, m.call))
    await room.setE2EEEnabled(true)
    await room.connect(m.url, m.token)
    await Promise.all(tracks.map(t => room.localParticipant.publishTrack(t)))
    show('talking')
    if (family) look()
  } else if (m.type !== 'left') finish(family && m.type === 'unknown' ? MESSAGES.renewed : MESSAGES[m.type] ?? MESSAGES.lost)
}

function makeRoom() {
  const { Room, RoomEvent, ExternalE2EEKeyProvider, VideoPresets } = LivekitClient
  key = new ExternalE2EEKeyProvider()
  const r = new Room({
    e2ee: { keyProvider: key, worker: new Worker('vendor/livekit-client.e2ee.worker.js') },
    audioCaptureDefaults: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
    videoCaptureDefaults: { resolution: VideoPresets.h720.resolution, facingMode: 'user' },
    publishDefaults: { audioPreset: { maxBitrate: 96_000 }, dtx: false, simulcast: false, videoCodec: 'vp8', videoEncoding: { maxBitrate: 2_500_000, maxFramerate: 30 } },
  })
  const shown = new Map() // kept here: a track that ended no longer says where it was shown
  r.on(RoomEvent.TrackSubscribed, t => {
    const e = t.attach()
    shown.set(t, e)
    if (t.kind === 'video') { e.playsInline = true; $('others').append(e); say(''); arrange() } else document.body.append(e)
  })
  r.on(RoomEvent.TrackUnsubscribed, t => { t.detach(); shown.get(t)?.remove(); shown.delete(t); arrange() })
  r.on(RoomEvent.ParticipantConnected, () => family ? look() : say(''))
  // Hanging up comes over the doorbell. Without that she only lost the connection for a moment.
  r.on(RoomEvent.ParticipantDisconnected, () => { if (family) return look(); say('Einen Moment …'); setTimeout(() => { if (r === room && !r.remoteParticipants.size) finish(MESSAGES.lost) }, 15_000) })
  r.on(RoomEvent.Reconnecting, () => say('Verbindung wird wiederhergestellt …'))
  r.on(RoomEvent.Reconnected, () => family ? look() : say(''))
  r.on(RoomEvent.EncryptionError, e => console.error('encryption', e))
  r.on(RoomEvent.Disconnected, () => { if (r === room) finish(MESSAGES.lost) })
  return r
}

function arrange() {
  const n = $('others').childElementCount
  $('others').classList.toggle('several', n > 1)
  $('others').classList.toggle('many', n > 2)
}

/** Alone in the family's room: said at once, and not for hours with the camera on. */
function look() {
  clearTimeout(alone)
  if (!room) return
  if (room.remoteParticipants.size) return say('')
  say('Gerade ist niemand da.\nSobald jemand kommt, geht es los.')
  alone = setTimeout(() => finish(MESSAGES.nobody), ALONE)
}

const camera = () => tracks.find(t => t.kind === 'video')
function showOwn() { camera()?.attach($('own')); $('own').classList.toggle('front', front); $('own').hidden = false }

function finish(words) {
  const [b, r] = [bell, room]
  bell = room = undefined
  clearTimeout(alone)
  if (b?.readyState === 1) b.send('{"type":"end"}')
  b?.close()
  r?.disconnect()
  tracks.forEach(t => t.stop())
  tracks = []
  $('own').hidden = true
  $('others').replaceChildren()
  arrange()
  $('mute').textContent = 'Mikrofon aus'
  front = true
  say(words)
  show('ready')
}

$('begin').onclick = begin
$('end').onclick = () => finish(MESSAGES.ended)
$('mute').onclick = async () => {
  const on = !room.localParticipant.isMicrophoneEnabled
  await room.localParticipant.setMicrophoneEnabled(on)
  $('mute').textContent = on ? 'Mikrofon aus' : 'Mikrofon an'
}
$('turn').onclick = async () => {
  front = !front
  await camera().restartTrack({ facingMode: front ? 'user' : 'environment' })
  showOwn()
}

// For whoever helps: how the tablet, the hearing aid and the line are. Asked for only while it is open.
const ask = () => { if (!$('info').hidden && bell?.readyState === 1) bell.send('{"type":"info"}') }
setInterval(ask, 3000)
$('more').onclick = () => {
  $('info').hidden = !$('info').hidden
  if ($('info').hidden) return
  $('info').textContent = 'Wird geholt …'
  ask()
}
async function inform(state) {
  if ($('info').hidden || !room) return
  const rows = table(state, await mine(room))
  $('info').replaceChildren(...rows.map(([name, value, bad]) => {
    if (value === undefined) return Object.assign(document.createElement('h2'), { textContent: name })
    const p = document.createElement('p')
    p.append(Object.assign(document.createElement('span'), { textContent: name }), Object.assign(document.createElement('span'), { textContent: value, className: bad ? 'bad' : '' }))
    return p
  }))
}

setInterval(() => { if (family && bell?.readyState === 1) bell.send('ping') }, 30_000)

$('own').hidden = true
if (invited) $('begin').textContent = 'Annehmen'
if (family) { $('begin').textContent = 'Beitreten'; document.title = 'Familie' }
if (secret.length < 20) { say(MESSAGES.unknown); $('end').hidden = true } else { say(family ? 'Familie' : 'Videoanruf'); show('ready') }

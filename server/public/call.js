import { authOf, callKey } from './keys.js'

const $ = id => document.getElementById(id)
const say = words => { $('words').textContent = words }
const invited = location.hash.startsWith('#i.') // she calls, and is waiting: the link is good for this one call
const secret = location.hash.slice(invited ? 3 : 1)
let bell, room, key, tracks = [], front = true

const MESSAGES = {
  away: 'Das Tablet ist gerade nicht erreichbar.\nBitte später noch einmal versuchen.',
  busy: 'Es wird gerade gesprochen.',
  declined: 'Gerade passt es nicht.',
  over: 'Dieser Anruf ist schon vorbei.',
  unknown: 'Dieser Link gilt nicht mehr.',
  ended: 'Aufgelegt.',
  lost: 'Die Verbindung ist abgebrochen.',
}

function show(state) {
  $('begin').hidden = state !== 'ready'
  $('end').hidden = state === 'ready'
  $('mute').hidden = $('turn').hidden = state !== 'talking'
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
  const mine = bell = new WebSocket(location.origin.replace(/^http/, 'ws') + '/api/bell')
  mine.onopen = () => mine.send(JSON.stringify({ type: 'hello', auth }))
  mine.onmessage = e => { if (mine === bell && e.data !== 'pong') heard(JSON.parse(e.data)).catch(x => { console.error(x); if (mine === bell) finish(MESSAGES.lost) }) }
  mine.onclose = () => { if (mine === bell && room?.state !== 'connected') finish(MESSAGES.lost) }
}

async function heard(m) {
  if (m.type === 'ringing') say('Es klingelt …')
  else if (m.type === 'talk') {
    say('Verbinde …')
    await key.setKey(await callKey(secret, m.call))
    await room.setE2EEEnabled(true)
    await room.connect(m.url, m.token)
    await Promise.all(tracks.map(t => room.localParticipant.publishTrack(t)))
    show('talking')
  } else if (m.type !== 'left') finish(MESSAGES[m.type] ?? MESSAGES.lost)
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
  r.on(RoomEvent.TrackSubscribed, t => { t.kind === 'video' ? t.attach($('other')) : document.body.append(t.attach()); if (t.kind === 'video') say('') })
  r.on(RoomEvent.TrackUnsubscribed, t => t.detach().forEach(e => { if (e !== $('other')) e.remove() }))
  r.on(RoomEvent.ParticipantConnected, () => say(''))
  // Hanging up comes over the doorbell. Without that she only lost the connection for a moment.
  r.on(RoomEvent.ParticipantDisconnected, () => { say('Einen Moment …'); setTimeout(() => { if (r === room && !r.remoteParticipants.size) finish(MESSAGES.lost) }, 15_000) })
  r.on(RoomEvent.Reconnecting, () => say('Verbindung wird wiederhergestellt …'))
  r.on(RoomEvent.Reconnected, () => say(''))
  r.on(RoomEvent.EncryptionError, e => console.error('encryption', e))
  r.on(RoomEvent.Disconnected, () => { if (r === room) finish(MESSAGES.lost) })
  return r
}

const camera = () => tracks.find(t => t.kind === 'video')
function showOwn() { camera()?.attach($('own')); $('own').classList.toggle('front', front); $('own').hidden = false }

function finish(words) {
  const [b, r] = [bell, room]
  bell = room = undefined
  if (b?.readyState === 1) b.send('{"type":"end"}')
  b?.close()
  r?.disconnect()
  tracks.forEach(t => t.stop())
  tracks = []
  $('own').hidden = true
  $('other').srcObject = null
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

$('own').hidden = true
if (invited) $('begin').textContent = 'Annehmen'
if (secret.length < 20) { say(MESSAGES.unknown); $('end').hidden = true } else { say('Videoanruf'); show('ready') }

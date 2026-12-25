# Video-Test

A small separate app for one question: how good is a video call of our own, over [LiveKit](https://livekit.io), with the sound where
we want it? It is the tablet's side; the other side is the page behind a personal link. The launcher has these
calls itself now (`Video.kt`); this app remains for comparing ways of sound. Both use the tablet's key and throw each other out: remove it after testing.

1. Set up the doorbell: `server/README.md`.
2. `scripts/dev/video-test/install.sh <serial>`
3. `node scripts/dev/video-test/call.mjs <serial>` gives the app the tablet's key and opens it: "Bereit, wartet auf einen Anruf".
   The cable is not needed any more after this. The app must stay open.
4. Open a personal link on a phone and tap "Anrufen"; on the tablet "Annehmen".

| Button | Sound | Microphone, echo |
| --- | --- | --- |
| Hörgerät | music channel (A2DP), no call mode | microphone of the device; there is no echo to remove |
| Lautsprecher | call mode | removed by the device |
| Lautsprecher 2 | as for music | ordinary recording, echo removed by WebRTC |
| Lautsprecher 3 | as for music | recording for speech recognition, which Samsung changes least; echo removed by WebRTC |

Changing the way connects anew. The page shows what is measured, not what was asked for; the same lines are in `adb logcat -s VideoTest`.
On Samsung only the driver's log tells which microphone is really used: `adb logcat | grep audio_hw_route` (see `AGENTS.md`).

`call.mjs … --tone` sends a test tone instead of the microphone. Not while the other side sends one too: each would remove the other's as echo.

Sound and picture are encrypted from device to device (`e2eeOptions`); the server only passes them on.

`adb shell am start -n de.einfach.videotest/.MainActivity --ez measure true` compares the ways of recording (`Microphones.kt`). On the tablet
"Lautsprecher" sounds muffled: Samsung's own echo removal takes far more than the echo.

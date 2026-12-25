# Video-Test

A small separate app for one question: how good is a video call of our own, over [LiveKit](https://livekit.io), with the caller in the
hearing aid and the microphone of the tablet? The same app runs on both devices. It does not touch the launcher.

1. Make a project at cloud.livekit.io and an API key. Put `LIVEKIT_URL`, `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET` into a file
   **outside** the repository: `../EinfachStart-private/livekit.env`, or wherever `EINFACH_LIVEKIT` points to.
2. `scripts/dev/video-test/install.sh <serial> <serial>`
3. `node scripts/dev/video-test/call.mjs <serial> tablet` and `… <serial> caller`: gives each device access to one room for a day.
   The API key stays on the computer. Cables are not needed any more after this.
4. "Verbinden" on both.

| Button | Sound | Microphone, echo |
| --- | --- | --- |
| Hörgerät | music channel (A2DP), no call mode | microphone of the device; there is no echo to remove |
| Lautsprecher | call mode | removed by the device |
| Lautsprecher 2 | as for music | removed by WebRTC |

Changing the way connects anew. The page shows what is measured, not what was asked for; the same lines are in `adb logcat -s VideoTest`.
On Samsung only the driver's log tells which microphone is really used: `adb logcat | grep audio_hw_route` (see `AGENTS.md`).

`call.mjs … --tone` sends a test tone instead of the microphone. Not on both sides at once: each would remove the other's tone as echo.
Two emulators with cameras are too much for most computers; a browser with a made-up camera as the other side is lighter.

Sound and picture are encrypted from device to device (`e2eeOptions`); the server only passes them on.

#!/usr/bin/env python3
"""Stands in for OpenRouter's transcription while testing on an emulator, so that no key and no microphone is needed.

  fake-openrouter.py <serial> "Was angeblich gesagt wurde"     runs until stopped with Ctrl-C
  fake-openrouter.py <serial> --fail                           answers with an error

It tells the app on that emulator where to find it, and cleans up afterwards.
"""
import base64
import http.server
import json
import signal
import subprocess
import sys

serial, said = sys.argv[1:3]
if not serial.startswith("emulator-"):
    sys.exit("Emulators only.")
PORT = 8907
inside = lambda command: subprocess.run(["adb", "-s", serial, "shell", f"run-as de.einfach.start sh -c '{command}'"], check=True)


class Handler(http.server.BaseHTTPRequestHandler):
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if "input_audio" in body:
            sound = base64.b64decode(body["input_audio"]["data"])
            print(f"{body['model']}: {(len(sound) - 44) / 32000:.1f} s, {sound[:4]}", flush=True)
        answer = json.dumps({"text": said}).encode()
        self.send_response(500 if said == "--fail" else 200)
        self.send_header("Content-Length", str(len(answer)))
        self.end_headers()
        self.wfile.write(answer)

    def log_message(self, *_):
        pass


if subprocess.run(["adb", "-s", serial, "shell", "run-as de.einfach.start ls no_backup/openrouter-key"], capture_output=True).returncode == 0:
    sys.exit("There is a real key on this emulator; it stays as it is.")
subprocess.run(["adb", "-s", serial, "reverse", f"tcp:{PORT}", f"tcp:{PORT}"], check=True)
inside(f"mkdir -p no_backup; echo -n test > no_backup/openrouter-key; echo -n http://localhost:{PORT} > no_backup/openrouter-key-host")
# Also when it runs in the background, where a shell lets Ctrl-C be ignored.
for s in (signal.SIGINT, signal.SIGTERM):
    signal.signal(s, signal.default_int_handler)
try:
    http.server.ThreadingHTTPServer(("127.0.0.1", PORT), Handler).serve_forever()
except KeyboardInterrupt:
    pass
finally:
    inside("rm -f no_backup/openrouter-key no_backup/openrouter-key-host")

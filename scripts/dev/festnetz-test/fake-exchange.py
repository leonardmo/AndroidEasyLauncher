#!/usr/bin/env python3
"""A stand-in for the telephone exchange, to test the app on an emulator without reaching anybody.

  fake-exchange.py             runs it; in the app: server 10.0.2.2:5070, any number, password "geheim", TCP
  fake-exchange.py call        calls the app      cancel   the caller gives up (or another telephone answered)
  fake-exchange.py bye         the other side hangs up
  fake-exchange.py second      calls while there is a call already

For a real tablet in the same Wi-Fi: HOST=<address of this computer> fake-exchange.py, and that address as server.

HD=1 in front speaks G.722 first, as Telekom does for HD calls (then without loudness).

Numbers ending in 99 are busy. Everything said is echoed back. Whatever the app answers is printed; REFUSED would stop the other telephones ringing.
"""
import hashlib
import math
import os
import re
import socket
import sys
import threading
import time

HOST, SIP, CONTROL, RTP = os.environ.get("HOST", "10.0.2.2"), 5070, 5071, 41000
LISTEN = "127.0.0.1" if HOST == "10.0.2.2" else HOST
HD = os.environ.get("HD") == "1"
PASSWORD, REALM, NONCE = "geheim", "tel.t-online.de", "abc123"

if len(sys.argv) > 1:
    socket.socket(socket.AF_INET, socket.SOCK_DGRAM).sendto(sys.argv[1].encode(), ("127.0.0.1", CONTROL))
    sys.exit()

SDP = (f"v=0\r\no=- 1 1 IN IP4 {HOST}\r\ns=-\r\nc=IN IP4 {HOST}\r\nt=0 0\r\nm=audio {RTP} RTP/AVP {'9 8' if HD else '8'} 101\r\n"
       "a=rtpmap:9 G722/8000\r\n"
       "a=rtpmap:8 PCMA/8000\r\na=rtpmap:101 telephone-event/8000\r\na=sendrecv\r\n")
phone = None      # socket of the registered app
contact = ""      # where it wants to be called
dialog = {}       # the one call there is
packets = 0
loud = []         # how loud the app was, packet by packet


def say(*words):
    print(time.strftime("%H:%M:%S"), *words, flush=True)


def md5(text):
    return hashlib.md5(text.encode()).hexdigest()


def header(message, name):
    found = re.search(rf"^{name}\s*:\s*(.*?)\r?$", message, re.M | re.I)
    return found.group(1) if found else ""


def reply(sock, message, status, extra="", body=""):
    vias = "".join(f"Via: {v}\r\n" for v in re.findall(r"^Via\s*:\s*(.*?)\r?$", message, re.M | re.I))
    to = header(message, "To")
    if "tag=" not in to and not status.startswith("100"):
        to += ";tag=exchange"
    send(sock, f"SIP/2.0 {status}\r\n{vias}From: {header(message, 'From')}\r\nTo: {to}\r\n"
               f"Call-ID: {header(message, 'Call-ID')}\r\nCSeq: {header(message, 'CSeq')}\r\n{extra}", body)


def send(sock, head, body=""):
    kind = "Content-Type: application/sdp\r\n" if body else ""
    sock.sendall(f"{head}{kind}Content-Length: {len(body)}\r\n\r\n{body}".encode())


def allowed(message, method):
    given = dict(re.findall(r'(\w+)="?([^",]+)"?', header(message, "(?:Proxy-)?Authorization")))
    if "response" not in given:
        return False
    first, second = md5(f"{given['username']}:{REALM}:{PASSWORD}"), md5(f"{method}:{given['uri']}")
    middle = f":{given['nc']}:{given['cnonce']}:{given['qop']}" if "qop" in given else ""
    return md5(f"{first}:{NONCE}{middle}:{second}") == given["response"]


def request(method, branch):
    tag = f";tag={dialog['tag']}" if dialog.get("tag") else ""
    number = {"INVITE": 1, "ACK": 1, "CANCEL": 1}.get(method, 2)
    return (f"{method} {dialog['uri']} SIP/2.0\r\nVia: SIP/2.0/TCP {HOST}:{SIP};branch=z9hG4bK{branch}-{dialog['id']}\r\nMax-Forwards: 70\r\n"
            f"From: {dialog['me']}\r\nTo: {dialog['app']}{tag}\r\nCall-ID: {dialog['id']}\r\nCSeq: {number} {method}\r\n"
            f"Contact: <sip:exchange@{HOST}:{SIP};transport=tcp>\r\n")


def handle(sock, message):
    global phone, contact, packets
    first = message.split("\r\n", 1)[0]
    if first.startswith("SIP/2.0"):
        code, method = int(first.split()[1]), header(message, "CSeq").split()[-1]
        say("app answers", method, first[8:])
        if method == "INVITE" and code >= 200:
            tag = re.search(r"tag=([^;>\s]+)", header(message, "To"))
            dialog["tag"] = tag.group(1) if tag else ""
            if code < 300:
                target = re.search(r"<([^>]+)>", header(message, "Contact"))
                dialog["uri"] = target.group(1) if target else dialog["uri"]
                send(sock, request("ACK", "ack"))
            else:
                send(sock, request("ACK", "invite"))
                if code != 487:
                    say("REFUSED: the other telephones would stop ringing")
        return
    method = first.split()[0]
    if method == "REGISTER":
        if not allowed(message, method):
            say("REGISTER without valid password")
            return reply(sock, message, "401 Unauthorized", f'WWW-Authenticate: Digest realm="{REALM}", nonce="{NONCE}", algorithm=MD5, qop="auth"\r\n')
        phone, contact = sock, re.search(r"<([^>]+)>", header(message, "Contact")).group(1)
        say("REGISTER", header(message, "To"), "expires", header(message, "Expires"))
        reply(sock, message, "200 OK", f"Contact: {header(message, 'Contact')}\r\nExpires: 600\r\n")
    elif method == "INVITE":
        if not allowed(message, method):
            return reply(sock, message, "407 Proxy Authentication Required", f'Proxy-Authenticate: Digest realm="{REALM}", nonce="{NONCE}", algorithm=MD5, qop="auth"\r\n')
        say("app calls", first.split()[1])
        if first.split()[1].split("@")[0].endswith("99"):
            return reply(sock, message, "486 Busy Here")
        packets = 0
        target = re.search(r"<([^>]+)>", header(message, "Contact")).group(1)
        tag = re.search(r"tag=([^;>\s]+)", header(message, "From")).group(1)
        here = f"Contact: <sip:exchange@{HOST}:{SIP};transport=tcp>\r\n"
        dialog.clear()
        dialog.update(uri=target, me=header(message, "To") + ";tag=exchange", app=re.sub(r";tag=.*", "", header(message, "From")), tag=tag, id=header(message, "Call-ID"))
        reply(sock, message, "100 Trying")
        reply(sock, message, "180 Ringing", here)
        time.sleep(1)
        reply(sock, message, "200 OK", here, SDP)
    elif method != "ACK":
        say("app sends", method, f"({packets} sound packets so far)" if method == "BYE" else "")
        reply(sock, message, "200 OK")


def serve(sock):
    data = b""
    while True:
        try:
            part = sock.recv(65536)
        except OSError:
            part = b""
        if not part:
            return say("connection closed")
        data = (data + part).lstrip(b"\r\n") if not data.strip() else data + part
        while b"\r\n\r\n" in data:
            head, rest = data.split(b"\r\n\r\n", 1)
            length = int(header(head.decode() + "\r\n", "Content-Length") or 0)
            if len(rest) < length:
                break
            data = rest[length:].lstrip(b"\r\n")
            try:
                handle(sock, head.decode() + "\r\n\r\n" + rest[:length].decode())
            except Exception as error:
                say("ERROR", repr(error))


def level(sound):
    """Loudness of A-law sound in dB; 0 is the loudest possible, speech is around -30, silence below -60."""
    total = 0
    for byte in sound:
        byte ^= 0x55
        part, value = (byte & 0x70) >> 4, ((byte & 0x0F) << 4) + 8
        if part:
            value = (value + 0x100) << (part - 1)
        total += value * value
    return 10 * math.log10(total / max(1, len(sound)) / 32768 ** 2 + 1e-9)


def echo():
    global packets
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.bind((LISTEN, RTP))
    while True:
        data, sender = s.recvfrom(4096)
        packets += 1
        if data[1] & 0x7F == 8:
            loud.append(level(data[12:]))
            if len(loud) == 100:
                say("loudness heard: middle %.0f, loudest %.0f dB" % (sorted(loud)[50], max(loud)))
                loud.clear()
        s.sendto(data, sender)


def control():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.bind(("127.0.0.1", CONTROL))
    while True:
        what = s.recv(100).decode()
        say("command", what)
        if not phone:
            say("nobody is registered")
        elif what == "call":
            dialog.clear()
            dialog.update(uri=contact, me=f"<sip:+4930123456@{REALM}>;tag=caller", app=f"<{contact}>", id=f"call-{time.time()}")
            send(phone, request("INVITE", "invite"), SDP)
        elif what == "second":
            first = dict(dialog)
            dialog.update(uri=contact, me=f"<sip:+4930777777@{REALM}>;tag=second", app=f"<{contact}>", tag="", id=f"second-{time.time()}")
            send(phone, request("INVITE", "invite"), SDP)
            time.sleep(4)
            send(phone, request("CANCEL", "invite"))
            time.sleep(1)
            dialog.clear()
            dialog.update(first)
        elif what == "cancel":
            send(phone, request("CANCEL", "invite"))
        elif what == "bye":
            say(packets, "sound packets")
            send(phone, request("BYE", "bye"))


threading.Thread(target=echo, daemon=True).start()
threading.Thread(target=control, daemon=True).start()
server = socket.create_server((LISTEN, SIP))
say("exchange ready")
while True:
    connection, _ = server.accept()
    threading.Thread(target=serve, args=(connection,), daemon=True).start()

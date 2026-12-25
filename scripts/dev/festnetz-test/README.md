# Festnetz-Test

A separate test app: can the tablet be one more telephone on a Telekom landline, with the sound in the hearing
aid and the tablet's microphone? The launcher has this built in now (`Landline.kt`); this app stays for trying out a line or a
hearing aid. Never have both signed in on one device.

    scripts/dev/festnetz-test/install.sh SERIAL

The tablet must be in the home Wi-Fi of that line. Sign in with the landline number (with area code) and the
login from Telekom's page on SIP clients. If signing in fails, try "UDP statt TCP".

The other telephones on the line keep working because the app

- registers by itself and uses random ports, so nothing in the router or the other telephone changes,
- never refuses a call: "Hier stumm" is silent on the tablet only, and there is no time limit on ringing,
- does not call 110 or 112.

During a call the page shows which speaker and microphone Android *really* uses. The list at the bottom keeps
every sign-in, loss of connection and call, so a night can be read the next day.
While signed in it keeps the processor and Wi-Fi awake, which costs battery.

Without a real line: `fake-exchange.py` next to this file, with an emulator. It prints REFUSED if the app ever
answers in a way that would stop the other telephones ringing.

For the launcher on the tablet emulator: `"telephone": false` in its config, then sign in under "10. Festnetz".

The SIP library (Linphone) is GPLv3 or commercial.

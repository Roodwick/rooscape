#!/usr/bin/env python3
"""Rooscape: the website's mail sender (03-DECISIONS.md). config.yaml gains the top-level line

    mail: {backend: smtp, host: smtp.resend.com, port: 587}

as a text edit, so every comment and value already in it stays as it is. Run as rooscape in ~/rooscape-src, after a
backup:

    python3 deploy/rooscape/mail-config.py config.yaml            adds the line
    python3 deploy/rooscape/mail-config.py config.yaml --remove   takes it out again (no mail, as before)

The sender is no-reply@<domain> (deploy/config.py mail_config), over STARTTLS. The key is not here: it is the host's
secrets.env (deploy/rooscape/mail-secret.sh). The website then mails reset links, confirmations and notices, under
Rooscape's caps (web/rooscape_mailcaps.py). Refuses a config that already names a sender."""
import re
import sys
from pathlib import Path

LINE = "mail: {backend: smtp, host: smtp.resend.com, port: 587}   # Rooscape: the website's mail sender (key: secrets.env; caps: web/rooscape_mailcaps.py)"

p = Path(sys.argv[1])
s = p.read_text()
if "--remove" in sys.argv[2:]:
    if LINE + "\n" not in s:
        sys.exit("mail-config: config.yaml has no mail line of this script's: nothing changed")
    p.write_text(s.replace(LINE + "\n", "", 1))
    print("mail-config: config.yaml has no mail sender now")
    sys.exit(0)
if re.search(r"(?m)^mail:", s):
    sys.exit("mail-config: config.yaml already names a mail sender: nothing changed")
if not re.search(r"(?m)^domain:\s*\S", s):
    sys.exit("mail-config: config.yaml has no domain, so no sender address: nothing changed")
p.write_text(s + ("" if s.endswith("\n") else "\n") + LINE + "\n")
print("mail-config: config.yaml now has the mail sender (smtp.resend.com, 587)")

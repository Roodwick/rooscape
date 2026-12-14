"""Rooscape: the mail the site sends stays under the mail service's free allowance, and no visitor can spend it all.

Rooscape mails through a service that takes 100 mails a day and 3,000 a month and refuses the rest (it never bills).
Upstream's own caps (serve.py: 400 a day and 100 confirmations) are above that, so one visitor with many addresses
could spend the day and close password resets for every player. Here, counted over any 24 hours:

- three shares that cannot spend each other (POOLS): confirmations (anyone may type an address at signup), the reset
  links players ask for, and a reserve for the notices (a changed password or email, which take the password) and the
  reset links staff send from the staff page. So with both other shares spent a player is still helped by staff.
- a recipient (PER_RECIPIENT): counted as the mailbox it is, so name+1@gmail.com and n.a.m.e@gmail.com are name@gmail.com.
- a visitor's address and its network (PER_VISITOR, PER_NETWORK): the mails one place may cause. Staff's are not counted.
- 30 days (MONTH): under the month's allowance whatever the days were.

The shares sum to 90 a day: 31 days of it are 2,790. Only a real sender is capped (smtp, ses): `log` and no sender are
development's and tests'. Counts are this process's memory: a restart of the website forgets them, which only its
operator does, and the service's own refusal stands behind them. What is not sent is logged, as upstream's caps do.
serve.py's hooks: the import, `self.mailcaps`, deliver's `address` and `staff` and its gate line, and the three callers
(web/test_rooscape_mailcaps.py fails when one goes)."""
import ipaddress
import logging
import threading
import time
from collections import deque

log = logging.getLogger("web")

DAY, MONTH_S = 86400, 30 * 86400
POOLS = {"confirm": 30, "reset": 45, "reserve": 15}
PER_RECIPIENT = {"confirm": 2, "reset": 3, "reserve": 3}
PER_VISITOR, PER_NETWORK = 6, 12
MONTH = 2700
SERVICE_DAY, SERVICE_MONTH = 100, 3000  # the service's free allowance, which the numbers above must stay under
NOTICES = ("changed", "removed", "password", "totp_on", "totp_off", "totp_lost")  # notices of a change to the account (upstream two-factor's three since 2026-12-17)
GMAIL = ("gmail.com", "googlemail.com")


def mailbox(to: str) -> str:
    """The mailbox [to] delivers to, as far as the site can tell: lower case, without a +tag, and Gmail's without dots."""
    local, _, domain = to.strip().lower().rpartition("@")
    local = local.split("+", 1)[0]
    if domain in GMAIL:
        local, domain = local.replace(".", ""), "gmail.com"
    return f"{local}@{domain}"


def network(address: str) -> str:
    """The network [address] is in: an IPv4 address's /24, an IPv6 one's /48; "" for what is not an address."""
    try:
        ip = ipaddress.ip_address(address.strip())
    except ValueError:
        return ""
    return str(ipaddress.ip_network(f"{ip}/{24 if ip.version == 4 else 48}", strict=False))


def pool(kind: str, staff: bool) -> str:
    """The share a mail of [kind] spends: staff's and the notices' are the reserve's."""
    return "reserve" if staff or kind in NOTICES else "confirm" if kind == "confirm" else "reset"


class Window:
    """Events a key within `window` seconds: `room` asks without counting, `add` counts."""

    def __init__(self, count: int, window: float, now=time.monotonic):
        self.count, self.window, self.now = count, window, now
        self.seen: dict[str, deque[float]] = {}

    def room(self, key: str) -> bool:
        t, q = self.now(), self.seen.get(key)
        while q and t - q[0] >= self.window:
            q.popleft()
        return not q or len(q) < self.count

    def add(self, key: str) -> None:
        t = self.now()
        if len(self.seen) > 50_000:  # a flood of keys: forget those whose window has passed
            self.seen = {k: q for k, q in self.seen.items() if q and t - q[-1] < self.window}
        self.seen.setdefault(key, deque()).append(t)


class Caps:
    def __init__(self, now=time.monotonic):
        self.lock = threading.Lock()
        self.pools = {p: Window(n, DAY, now) for p, n in POOLS.items()}
        self.recipients = {p: Window(n, DAY, now) for p, n in PER_RECIPIENT.items()}
        self.visitors, self.networks, self.month = Window(PER_VISITOR, DAY, now), Window(PER_NETWORK, DAY, now), Window(MONTH, MONTH_S, now)

    def allow(self, kind: str, to: str, address: str = "", staff: bool = False) -> str:
        """Counts one mail of [kind] to [to], caused from [address]; "" when it may go, else which cap refused it
        (nothing is counted then)."""
        p, box, net = pool(kind, staff), mailbox(to), network(address)
        with self.lock:
            checks = [("the month", self.month, ""), (f"the day's {p} share", self.pools[p], ""), ("its recipient", self.recipients[p], box)]
            if not staff:  # staff are signed in with two-factor from home: their place is not a visitor's
                checks += [("its visitor", self.visitors, address), ("its visitor's network", self.networks, net or address)]
            for why, w, key in checks:
                if not w.room(key):
                    return why
            for _, w, key in checks:
                w.add(key)
        return ""


def real(mail) -> bool:
    """Whether [mail] is a sender that reaches the service: only those are capped."""
    return getattr(mail, "backend", "") in ("smtp", "ses")


def gate(site, todo: list, address: str = "", staff: bool = False) -> list:
    """Those of [todo] (the world's mails, already checked by serve.py) that may go under Rooscape's caps."""
    caps = getattr(site, "mailcaps", None)
    if caps is None or not real(site.mail):
        return todo
    out = []
    for m in todo:
        why = caps.allow(m["kind"], m["to"], address, staff)
        if why:
            log.warning("mail %s to %s not sent: past Rooscape's cap for %s", m["kind"], m["to"], why)
        else:
            out.append(m)
    return out

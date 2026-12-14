"""Rooscape: the site's mail stays under the mail service's free allowance and no visitor can spend it all
(web/rooscape_mailcaps.py). This fails when an upstream update drops one of serve.py's hook lines or the Dockerfile's
copy, or when the numbers no longer fit the allowance: put them back before installing (packages/rooscape-mailcaps)."""
from pathlib import Path

import rooscape_mailcaps as caps
import serve

HERE = Path(__file__).resolve().parent


class Out:
    """A real sender as far as the caps can tell, which keeps what it is given."""
    backend, on = "smtp", True

    def __init__(self):
        self.sent = []

    def send(self, to, subject, text):
        self.sent.append((to, subject))


def site(mail=None, now=None):
    s = serve.Site({"worlds": [], "site": "https://example.org"}, token="t", mail=mail or Out())
    if now:
        s.mailcaps = caps.Caps(now)
    s.inbox = s.outgoing = s.confirm_inbox = s.confirms = serve.Limit(10 ** 6, 86400)  # upstream's own caps out of the way
    return s


def send(s, kind, to, address="", staff=False):
    t = s.deliver([{"to": to, "kind": kind, "name": "bramble", "token": "t"}], address, staff)
    if t:
        t.join(2)
    return t is not None


def test_the_numbers_fit_the_services_free_allowance():
    day = sum(caps.POOLS.values())
    assert day <= caps.SERVICE_DAY - 10, "a day's shares leave room under the service's day"
    assert day * 31 <= caps.SERVICE_MONTH and caps.MONTH <= caps.SERVICE_MONTH - 200, "and under its month, a 31-day one too"
    assert (caps.SERVICE_DAY, caps.SERVICE_MONTH) == (100, 3000), "the free plan Toddwick chose: read its limits again before raising these"
    assert set(caps.POOLS) == set(caps.PER_RECIPIENT) == {"confirm", "reset", "reserve"}
    assert caps.PER_VISITOR < min(caps.POOLS.values()) and caps.PER_NETWORK < min(caps.POOLS.values()), "no one place spends a share"


def test_spent_confirmations_and_resets_leave_staff_and_notices_their_reserve():
    s = site()
    # a flood of signups with made-up addresses, each from its own place, spends the confirmations and nothing else
    assert sum(send(s, "confirm", f"x{i}@example.org", f"198.51.{i}.7") for i in range(caps.POOLS["confirm"] + 20)) == caps.POOLS["confirm"]
    # then a flood of reset requests spends the resets
    assert sum(send(s, "reset", f"p{i}@example.org", f"203.0.{i}.7") for i in range(caps.POOLS["reset"] + 20)) == caps.POOLS["reset"]
    assert not send(s, "reset", "late@example.org", "192.0.2.1") and not send(s, "confirm", "late@example.org", "192.0.2.1")
    # and still staff mail a locked-out player a link, and a password's change is told
    assert send(s, "reset", "late@example.org", "192.168.20.5", staff=True)
    assert send(s, "password", "owner@example.org", "192.0.2.9")
    # until the reserve too is spent: never more than the day's sum
    for i in range(40):
        send(s, "reset", f"s{i}@example.org", "192.168.20.5", staff=True)
    assert len(s.mail.sent) == sum(caps.POOLS.values())


def test_one_mailbox_is_one_recipient_whatever_it_is_spelt():
    assert caps.mailbox("First.Last+rs@GMail.com") == caps.mailbox("firstlast@googlemail.com") == "firstlast@gmail.com"
    assert caps.mailbox("First.Last+rs@Example.ORG") == "first.last@example.org"
    s = site()
    spelt = ["bob@gmail.com", "b.ob@gmail.com", "bob+1@gmail.com", "BOB+2@googlemail.com", "b.o.b+3@gmail.com"]
    assert sum(send(s, "reset", to, f"203.0.{i}.7") for i, to in enumerate(spelt)) == caps.PER_RECIPIENT["reset"]
    assert sum(send(s, "confirm", to, f"198.51.{i}.7") for i, to in enumerate(spelt)) == caps.PER_RECIPIENT["confirm"]


def test_one_visitor_and_one_network_cause_a_capped_number_a_day():
    s = site()
    assert sum(send(s, "reset", f"p{i}@example.org", "203.0.113.9") for i in range(caps.PER_VISITOR + 5)) == caps.PER_VISITOR
    assert caps.network("203.0.113.9") == "203.0.113.0/24" and caps.network("2001:db8:1:2::3") == "2001:db8:1::/48" and caps.network("x") == ""
    s = site()
    assert sum(send(s, "reset", f"q{i}@example.org", f"203.0.113.{i}") for i in range(caps.PER_NETWORK + 5)) == caps.PER_NETWORK
    # staff's own place is not a visitor's
    s = site()
    assert sum(send(s, "reset", f"r{i}@example.org", "192.168.20.5", staff=True) for i in range(caps.PER_VISITOR + 3)) == caps.PER_VISITOR + 3


def test_a_refused_mail_spends_nothing_and_a_day_later_the_shares_are_back():
    t = [0.0]
    s = site(now=lambda: t[0])
    for i in range(caps.PER_VISITOR + 10):   # one place asks far past its cap
        send(s, "reset", f"p{i}@example.org", "203.0.113.9")
    assert len(s.mail.sent) == caps.PER_VISITOR
    assert sum(send(s, "reset", f"z{i}@example.org", f"198.51.{i}.7") for i in range(caps.POOLS["reset"])) == caps.POOLS["reset"] - caps.PER_VISITOR
    t[0] += caps.DAY + 1
    assert send(s, "reset", "p0@example.org", "203.0.113.9")


def test_thirty_days_at_full_speed_stay_under_the_month():
    t = [0.0]
    c = caps.Caps(lambda: t[0])
    sent = 0
    for day in range(30):
        for i in range(sum(caps.POOLS.values()) * 2):
            kind, staff = (("confirm", False), ("reset", False), ("reset", True))[i % 3]
            sent += not c.allow(kind, f"d{day}i{i}@example.org", f"10.{i}.{day}.7", staff)
        t[0] += caps.DAY
    assert sent == 30 * sum(caps.POOLS.values()) <= caps.MONTH <= caps.SERVICE_MONTH
    # and the month's own count refuses whatever the days were
    c = caps.Caps(lambda: 0.0)
    c.month = caps.Window(2, caps.MONTH_S, lambda: 0.0)
    assert [c.allow("password", f"m{i}@example.org", f"192.0.{i}.1") for i in range(3)] == ["", "", "the month"]


def test_only_a_real_sender_is_capped():
    log = serve.Mail({"backend": "log"})
    assert not caps.real(log) and not caps.real(serve.Mail()) and caps.real(serve.Mail({"backend": "ses", "host": "h", "from": "a@example.org"}))
    s = site(mail=log)
    assert sum(send(s, "confirm", f"x{i}@example.org", "203.0.113.9") for i in range(caps.POOLS["confirm"] + 5)) == caps.POOLS["confirm"] + 5


def test_serve_counts_every_mail_against_who_caused_it():
    src = (HERE / "serve.py").read_text()
    assert "import rooscape_mailcaps" in src and "self.mailcaps = rooscape_mailcaps.Caps()" in src
    assert 'def deliver(self, mails, address: str = "", staff: bool = False)' in src
    assert "todo = rooscape_mailcaps.gate(self, todo, address, staff)" in src
    # every caller says who: a new one upstream adds would mail uncounted against any visitor
    calls = [l.strip() for l in src.splitlines() if "self.deliver(" in l]
    assert len(calls) == 3 and sum("address)" in c for c in calls) == 2 and sum("address, True)" in c for c in calls) == 1, calls
    assert src.index("address, True)") > src.index("def staff(self, action"), "only the staff page's mail is staff's"
    assert set(serve.MAILS) == {"reset", "confirm"} | set(caps.NOTICES), "a new kind of mail: give it a share"
    assert "COPY web/rooscape_mailcaps.py ./" in (HERE.parent / "deploy" / "docker" / "Dockerfile").read_text()


def test_the_pages_routes_pass_the_visitors_address_to_the_caps():
    calls = []
    def world(url, headers, body=None):
        return (201 if url.endswith("/signup") else 200), {"ok": True, "name": "bramble", "mail": [{"to": "new@example.org", "kind": "confirm" if "signup" in url or "email" in url else "reset", "name": "bramble", "token": "t"}]}
    s = serve.Site({"worlds": [], "site": "https://example.org", "signup": "http://express"}, token="t", fetch=world, mail=Out())
    s.signup_url = s.signup_url or "http://express"
    s.deliver = lambda mails, address="", staff=False: calls.append((mails[0]["kind"], address, staff))
    s.signup("bramble", "hunter22", "203.0.113.9", "new@example.org")
    s.account("forgot", {"account": "bramble"}, "203.0.113.10")
    s.staff("reset", {"name": "bramble", "reason": "asked"}, "192.168.20.5", "session")
    assert calls == [("confirm", "203.0.113.9", False), ("reset", "203.0.113.10", False), ("reset", "192.168.20.5", True)]

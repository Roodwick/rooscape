"""Rooscape: one guard for every local change that has no test of its own. A rebase onto a new upstream can apply
cleanly and still lose a change (a line upstream rewrote, a text a replace no longer finds); each test here fails
when that happens, and names the change. deploy/rooscape/upstream-check.py runs these before an update is called ready.
The no-AI changes have their own tests (test_rooscape_noai.py here, in web/ and wiki/tests/, RooscapeClientTest,
RooscapeNoAiTest)."""
import hashlib
import re
from pathlib import Path

from test_config import config, conf

ROOT = Path(__file__).resolve().parents[1]


def text(path: str) -> str:
    return (ROOT / path).read_text()


def sha256(path: str) -> str:
    return hashlib.sha256((ROOT / path).read_bytes()).hexdigest()


def test_the_nightly_backup_is_at_0145():
    stack = text("deploy/stack.sh")
    lines = [l for l in stack.splitlines() if "/deploy/host/backup.sh $w" in l and "echo '" in l]
    assert len(lines) == 1 and "echo '45 1 * * * " in lines[0], lines


def test_the_world_network_is_pinned():
    yml = text("deploy/docker/world.rooscape.yml")
    for want in ("com.docker.network.bridge.name: br-rooscape", "subnet: 10.43.60.0/24", "gateway: 10.43.60.1"):
        assert want in yml, want
    stack = text("deploy/stack.sh")
    assert "COMPOSE_FILE=world.yml:world.rooscape.yml" in stack and "$b/deploy/docker/world.rooscape.yml" in stack
    agent = text("deploy/host/hostagent.py")
    assert agent.count("world.rooscape.yml") >= 2


def test_an_owner_is_checked_from_home_before_anything_else():
    guard = text("server/src/main/platform/accounts/LoginGuard.kt")
    assert re.search(r"fun mayTry\(account: String, address: String\): Boolean \{\s*\n\s*if \(!ownerMayTryFrom\(account, address\)\) return false", guard), \
        "LoginGuard.mayTry no longer starts with the owner_networks check"
    assert 'getList<String>("world.owner_networks")' in guard and "fun ownerMayTryFrom(" in guard
    # administrators too, moderators not (RooscapeHomeOnly; server test RooscapeHomeOnlyTest)
    assert "if (nets.isEmpty() || !RooscapeHomeOnly.bound(account)) return true" in guard
    home = text("server/src/main/platform/accounts/RooscapeHomeOnly.kt")
    assert "const val ADMINISTRATOR = 2" in home and "WorldPreset.ownerName(account) || key(account) in administrators(now)" in home


def test_two_factor_is_asked_at_every_login():
    """Two-factor for every login (packages/rooscape-twostep; server RooscapeTwoStepTest, client RooscapeTwoStepTest,
    web/test_rooscape_twostep.py): upstream's files still pass through Rooscape's hooks."""
    assert "RooscapeTwoStep.signIn(account, body, address)?.let { return Http.json(ex, it.second, it.first) }" in text("server/src/main/platform/accounts/LoginTokens.kt"), \
        "the client's sign-in no longer asks for the two-factor code before its token"
    assert "if (!platform.accounts.RooscapeTwoStep.gameLogin(info.username, info.password)) { session.write(AuthResponse.InvalidCredentials); return }" in \
        text("server/src/main/core/net/event/LoginReadEvent.kt"), "the game port takes a bare password of a login with two-factor on again"
    assert "RooscapeTwoStep.joinRefusal(account)?.let { return it }" in text("server/src/main/platform/accounts/McpTokens.kt")
    assert "platform.accounts.RooscapeTwoStep.account(action, b, address) { when (action) {" in text("server/src/main/platform/live/Account.kt")
    login = text("client/src/main/java/rt4/AcademyLogin.java")
    for hook in ("RooscapeTwoStep.field(p, user.toString(), pass)", "RooscapeTwoStep.body(AcademyCharacters.map(", "RooscapeTwoStep.password(name, password)",
                 "RooscapeTwoStep.answered(typed, (String) r[1], m)"):
        assert hook in login, f"the client's login form lost {hook}"
    serve = text("web/serve.py")
    for hook in ("ACTIONS.update(rooscape_twostep.ACTIONS)", "rooscape_twostep.fields(fields, session)", "rooscape_twostep.page(name, body)", "rooscape_twostep.site_js("):
        assert hook in serve, f"web/serve.py lost {hook}"


def test_the_cron_lines_are_installed_on_a_local_host():
    assert 'if [ "$host" != local ] || [ "${ROOSCAPE_NO_CRON:-}" != 1 ]; then' in text("deploy/stack.sh")


def test_the_staff_portal_answers_only_from_admin_networks(tmp_path):
    c = conf(tmp_path, "host: rs\naddress: play.example.org\ndomain: example.org\nworlds:\n  express: {id: 6}\n"
                       "web: {admin_networks: [192.168.20.0/26]}\n")
    site = config.caddyfile(c)
    rule = "\t@staff_away {\n\t\tpath /admin /admin/* /api/admin /api/admin/*\n\t\tnot remote_ip 192.168.20.0/26\n\t}\n\thandle @staff_away {\n\t\trespond 404\n\t}\n"
    assert site.count(rule) == 1, "the Caddyfile lost the staff portal's home-only rule"
    # before every other handle of the website's site, so nothing answers /admin first
    assert site.index(rule) < site.index("\thandle ")


def test_the_name_is_rooscape_on_the_client_and_its_zips():
    for f in sorted((ROOT / "client/friends").rglob("*")):
        if f.is_file() and f.suffix in (".txt", ".bat", ".sh", ".plist", "") and f.name != "notarize.sh":
            assert "OSRS Academy" not in f.read_text(errors="replace"), f
    assert (ROOT / "client/friends/Rooscape.bat").is_file() and not (ROOT / "client/friends/OSRS Academy.bat").exists()
    just = text("client/justfile")
    for zip_ in ("rooscape-windows-x64", "rooscape-mac-arm64", "rooscape-linux-x64"):
        assert zip_ in just, zip_
    assert "osrs-academy-windows" not in just and "osrs-academy-mac" not in just
    jar = text("server/src/main/platform/live/ClientJar.kt")
    assert '"windows" to "rooscape-windows-x64.zip", "mac" to "rooscape-mac-arm64.zip", "linux" to "rooscape-linux-x64.zip"' in jar
    assert "rooscape-[0-9a-z-]+[.]zip" in config.FILES
    assert "<title>{{title}} - Rooscape</title>" in text("web/pages/shell.html")


def test_the_linux_game_installs_itself_and_has_its_icon():
    sh = text("client/friends/Rooscape.sh")
    for want in ('home="$share/rooscape"', "StartupWMClass=Rooscape", "rooscape.desktop"):
        assert want in sh, want
    shell = text("client/src/main/java/rt4/GameShell.java")
    assert "rooscapeWindowClass();" in shell and 'getResource("/rooscape.png")' in shell
    assert sha256("client/src/main/resources/rooscape.png") == "b4da8028fdb79c74e3f3fe9f5b3287dff73ff6f90fdd40f54d8f27a376454a16"
    assert (ROOT / "client/friends/icon/RooIcon.java").is_file()


def test_terms_and_privacy_are_the_approved_texts():
    # Toddwick approved these words (03-DECISIONS): any change, upstream's or ours, is read again before it ships
    assert sha256("web/pages/terms.html") == "16be242b646788baff31ffe24ee06d585fbc799e9b0f9d03fb80751e94c44bc8"
    assert sha256("web/pages/privacy.html") == "8c134f07c8016e2f17cbfb64704f4660024c8e8c612eae9ac5ec68c8bd54ada6"


def test_the_client_trusts_only_rooscapes_update_key():
    # upstream's key here would let upstream-signed jars update Rooscape's players
    assert sha256("client/src/main/resources/academy-update-key.txt") == "53566a868502afc9016fe4c6c867c39f9e4242e3dd88020623bd939a525c58f4"


def test_rooscapes_own_scripts_are_there():
    for f in ("release-client.sh", "phase2-config.py", "noai-config.py", "upstream-check.py"):
        assert (ROOT / "deploy/rooscape" / f).is_file(), f


def test_just_up_keeps_the_daily_upstream_check_in_the_crontab():
    # stack.sh rewrites the crontab at every `just up`: it reads the old one and drops only lines it names. None of those
    # names may match the upstream check's line (claude/05-UPSTREAM-UPDATES.md), and no crontab is written from nothing
    line = "30 8 * * * cd /home/rooscape/rooscape-src && python3 deploy/rooscape/upstream-check.py --post >> /home/rooscape/upstream-check/check.log 2>&1"
    stack = text("deploy/stack.sh")
    writes = [l for l in stack.splitlines() if "crontab" in l and not l.lstrip().startswith("#")]
    assert writes
    for l in writes:
        for dropped in re.findall(r"grep -v '([^']+)'", l):
            assert dropped.replace("$w", "express") not in line, dropped
    lines = stack.splitlines()
    for i, l in enumerate(lines):
        if "| crontab -" in l and not l.lstrip().startswith("#"):
            assert "crontab -l" in "\n".join(lines[max(0, i - 6):i + 1]), f"stack.sh:{i + 1} writes a crontab without reading the old one"
    # the lines of worlds that are gone: only upstream's own scripts are ever dropped there
    assert "(backup\\.sh|health\\.sh|reports\\.sh|bugs\\.py)" in stack


def test_three_jobs_in_any_24_hours_whatever_stops_the_world():
    """Jobs (packages/rooscape-joblimit; server RooscapeJobLimitTest): upstream's count of a day's jobs is emptied at
    midnight and written only at a clean stop. Rooscape's limit is asked and told by these two lines of JobManager."""
    jobs = text("server/src/main/content/activity/jobs/JobManager.kt")
    assert "fun hasReachedJobLimit(): Boolean = player?.let { RooscapeJobLimit.reached(it.username) } ?: false" in jobs, \
        "the job limit is upstream's daily count again (emptied at midnight, lost in a crash)"
    assert re.search(r"getStoreFile\(\)\[player\.username\.lowercase\(\)\] = .*\n\s*RooscapeJobLimit\.took\(player\.username\) // rooscape", jobs), \
        "a job given is no longer told to RooscapeJobLimit"
    # every place that hands out a job: each asks the limit first, and nothing else calls generate
    main = ROOT / "server/src/main"
    givers = sorted(str(p.relative_to(main)) for p in main.rglob("*.kt")
                    if re.search(r"\.generate\(npc", p.read_text(encoding="utf-8")) and "JobManager" in p.read_text(encoding="utf-8"))
    assert givers == ["content/activity/jobs/CheckJobDialogueFile.kt", "content/activity/jobs/StartJobDialogueFile.kt"], givers
    for g in givers:
        assert re.search(r"if \(playerJobManager\.hasReachedJobLimit\(\)\) \{\s*\n[^\n]*\n\s*\} else \{\s*\n\s*playerJobManager\.generate\(npc!!\)", text("server/src/main/" + g)), \
            g + " hands out a job without asking the limit"
    limit = text("server/src/main/content/activity/jobs/RooscapeJobLimit.kt")
    assert "const val LIMIT = 3" in limit and "const val WINDOW_MS = 86_400_000L" in limit
    assert "out.fd.sync()" in limit and "StandardCopyOption.ATOMIC_MOVE" in limit, "a job taken is no longer on the disk at once"

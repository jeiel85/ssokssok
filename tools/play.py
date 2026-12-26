"""Feeds the animals by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
While a round runs the screen changes several times a second, and a screen-reader dump (uiautomator) waits for a quiet second that never comes.
So a running round is read from what the debug build writes to the log (tag "ssokssok": "start", "came 3 0", "fed 3", "wrong 3", "missed 3", "left 41",
"over 23 40 5", "hand 1", and where things are: "cell 3 x0 y0 x1 y1", "food 0 x0 y0 x1 y1"), and the screen itself only where it stands still:
before a round, behind the rules, after the end. The save is read too, in the debug build.
A touch takes the emulator about half a second and an animal stays up for one and a half to two and a half, so the script feeds some of them and not all:
what it checks is that the count, the end panel and the save say what the log said happened.
"""
import queue, re, subprocess, sys, threading, time
import xml.etree.ElementTree as ET
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.ssokssok.debug"
OUT.mkdir(parents=True, exist_ok=True)
FOOD = ["도토리, 다람쥐에게", "당근, 토끼에게"]
HAPPENED = ("start", "came", "fed", "wrong", "missed", "left", "over")

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""

class Log:
    """What the debug build says as it happens, each word with the moment it arrived here."""
    def __init__(self):
        subprocess.run(["adb", "logcat", "-c"], check=False, timeout=60)
        self.p = subprocess.Popen(["adb", "logcat", "-v", "raw", "-s", "ssokssok:D"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        self.q = queue.Queue(); self.all = []; self.cells = {}; self.foods = {}; self.hand = None
        threading.Thread(target=self.read, daemon=True).start()
    def read(self):
        for line in self.p.stdout: self.q.put((time.time(), line.decode("utf-8", "replace").split()))
    def take(self, wait=0.0):
        """What was said since the last call, as (when, words); waits up to `wait` seconds for the first of it."""
        got = []
        try:
            got.append(self.q.get(timeout=wait) if wait > 0 else self.q.get_nowait())
            while True: got.append(self.q.get_nowait())
        except queue.Empty: pass
        got = [(t, w) for t, w in got if w and (w[0] in HAPPENED or w[0] in ("cell", "food", "hand"))]
        for t, w in got:
            if w[0] in ("cell", "food") and len(w) == 6: (self.cells if w[0] == "cell" else self.foods)[int(w[1])] = tuple(int(v) for v in w[2:])
            elif w[0] == "hand": self.hand = int(w[1])
            elif w[0] in HAPPENED: self.all.append((t, w))
        return [(t, w) for t, w in got if w[0] in HAPPENED]
    def said(self, word, since=0.0, until=None): self.take(); return [w for t, w in self.all if w[0] == word and t >= since and (until is None or t < until)]
    def wait(self, word, seconds, since):
        """The first time `word` is said after the moment `since`, waited for up to some seconds from now; None if it is not said."""
        end = time.time() + seconds
        while True:
            x = self.said(word, since)
            if x or time.time() >= end: return x[0] if x else None
            self.take(.3)
    def left(self, until=None): x = self.said("left", until=until); return int(x[-1][1]) if x else None

def turn(way):
    """Turns the emulator (1: on its side, 0: upright). Now and then it takes no notice: then it is asked again, and that is said."""
    for k in range(6):
        sh(f"settings put system accelerometer_rotation 0; settings put system user_rotation {way}; wm user-rotation lock {way} 2>/dev/null || true"); end = time.time() + 8
        while time.time() < end:
            m = re.search(r"mCurrentRotation=(?:ROTATION_)?(\d+)", sh("dumpsys window displays")); time.sleep(1)
            if m and (int(m[1]) in (1, 90)) == (way == 1): return
        print("the emulator was asked again to turn", flush=True)
def screen(tries=4):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the meadow: it is told to wait. A screen that could not be read is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if m and tries: x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1); return screen(tries - 1)
    if "<node" not in xml and tries: time.sleep(.3); return screen(tries - 1)
    return xml
def tap(p, rest=.15): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(rest)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.4); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", [n["says"] for n in nodes(xml)][:40], "| saved:", best(), "| the log's last words:", [" ".join(w) for t, w in log.all[-25:]], flush=True)
        raise SystemExit(what)
def nodes(xml):
    """Every thing on the screen that says something: its words, whether it is marked as chosen, and where it is.
    (A thing to choose that also says something is told as two things in the same place: the thing itself, which carries the mark, and inside it its words.
    The words count as chosen when the thing around them, in the same place, is.)"""
    out = []
    try: root = ET.fromstring(xml)
    except ET.ParseError: return out
    def walk(e, above):
        b = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", e.get("bounds", "")); box = tuple(int(v) for v in b.groups()) if b else None
        chosen = e.get("checked") == "true" or e.get("selected") == "true" or (box is not None and above is not None and above[0] == box and above[1])
        words = e.get("content-desc") or e.get("text")
        if words and box: out.append({"says": words, "chosen": chosen, "box": box})
        for c in e: walk(c, (box, chosen))
    walk(root, None); return out
def middle(b): return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
def find(words, xml=None, starts=False):
    n = next((n for n in nodes(xml or screen()) if (n["says"].startswith(words) if starts else n["says"] == words)), None)
    return middle(n["box"]) if n else None
def named(words, xml=None, starts=False): return find(words, xml, starts) is not None
def meadow(xml=None):
    """
    The meadow as a still screen tells it: animals fed, seconds left, the burrows that show, which food is in hand, and the panel that lies over it if one does.
    (A burrow wholly under a panel is not told to a screen reader at all, so there may be fewer than nine.) None while it cannot be read.
    """
    xml = xml or screen(); m = {"xml": xml, "holes": {}, "hand": None, "panel": None, "fed": None, "left": None}
    for n in nodes(xml):
        w = n["says"]
        if x := re.fullmatch(r"먹인 수 (\d+)", w): m["fed"] = int(x[1])
        elif x := re.fullmatch(r"남은 시간 (\d+)초", w): m["left"] = int(x[1])
        elif x := re.fullmatch(r"굴 (\d): (.+)", w): m["holes"][int(x[1])] = x[2]
        elif w in FOOD and n["chosen"]: m["hand"] = FOOD.index(w)
        elif w == "시작": m["panel"] = "start"; m["go"] = middle(n["box"])
        elif x := re.fullmatch(r"(\d+)마리 먹였어요", w): m["panel"] = "over"; m["total"] = int(x[1])
        elif w == "다시 하기": m["go"] = middle(n["box"])
        elif w == "놀이 방법" and "rules" not in m: m["rules"] = middle(n["box"])
    return m if m["fed"] is not None and m["left"] is not None else None
def best():
    """What is written down (the debug build only): the best round, rounds played to the end, animals fed in all of them."""
    x = re.search(r'name="best">1;(\d+);(\d+);(\d+)<', save()); return tuple(int(v) for v in x.groups()) if x else None
def start(fresh=False):
    """Opens the meadow, `fresh` with nothing written down at all (the debug build only). Gives the meadow as it came up."""
    sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
    if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.ssokssok.ui.MainActivity"); began = time.time(); m = meadow()
    while not m:
        if time.time() - began > 40: check(False, "the meadow came up")
        time.sleep(1); m = meadow()
    return m
def feed(seconds, wrong=0):
    """
    Feeds whoever comes out, for some seconds or until the round is over; until `wrong` animals have taken the wrong food, it gives the other animal's food.
    Gives the words of the round's end if it came ("over", fed, missed, wrong).
    """
    log.take(); began = time.time(); up = {}; sent = (None, 0.0); read = len(log.all)
    while time.time() - began < seconds:
        log.take(.2); new = log.all[read:]; read = len(log.all)
        for t, w in new:
            if w[0] == "came": up[int(w[1])] = (int(w[2]), t)
            elif w[0] in ("fed", "wrong", "missed"): up.pop(int(w[1]), None)
            elif w[0] == "over": return w
        # (A touch lands about a second after it is sent: an animal that has been up for a while will be gone by then, and another may be in its burrow.)
        now = time.time(); fresh = [(n, k) for n, (k, t) in up.items() if now - t < .9]; up = {n: v for n, v in up.items() if now - v[1] < .9}
        if not fresh: continue
        n, kind = fresh[0]; want = 1 - kind if len(log.said("wrong", began)) < wrong else kind
        # What is in hand: the food last asked for, if that was a moment ago, else what the app said it holds. Both touches go in one breath.
        hand = sent[0] if now - sent[1] < 1.5 else log.hand
        f = middle(log.foods[want]); c = middle(log.cells[n])
        sh((f"input tap {int(f[0])} {int(f[1])}; " if hand != want else "") + f"input tap {int(c[0])} {int(c[1])}"); sent = (want, time.time()); up.pop(n, None)
    return None

adb("install", "-r", DEBUG); log = Log()
m = start(fresh=True); shot("1-start"); log.take()
check(m["panel"] == "start" and m["fed"] == 0 and m["left"] == 60 and all(says == "비어 있음" for says in m["holes"].values()), f"a new meadow waits to be started: empty burrows, a minute on the clock ({m['left']} s)")
check(len(log.cells) == 9 and len(log.foods) == 2 and log.hand == 0 and m["hand"] == 0, f"nine burrows and two foods are laid out ({len(log.cells)}, {len(log.foods)}), an acorn in hand")
check(not named("최고", m["xml"], starts=True) and best() is None, "no best round yet")
RULES = m["rules"]
# Before a round is started, the rules can be read and the sound turned off: the start panel does not keep touches from them.
tap(RULES); check(lambda: named("굴에서 다람쥐와 토끼가", starts=True), "the rules open before the first round"); shot("2-rules")
sh("input keyevent 4"); check(lambda: (meadow() or {}).get("panel") == "start", "back closes the rules")
tap(find("소리 끄기")); check(lambda: named("소리 켜기"), "the sound can be turned off")
m = start(); check(named("소리 켜기", m["xml"]), "and stays off"); tap(find("소리 켜기")); check(lambda: named("소리 끄기"), "and on again")
time.sleep(2); m = meadow(); check(m["left"] == 60 and not log.said("left") and not log.said("came"), "nothing runs before the round is started")

# A round: the clock runs, animals come out, and the count follows the food that was given.
t0 = time.time(); tap(m["go"])
check(log.wait("start", 5, t0) is not None and log.wait("left", 5, t0) is not None, "the round starts and the clock runs")
feed(12, wrong=1); fed = len(log.said("fed", t0)); spoilt = len(log.said("wrong", t0))
check(len(log.said("came", t0)) >= 4 and fed >= 2 and spoilt >= 1, f"animals came out ({len(log.said('came', t0))}) and took what was given: {fed} their food, {spoilt} the other's")
# The other food can be taken in hand.
log.take(); other = 1 - log.hand; tap(middle(log.foods[other])); check(lambda: log.take() is not None and log.hand == other, "the other food is taken in hand")

# Out of sight the round stands still: nothing happens meanwhile, and it goes on with the very next second.
if (log.left() or 0) > 25:
    sh("input keyevent 3"); away = time.time(); time.sleep(5); back = time.time(); sh(f"am start -W -n {PKG}/com.jeiel85.ssokssok.ui.MainActivity")
    then = log.wait("left", 6, back); before = log.left(until=back); during = [w for t, w in log.all if away + 1.5 < t < back]
    check(not during, f"nothing happens while the meadow is out of sight ({[' '.join(w) for w in during][:4]})")
    check(then is not None and int(then[1]) == before - 1, f"and it goes on where it stopped: {before} s left before, {then and then[1]} s at the next second")
    # Behind the rules too, and there the screen can be read: the count is what the log counted.
    tap(RULES); check(lambda: named("굴에서 다람쥐와 토끼가", starts=True), "the rules open in the middle of a round"); opened = time.time(); a = meadow(); time.sleep(4); b = meadow(); shot("3-rules-in-a-round")
    quiet = log.said("left", opened + 1) + log.said("came", opened + 1)
    check(a is not None and b is not None and a["left"] == b["left"] and a["fed"] == b["fed"] and not quiet, f"the clock stands still behind the rules: {a and a['left']} s and {b and b['left']} s")
    check(a["fed"] == len(log.said("fed", t0)) and a["left"] == log.left(), f"the screen says what happened: {a['fed']} fed, {a['left']} s left (the log: {len(log.said('fed', t0))}, {log.left()})")
    closed = time.time(); sh("input keyevent 4"); check(log.wait("left", 6, closed) is not None, "they close and the round goes on")
else: print("skipped the checks that pause a round: too little of it was left", flush=True)

# To the end of the round.
over = feed(90) or (log.said("over", t0) or [None])[-1]; check(over is not None, "the round ends"); F, M, W = (int(v) for v in over[1:4])
counted = tuple(len(log.said(w, t0)) for w in ("fed", "missed", "wrong", "came"))
check(counted == (F, M, W, F + M + W), f"every animal that came out was fed, given the wrong food or left hungry: {F} + {W} + {M} (the log counted {counted})")
check(lambda: (meadow() or {}).get("panel") == "over", "the end panel comes up"); m = meadow(); shot("4-over")
check(m["left"] == 0 and m["total"] == F and m["fed"] == F and named(f"놓친 동물 {M}마리", m["xml"]) and named(f"잘못 준 먹이 {W}번", m["xml"]), f"the panel says what happened: {m['total']} fed, {M} missed, {W} wrong")
check(named("새 기록", m["xml"]) and named(f"최고 {F}마리", m["xml"]) and best() == (F, 1, F), f"the first round is the best so far, and it is written down: {best()}")
check(time.time() - t0 > 60, "a round takes a minute (and the pauses)")

# Again: a new round from nothing. Left in the middle, a round is not kept, but the best is.
t1 = time.time(); tap(m["go"]); check(log.wait("start", 5, t1) is not None and log.wait("left", 5, t1) is not None, "another round starts")
feed(4); m = start(); shot("5-again")
check(m["panel"] == "start" and m["fed"] == 0 and m["left"] == 60 and named(f"최고 {F}마리", m["xml"]) and best() == (F, 1, F), "opened again: no round under way, the best still there, the round that was left not counted")
SPOTS = (dict(log.cells), dict(log.foods))

# Other shapes of screen: opened anew in each, the nine burrows and the two foods are laid out whole and large enough to touch.
def whole(what, dp, wide, high):
    """(Turned on its side, the game first comes up upright, as the home screen stands, and is turned a moment later, saying anew where its burrows are:
    what counts is how they lie once it is still, so they are read again for some seconds.)"""
    log.take(); log.cells.clear(); log.foods.clear(); start(); end = time.time() + 40
    while True:
        log.take(); boxes = list(log.cells.values()) + list(log.foods.values())
        small = [b for b in log.cells.values() if b[2] - b[0] < 80 * dp or b[3] - b[1] < 80 * dp] + [b for b in log.foods.values() if b[2] - b[0] < 120 * dp or b[3] - b[1] < 48 * dp]
        out = [b for b in boxes if b[0] < 0 or b[1] < 0 or b[2] > wide or b[3] > high]
        if (len(log.cells) == 9 and len(log.foods) == 2 and not small and not out) or time.time() >= end: break
        time.sleep(.5)
    shot(what.replace(" ", "-")); check(len(log.cells) == 9 and len(log.foods) == 2 and not small and not out, f"{what}: nine burrows and two foods, none too small {small[:3]} or off the screen {out[:3]}")
sh("wm size 720x1280; wm density 320"); time.sleep(2); whole("a small phone", 2.0, 720, 1280)
sh("wm size reset; wm density reset"); time.sleep(3); start(); turn(1); time.sleep(3); whole("on its side", 2.625, 2400, 1080)
turn(0); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); whole("large letters", 2.625, 1080, 2400)
sh("settings put system font_scale 1.0"); time.sleep(1)

# The release build says nothing to the log, so it is fed blind: each food in turn to every burrow, at the places the debug build showed. Then the rules hold the round still to read the count.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.ssokssok"
m = start(); check(m["panel"] == "start" and m["fed"] == 0, "the release build opens on a new meadow")
tap(m["go"]); cells, foods = SPOTS
# (For twenty-five seconds: touches go quickly on some emulators, and in the first seconds of a round hardly an animal has come out yet.)
end = time.time() + 25; turn = 0
while time.time() < end:
    f = middle(foods[turn % 2]); sh(f"input tap {int(f[0])} {int(f[1])}; " + "; ".join(f"input tap {int(x)} {int(y)}" for x, y in (middle(cells[n]) for n in sorted(cells)))); turn += 1
tap(m["rules"]); check(lambda: named("굴에서 다람쥐와 토끼가", starts=True), "the release build's rules open in a round"); m = meadow(); shot("9-release")
check(m is not None and m["fed"] >= 1 and m["left"] < 60, f"the release build feeds: {m and m['fed']} fed, {m and m['left']} s left")
crashes = adb("logcat", "-d", "-t", "4000"); bad = [l for l in crashes.splitlines() if "FATAL EXCEPTION" in l or ("AndroidRuntime" in l and "ssokssok" in l)]
check(not bad, f"nothing crashed: {bad[:3]}")
print("all good", flush=True)

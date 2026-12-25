"""Feeds the animals by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
Everything is read from what the screen tells a screen reader ("굴 3: 다람쥐", "먹인 수 4", "남은 시간 41초", "도토리, 다람쥐에게")
and, in the debug build, from the app's own save. Reading the screen takes about a second and an animal stays up for one and a half to two and a half,
so the script feeds some of them and not all: what it checks is that the count follows what it did.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.ssokssok.debug"
OUT.mkdir(parents=True, exist_ok=True)
FOOD = {"다람쥐": "도토리, 다람쥐에게", "토끼": "당근, 토끼에게"}

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""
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
        print("on the screen:", [n["says"] for n in nodes(xml)][:40], "| saved:", best(), flush=True)
        raise SystemExit(what)
def nodes(xml):
    """Every thing on the screen that says something: its words, whether it is marked as chosen, and where it is."""
    out = []
    for n in re.findall(r"<node [^>]*>", xml):
        words = re.search(r'content-desc="([^"]+)"', n) or re.search(r'text="([^"]+)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
        if words and b: out.append({"says": words[1], "chosen": 'checked="true"' in n or 'selected="true"' in n, "box": tuple(int(v) for v in b.groups())})
    return out
def middle(b): return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
def find(words, xml=None, starts=False):
    n = next((n for n in nodes(xml or screen()) if (n["says"].startswith(words) if starts else n["says"] == words)), None)
    return middle(n["box"]) if n else None
def named(words, xml=None, starts=False): return find(words, xml, starts) is not None
def meadow(xml=None):
    """The meadow as the screen tells it: animals fed, seconds left, each burrow, the foods and which is in hand, and the panel that lies over it if one does."""
    xml = xml or screen(); m = {"xml": xml, "holes": {}, "foods": {}, "hand": None, "panel": None, "fed": None, "left": None}
    for n in nodes(xml):
        w = n["says"]
        if x := re.fullmatch(r"먹인 수 (\d+)", w): m["fed"] = int(x[1])
        elif x := re.fullmatch(r"남은 시간 (\d+)초", w): m["left"] = int(x[1])
        elif x := re.fullmatch(r"굴 (\d): (.+)", w): m["holes"][int(x[1])] = {"says": x[2], "at": middle(n["box"]), "box": n["box"]}
        elif w in FOOD.values():
            m["foods"][w] = {"at": middle(n["box"]), "box": n["box"]}
            if n["chosen"]: m["hand"] = w
        elif w == "시작": m["panel"] = "start"; m["go"] = middle(n["box"])
        elif x := re.fullmatch(r"(\d+)마리 먹였어요", w): m["panel"] = "over"; m["total"] = int(x[1])
        elif w == "다시 하기": m["go"] = middle(n["box"])
    return m if m["fed"] is not None and m["left"] is not None and len(m["foods"]) == 2 else None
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
    """Feeds whoever is up for some seconds, the first `wrong` of them with the wrong food. Gives how many touches went to an animal with the right food and with the wrong one, and the meadow last seen."""
    end = time.time() + seconds; right = spoilt = 0; m = meadow()
    while time.time() < end and m and not m["panel"]:
        up = [(n, h) for n, h in m["holes"].items() if h["says"] in FOOD]
        if up:
            n, h = up[0]; want = FOOD[h["says"]]
            if spoilt < wrong: want = next(f for f in FOOD.values() if f != want)
            # Both touches go in one breath, so that the animal is still up for the second.
            both = (f"input tap {int(m['foods'][want]['at'][0])} {int(m['foods'][want]['at'][1])}; " if m["hand"] != want else "") + f"input tap {int(h['at'][0])} {int(h['at'][1])}"
            sh(both)
            if want == FOOD[h["says"]]: right += 1
            else: spoilt += 1
        m = meadow()
    return right, spoilt, m

adb("install", "-r", DEBUG)
m = start(fresh=True); shot("1-start")
check(m["panel"] == "start" and m["fed"] == 0 and m["left"] == 60 and len(m["holes"]) == 9 and all(h["says"] == "비어 있음" for h in m["holes"].values()), f"a new meadow waits to be started: nine empty burrows, a minute on the clock ({m['left']} s)")
check(m["hand"] == FOOD["다람쥐"] and not named("최고", m["xml"], starts=True) and best() is None, "an acorn in hand, and no best round yet")
# The rules open and close, and the clock has not started behind them.
tap(find("놀이 방법")); check(lambda: named("굴에서 다람쥐와 토끼가", starts=True), "the rules open"); shot("2-rules")
sh("input keyevent 4"); check(lambda: (meadow() or {}).get("panel") == "start", "back closes the rules")
time.sleep(2); m = meadow(); check(m["left"] == 60, "nothing runs before the round is started")

# A round: the clock runs, animals come out, and the count follows the food that was given.
tap(m["go"]); t0 = time.time()
check(lambda: (x := meadow()) and x["panel"] is None and x["left"] < 60, "the round starts and the clock runs")
right, spoilt, m = feed(12, wrong=1); shot("3-feeding")
check(m is not None and right >= 2 and spoilt == 1, f"animals came out and were touched: {right} with their food, {spoilt} with the other's")
check(1 <= m["fed"] <= right, f"the count follows the food given: {m['fed']} fed after {right} right touches and one wrong (a touch can come too late, never count twice)")
# The other food can be taken in hand, and the mark moves with it.
other = next(f for f in FOOD.values() if f != m["hand"]); tap(m["foods"][other]["at"]); check(lambda: (meadow() or {}).get("hand") == other, "the other food is taken in hand")

# Out of sight the round stands still; so it does behind the rules.
m = meadow()
if m and not m["panel"] and m["left"] > 20:
    left = m["left"]; sh("input keyevent 3"); time.sleep(5); sh(f"am start -W -n {PKG}/com.jeiel85.ssokssok.ui.MainActivity"); time.sleep(.5); m = meadow()
    check(m is not None and left - 3 <= m["left"] <= left, f"five seconds out of sight cost no time: {left} s then {m and m['left']} s")
    tap(find("놀이 방법")); check(lambda: named("굴에서 다람쥐와 토끼가", starts=True), "the rules open in the middle of a round"); a = meadow(); time.sleep(4); b = meadow()
    check(a is not None and b is not None and a["left"] == b["left"] and a["fed"] == b["fed"], f"the clock stands still behind the rules: {a and a['left']} s and {b and b['left']} s")
    sh("input keyevent 4"); check(lambda: not named("굴에서 다람쥐와 토끼가", starts=True), "and they close")

# To the end of the round.
right2, _, m = feed(75); end = time.time() + 30
while (not m or m["panel"] != "over") and time.time() < end: time.sleep(1); m = meadow()
shot("4-over"); check(m is not None and m["panel"] == "over" and m["left"] == 0, "the round ends when the minute is up")
check(m["total"] == m["fed"] and 1 <= m["fed"] <= right + right2, f"the panel says what the count said: {m['total']} fed (touched with the right food: {right + right2})")
check(named("잘못 준 먹이 1번", m["xml"]) and named("새 기록", m["xml"]) and named(f"최고 {m['fed']}마리", m["xml"]), "one wrong food, and the first round is the best so far")
check(best() == (m["fed"], 1, m["fed"]), f"it is written down: {best()}"); first = m["fed"]
check(time.time() - t0 > 60, "a round takes a minute (and the pauses)")

# Again: a new round from nothing. Left in the middle, a round is not kept, but the best is.
tap(m["go"]); check(lambda: (x := meadow()) and x["panel"] is None and x["fed"] == 0 and x["left"] >= 55, "another round starts from nothing")
feed(4); m = start(); shot("5-again")
check(m["panel"] == "start" and m["fed"] == 0 and named(f"최고 {first}마리", m["xml"]) and best() == (first, 1, first), "opened again: no round under way, the best still there, the round that was left not counted")

# Sound off stays off.
tap(find("소리 끄기")); check(lambda: named("소리 켜기"), "the sound can be turned off")
m = start(); check(named("소리 켜기", m["xml"]), "and stays off"); tap(find("소리 켜기"))

# Other shapes of screen: the nine burrows and the two foods are whole on the screen.
def whole(what, dp):
    m = meadow(); holes = [h["box"] for h in m["holes"].values()]; foods = [f["box"] for f in m["foods"].values()]
    small = [b for b in holes if b[2] - b[0] < 80 * dp or b[3] - b[1] < 80 * dp] + [b for b in foods if b[2] - b[0] < 120 * dp or b[3] - b[1] < 48 * dp]
    shot(what.replace(" ", "-")); check(len(holes) == 9 and len(foods) == 2 and not small, f"{what}: nine burrows and two foods, none cut off ({small[:3]})")
sh("wm size 720x1280; wm density 320"); time.sleep(2); whole("a small phone", 2.0)
sh("wm size reset; wm density reset; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); whole("on its side", 2.625)
sh("settings put system user_rotation 0"); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); whole("large letters", 2.625)
sh("settings put system font_scale 1.0"); time.sleep(1)

# The release build: the shrunk app starts a round and feeds.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.ssokssok"
m = start(); check(m["panel"] == "start" and m["fed"] == 0, "the release build opens on a new meadow")
tap(m["go"]); right, _, m = feed(15); shot("9-release"); check(m is not None and right >= 1 and m["fed"] >= 1, f"the release build feeds: {m and m['fed']} fed")
log = adb("logcat", "-d", "-t", "4000"); bad = [l for l in log.splitlines() if "FATAL EXCEPTION" in l or ("AndroidRuntime" in l and "ssokssok" in l)]
check(not bad, f"nothing crashed: {bad[:3]}")
print("all good", flush=True)

"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The moves made are read back from the app's own save, so a touch that only looks right does not pass.
Which flower is open is read from what the game tells a screen reader; which flowers a press turns, and the fewest presses that open them all, are worked out here again.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.hwaljjak.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="garden" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "한 번 눌러 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="garden" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.hwaljjak.ui.MainActivity"); began = time.time()
    while "번째 뜰" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
def find(words, xml=None):
    """The middle of the thing on the screen that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
_start = start
def start(n=None):
    """Starts the game and finds its two buttons where the screen says they are."""
    global bulb, again
    _start(n); xml = screen(); bulb = find(BULB, xml) or bulb; again = find("하나 되돌리기", xml) or again
def garden(xml=None):
    """The garden as the screen tells it: how wide and how tall it is, for every cell whether its flower is open (None for stepping stones), and the middle of every cell.
    None once the garden is in full bloom, or while the screen is not all there."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 뜰, 꽃 (\d+)송이 가운데 (\d+)송이가 피었어요"', xml)
    if not m: return None
    cells = {}
    for k in re.finditer(r'content-desc="(\d+)행 (\d+)열 (디딤돌|꽃, 핌|꽃, 오므림)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cells[(int(k[1]) - 1, int(k[2]) - 1)] = (None if k[3] == "디딤돌" else k[3] == "꽃, 핌", ((int(k[4]) + int(k[6])) / 2, (int(k[5]) + int(k[7])) / 2))
    if not cells: return None
    tall = max(r for r, c in cells) + 1; wide = max(c for r, c in cells) + 1
    if len(cells) != wide * tall: return None
    flat = [cells[(i // wide, i % wide)] for i in range(wide * tall)]
    if sum(1 for o, _ in flat if o is not None) != int(m[1]) or sum(1 for o, _ in flat if o) != int(m[2]): return None
    return wide, tall, [o for o, _ in flat], [p for _, p in flat]
def near(wide, tall, state, c):
    """The flowers a press on cell c turns: itself and the flowers above, below, left and right of it."""
    x, y = c % wide, c // wide
    return sorted(b * wide + a for a, b in ((x, y), (x, y - 1), (x, y + 1), (x - 1, y), (x + 1, y)) if 0 <= a < wide and 0 <= b < tall and state[b * wide + a] is not None)
def presses(wide, tall, state):
    """The smallest set of flowers to press, each once, that opens every flower. Every shut flower has to be turned an odd number of times and every open one an even number:
    those sums are solved by elimination, and every choice they leave free is tried."""
    beds = [c for c in range(wide * tall) if state[c] is not None]; at = {c: k for k, c in enumerate(beds)}; n = len(beds); rows = []
    for c in beds:
        r = sum(1 << at[f] for f in near(wide, tall, state, c))
        rows.append(r | (0 if state[c] else 1 << n))
    lead = []; row = 0
    for col in range(n):
        pick = next((i for i in range(row, n) if rows[i] >> col & 1), None)
        if pick is None: continue
        rows[pick], rows[row] = rows[row], rows[pick]
        for i in range(n):
            if i != row and rows[i] >> col & 1: rows[i] ^= rows[row]
        lead.append(col); row += 1
    if any(rows[i] >> n & 1 for i in range(row, n)): return None
    one = sum(1 << lead[i] for i in range(row) if rows[i] >> n & 1); turns = []
    for f in (c for c in range(n) if c not in lead): turns.append((1 << f) | sum(1 << lead[i] for i in range(row) if rows[i] >> f & 1))
    best = one
    for mask in range(1, 1 << len(turns)):
        s = one
        for k, t in enumerate(turns):
            if mask >> k & 1: s ^= t
        if bin(s).count("1") < bin(best).count("1"): best = s
    return [beds[k] for k in range(n) if best >> k & 1]
def tried(wide, tall, state):
    """The fewest presses found by trying every set of flowers: only for the smallest gardens, to hold the working out against."""
    beds = [c for c in range(wide * tall) if state[c] is not None]; best = None
    for mask in range(1 << len(beds)):
        if best is not None and bin(mask).count("1") >= best: continue
        s = list(state)
        for k, c in enumerate(beds):
            if mask >> k & 1:
                for f in near(wide, tall, state, c): s[f] = not s[f]
        if all(o is None or o for o in s): best = bin(mask).count("1")
    return best
def read(what, wide=None, tall=None, stones=None, least=None):
    """Reads the garden, checks its size and stones, and gives its state, the middles of its cells and the fewest presses worked out here."""
    v = wait(garden, 10); check(v is not None, f"{what}: the garden tells a screen reader which flowers are open")
    w, t, state, at = v; way = presses(w, t, state)
    if wide: check((w, t) == (wide, tall) and sum(1 for o in state if o is None) == stones and any(o is False for o in state), f"{what} is {wide} by {tall} with {stones} stepping stones, and some of its flowers are shut")
    check(way is not None and (least is None or len(way) == least), f"{what}: the fewest presses that open every flower are {len(way) if way is not None else 'none'}, as worked out here")
    return w, t, state, at, way
def now(): v = garden(); return None if v is None else v[2]
def log(*taps): return [str(t) for t in taps]

settle(); start()
shot("1-start")
w, t, state, at, way = read("garden 1", 3, 3, 0, 1)
check(tried(w, t, state) == 1, "trying every set of flowers finds the same: one press")
a = next(c for c in range(9) if c not in way and len(near(w, t, state, c)) == 3)
tap(at[a]); check(lambda: steps() == log(a), f"a tap on the flower of row {a // w + 1}, column {a % w + 1} was written down", 10)
want = [(not o) if c in near(w, t, state, a) else o for c, o in enumerate(state)]
check(lambda: now() == want, f"it turned that flower and the two beside it, {len(near(w, t, state, a))} in all, and no other", 8)
shot("2-pressed")
tap(at[a]); check(lambda: steps() == log(a, a) and now() == state, "the same press again put every flower back", 10)
press(again, lambda: steps() == log(a), "the button took the last press back"); check(lambda: now() == want, "and the flowers are turned again", 8)
press(again, lambda: steps() == [], "once more: nothing pressed"); check(lambda: now() == state, "and the garden is as it began", 8)
# A finger that slides off the flower it came down on presses nothing.
b = next(c for c in range(9) if abs(c % w - a % w) + abs(c // w - a // w) >= 2)
drag(at[a], at[b]); time.sleep(1.5); check(steps() == [] and now() == state, "a stroke from one flower to another pressed neither")
tap(at[a]); check(lambda: steps() == log(a), "pressed once more", 10)
start(); check(lambda: steps() == log(a) and now() == want, "the garden is as it was left after a restart", 10)
press(again, lambda: steps() == [], "taken back")
for c in way: tap(at[c])
xml = wait(lambda: (lambda x: x if "다음 뜰로" in x else None)(screen()), 12) or ""
check("활짝 피었어요" in xml and f"가장 적은 {len(way)}번 만에 피웠어요" in xml and steps() == log(*way), "the press worked out here opened every flower: the garden is done, the game says so, and that it took the fewest presses")
time.sleep(2.5); shot("3-done")
tap(find("다음 뜰로")); time.sleep(1.5); check(lambda: number() == 2 and steps() == [], "the next garden came")

# More presses than needed are counted, and the fewest is told.
start(2); w, t, state, at, way = read("garden 2", 3, 3, 0, 2)
check(tried(w, t, state) == 2, "trying every set of flowers finds the same: two presses")
a = next(c for c in range(9) if c not in way)
tap(at[a]); tap(at[a]); check(lambda: steps() == log(a, a) and now() == state, "two presses on one flower left the garden as it was", 10)
for c in way: tap(at[c])
xml = wait(lambda: (lambda x: x if "다음 뜰로" in x else None)(screen()), 12) or ""
check("4번 눌러 피웠어요. 가장 적게는 2번이에요" in xml and steps() == log(a, a, *way), "the garden is done after four presses, and the game says that two would have done")

# Garden 8 is the first with stepping stones: nothing grows there, a press there does nothing, and a press beside it turns one flower less.
start(8); w, t, state, at, way = read("garden 8", 4, 4, 1, 4)
stone = state.index(None); beside = next(c for c in range(len(state)) if state[c] is not None and abs(c % w - stone % w) + abs(c // w - stone // w) == 1 and c not in way)
tap(at[stone]); time.sleep(1.5); check(steps() == [] and now() == state, "a tap on the stepping stones pressed nothing")
tap(at[beside]); want = [(not o) if c in near(w, t, state, beside) else o for c, o in enumerate(state)]
check(lambda: steps() == log(beside) and now() == want and stone not in near(w, t, state, beside), f"a press beside the stones turned {len(near(w, t, state, beside))} flowers, the stones not among them", 10)
shot("stones")

def helped(times, what):
    """Presses help so many times, each press waiting to be written down. Stops when the garden is in full bloom."""
    for k in range(times):
        if "다음 뜰로" in screen(): return k
        m = len(steps()); press(bulb, lambda: len(steps()) > m or "다음 뜰로" in screen(), f"{what}: help pressed flower {k + 1}", 10)
    return times
for number_, wide, tall, stones, least in ((5, 4, 4, 0, 3), (12, 4, 5, 1, 5), (22, 4, 5, 2, 8), (26, 5, 5, 3, 9), (41, 5, 6, 3, 10), (60, 5, 6, 2, 10)):
    start(number_); w, t, state, at, way = read(f"garden {number_}", wide, tall, stones, least)
    helped(2, f"garden {number_}"); time.sleep(.8); s = now()
    check(s is not None and len(steps()) == 2 and len(presses(w, t, s)) == least - 2, f"after two presses of help garden {number_} is two presses nearer to full bloom, as worked out here")
    shot(f"garden-{number_:02d}")
# Help alone opens a garden, in the fewest presses.
start(3); w, t, state, at, way = read("garden 3", 3, 3, 0, 3); made = helped(9, "garden 3")
check(lambda: "다음 뜰로" in screen() and "활짝 피었어요" in screen() and "가장 적은 3번 만에 피웠어요" in screen(), f"help alone opened garden 3 in {made} presses, the fewest", 10)
check(made == 3 and len(steps()) == 3, "three presses were written down")
time.sleep(2.5); shot("garden-03-done")
start(14); tap(find("활짝 핀 뜰 보기")); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(27); shot(f"size-{size}")
    sw, shh = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * sw, y * shh))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Hwaljjak:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.hwaljjak/.ui.MainActivity")
check(lambda: "com.jeiel85.hwaljjak/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")

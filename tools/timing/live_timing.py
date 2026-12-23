#!/usr/bin/env python3
"""Timing run of the Live page on a TV: the baseline steps of docs/live-rewrite-plan.md as fixed keys and waits.

Only for a debug build made with -Powntv.devTools=true, and only when the owner has said the TV is free.
It sends key events and reads frame statistics and the OwnTVPerf log, nothing else. Before every step and
every OK it checks that the app is in front; a held key is checked every two seconds and always released.
It never presses OK where the step before was not confirmed by the log.

  live_timing.py --serial TV check
  live_timing.py --serial TV run GROUP --dir ltr|rtl --run 1 --out FOLDER [--steps 8]
  live_timing.py --serial TV reset --dir ltr|rtl --out FOLDER
  live_timing.py report --out FOLDER

Start positions: start = app just started, focus on the For you tab; all = Live, All channels chosen, focus on
its first channel; category = All channels chosen, focus (no OK) on a large open category in the list whose
next entry is open too and whose first channel plays and has a guide.
"""
import argparse, json, pathlib, re, statistics, subprocess, sys, time

PKG = "dev.usameje.monotv.debug"
DEVICE = "amzkeyboard"  # the TV's own virtual keyboard: a key on it can really be held
KEY = {"UP": 103, "LEFT": 105, "RIGHT": 106, "DOWN": 108, "MENU": 139, "BACK": 158, "OK": 353, "CH_DOWN": 403}
SILENCE = 10
FRONT = f"dumpsys activity activities | grep mResumedActivity | grep -q ' {PKG}/'"


class Stop(Exception):
    pass


class Tv:
    def __init__(self, serial, adb, out=None):
        self.base = [adb, "-s", serial]
        self.lines, self.log, self.event = [], None, None
        self.logfile = out

    def sh(self, script, timeout=60):
        return subprocess.run(self.base + ["shell", script], capture_output=True, text=True, timeout=timeout)

    def find_keyboard(self):
        found = re.search(rf"{DEVICE}.*?Path: (/dev/input/event\d+)", self.sh(f"dumpsys input | grep -A14 '{DEVICE}'").stdout, re.S)
        if not found:
            raise Stop("no virtual keyboard on this TV")
        self.event = found.group(1)

    def front(self):
        if self.sh(FRONT).returncode != 0:
            raise Stop("MonoTV Debug is not in front")

    def tap(self, *keys, gap=0.5):
        """Short presses, each [gap] seconds after the one before, timed on the TV."""
        one = lambda k: f"sendevent {self.event} 1 {KEY[k]} 1; sendevent {self.event} 0 0 0; sendevent {self.event} 1 {KEY[k]} 0; sendevent {self.event} 0 0 0"
        self.front()
        if self.sh(f"; sleep {gap}; ".join(map(one, keys)), timeout=60 + gap * len(keys)).returncode != 0:
            raise Stop("a key was not sent")

    def hold(self, key, seconds):
        code = KEY[key]
        up = f"sendevent {self.event} 1 {code} 0; sendevent {self.event} 0 0 0"
        self.front()
        done = self.sh(
            f"trap '{up}' EXIT; trap 'exit 8' HUP INT TERM PIPE; sendevent {self.event} 1 {code} 1; sendevent {self.event} 0 0 0; "
            f"i=0; while [ $i -lt {seconds // 2} ]; do sleep 2; {FRONT} || exit 9; i=$((i+1)); done", timeout=seconds + 60)
        if done.returncode != 0:
            raise Stop("MonoTV Debug left the front while a key was held; the key is released")

    # --- what the app reports ---

    def listen(self):
        self.file = open(self.logfile, "w+")
        self.log = subprocess.Popen(self.base + ["logcat", "-v", "epoch", "-T", "1", "-s", "OwnTVPerf"], stdout=self.file)
        time.sleep(1)

    def mark(self):
        return self.logfile.stat().st_size

    def since(self, mark, kind):
        with open(self.logfile) as f:
            f.seek(mark)
            return [dict(re.findall(r"(\w+)=(\S+)", l)) for l in f if re.search(rf": {kind} ", l)]

    def expect(self, mark, kind, seconds, what):
        end = time.time() + seconds
        while time.time() < end:
            if self.since(mark, kind):
                return
            time.sleep(0.1)
        raise Stop(f"no '{kind}' line: {what}")

    def frames(self):
        text = self.sh(f"dumpsys gfxinfo {PKG} | grep -E 'Total frames|Janky frames|percentile'").stdout
        get = lambda p: int(re.search(p, text).group(1))
        return {"frames": get(r"rendered: (\d+)"), "janky": get(r"Janky frames: (\d+)"),
                **{f"p{n}": get(rf"\b{n}th percentile: (\d+)") for n in (50, 90, 95, 99)}}

    def close(self):
        if self.log:
            self.log.terminate()


def in_grid(tv, what):
    """One row down and up again: only the grid answers with a line, so OK is safe to use afterwards."""
    mark = tv.mark()
    tv.tap("DOWN")
    tv.expect(mark, "live_focus_step", 3, what)
    row = int(tv.since(mark, "live_focus_step")[0]["row"])
    time.sleep(0.5)
    tv.tap("UP")
    time.sleep(1)
    return row


def to_grid(tv, end, what):
    """[in_grid], also from the category list: there the key towards the grid enters the chosen category. No OK."""
    try:
        return in_grid(tv, what)
    except Stop:
        tv.tap(end)
        time.sleep(2)
        return in_grid(tv, what)


def choose(tv, *keys):
    """[keys] in the category list, then OK; nothing more is pressed when no rows come (a closed category)."""
    if keys:
        tv.tap(*keys)
        time.sleep(0.7)
    mark = tv.mark()
    tv.tap("OK")
    tv.expect(mark, "live_category", 8, "the category showed no rows (closed, empty or already chosen)")
    time.sleep(3)


def step1(tv, end):
    tv.tap(end)
    time.sleep(10)


def step2(tv, end):
    tv.hold("DOWN", 20)
    tv.hold("UP", 10)


def step3(tv, end):
    tv.tap(*["CH_DOWN"] * 10, gap=1)


def step4_scroll(tv, end):
    tv.tap("BACK")
    time.sleep(1)
    tv.hold("DOWN", 10)


def step4_open(tv, end):
    choose(tv)


def step5(tv, end):
    tv.tap(*["DOWN"] * 20)


def step6(tv, end):
    tv.tap(*[end] * 10)


def step7(tv, end):
    for _ in range(3):
        tv.tap("MENU")
        time.sleep(2)
        tv.tap("BACK")
        time.sleep(2)


def step8(tv, end):
    for _ in range(3):
        tv.tap("OK")
        time.sleep(5)
        mark = tv.mark()
        tv.tap("BACK")
        try:
            tv.expect(mark, "live_preview", 4, "")
        except Stop:  # the first Back only hid the player's controls
            tv.tap("BACK")
            tv.expect(mark, "live_preview", 6, "the page did not come back after the player")
        time.sleep(3)


def step9(tv, end):
    for _ in range(3):
        tv.tap("BACK")
        time.sleep(1)
        choose(tv, "DOWN")
        tv.tap("BACK")
        time.sleep(1)
        choose(tv, "UP")


def after_step4_scroll(tv, end):
    tv.tap(end)  # back into the grid of All channels
    time.sleep(2)
    to_top(tv, end)


def to_top(tv, end):
    """From any row of the chosen, open category to its first one."""
    to_grid(tv, end, "the focus is neither in the grid nor in the list")
    tv.tap("BACK")
    time.sleep(1)
    tv.tap("OK")  # the chosen category again, from its top
    time.sleep(3)
    # After a long way down the first rows may not be loaded when OK asks for them; focus then stays in the list.
    if to_grid(tv, end, "the category did not open") > 2:
        raise Stop("the list is not at its top")


def still_in_grid(tv, end):
    in_grid(tv, "the focus is not in the grid")


def after_step6(tv, end):
    tv.tap("BACK")  # from a later time to now
    time.sleep(1)
    in_grid(tv, "Back did not return to now")


def after_category(tv, end):
    tv.tap("BACK")
    time.sleep(1)
    choose(tv, "DOWN")  # so that the next run chooses the large one anew
    tv.tap("BACK")
    time.sleep(1)
    tv.tap("UP")


def check_moves(count):
    def check(tv, mark):
        seen = len(tv.since(mark, "live_focus_step"))
        if seen < count:
            raise Stop(f"{seen} of {count} moves reached the grid")
    return check


def check_hold(tv, mark):
    """A held key cancels the steps it overtakes, so few are logged: the distance tells whether it worked."""
    rows = [int(l["row"]) for l in tv.since(mark, "live_focus_step")]
    if not rows or max(rows) < 50 or rows[-1] >= max(rows):
        raise Stop(f"the held keys did not move down and up again (rows {rows[:3]}...{rows[-3:]})")


# name: (what it does, how the log confirms it, what puts things back afterwards)
GROUPS = {
    "start": [("1", step1, lambda tv, m: tv.expect(m, "live_preview", 5, "Live did not open or its preview is off"), None)],
    "all": [("2", step2, check_hold, None), ("3", step3, check_moves(10), None), ("4 list", step4_scroll, None, after_step4_scroll)],
    "category": [("4 open", step4_open, None, None), ("5", step5, check_moves(20), None), ("9", step9, None, still_in_grid), ("8", step8, None, still_in_grid),
                 ("7", step7, lambda tv, m: in_grid(tv, "the panel did not open and close"), None), ("6", step6, None, after_step6)],
}


def run(args):
    out = pathlib.Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    name = f"{args.group}-{args.run}"
    tv = Tv(args.serial, args.adb, out / f"{name}.log")
    end = "RIGHT" if args.dir == "ltr" else "LEFT"
    wanted = args.steps.split(",") if args.steps else None
    path = out / f"{name}.json"
    done = json.loads(path.read_text()) if wanted and path.exists() else {}
    try:
        tv.find_keyboard()
        tv.front()
        tv.listen()
        for label, act, check, after in GROUPS[args.group]:
            if wanted and label not in wanted:
                continue
            tv.front()
            tv.sh(f"dumpsys gfxinfo {PKG} reset > /dev/null")
            mark = tv.mark()
            act(tv, end)
            time.sleep(1)
            kinds = ("live_focus_step", "live_category", "live_preview", "live_preview_playing", "heading_query")
            result = {"frames": tv.frames(), "log": {k: tv.since(mark, k) for k in kinds}}
            if check:
                check(tv, mark)
            done[label] = result
            path.write_text(json.dumps(done, indent=1))
            print(f"step {label}: ok  {result['frames']}  " + " ".join(f"{k}={len(v)}" for k, v in result["log"].items() if v), flush=True)
            if after:
                after(tv, end)
            time.sleep(SILENCE)
        if args.group == "category" and not wanted:
            after_category(tv, end)
        print("finished")
        return 0
    except (Stop, subprocess.TimeoutExpired) as e:
        print(f"STOPPED: {e}. No more keys are sent.")
        return 1
    finally:
        tv.close()


def reset(args):
    """Back to the first channel, after a run that stopped half way in the grid."""
    out = pathlib.Path(args.out)
    tv = Tv(args.serial, args.adb, out / "reset.log")
    try:
        tv.find_keyboard()
        tv.listen()
        to_top(tv, "RIGHT" if args.dir == "ltr" else "LEFT")
        print("at the first channel")
        return 0
    except Stop as e:
        print(f"STOPPED: {e}. No more keys are sent.")
        return 1
    finally:
        tv.close()


def values(step):
    """The numbers of one step in one run."""
    f, log = step["frames"], step["log"]
    found = {"frames": f["frames"], "slow frames %": round(100 * f["janky"] / max(f["frames"], 1), 1), "p50 ms": f["p50"], "p90 ms": f["p90"], "p95 ms": f["p95"], "p99 ms": f["p99"]}
    for kind, field, label in (("live_focus_step", "ms", "focus step"), ("live_category", "ms", "category to rows"), ("live_preview", "checksMs", "preview checks"), ("live_preview_playing", "ms", "preview playing")):
        times = [int(l[field]) for l in log[kind]]
        if label == "focus step" and times:
            found["deepest row"] = max(int(l["row"]) for l in log[kind])
        if times:
            found[f"{label} ms, median"] = statistics.median(times)
            found[f"{label} ms, slowest"] = max(times)
    return found


def report(args):
    print("| Step | Number | Median of runs | Worst run | Runs |\n| :-- | :-- | --: | --: | --: |")
    for group, steps in GROUPS.items():
        runs = [json.loads(p.read_text()) for p in sorted(pathlib.Path(args.out).glob(f"{group}-*.json"))]
        for label, *_ in steps:
            each = [values(r[label]) for r in runs if label in r]
            if label == "8":
                # Back from the player the stream already plays, so that line comes a round late and times nothing.
                each = [{n: x for n, x in v.items() if not n.startswith("preview playing")} for v in each]
            for number in dict.fromkeys(n for v in each for n in v):
                got = [v[number] for v in each if number in v]
                worst = min(got) if number in ("frames", "deepest row") else max(got)
                print(f"| {label} | {number} | {statistics.median(got):g} | {worst:g} | {len(got)} |")


def check(args):
    tv = Tv(args.serial, args.adb)
    tv.find_keyboard()
    print("keyboard found; app in front:", tv.sh(FRONT).returncode == 0)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--serial")
    p.add_argument("--adb", default="adb")
    sub = p.add_subparsers(dest="command", required=True)
    sub.add_parser("check")
    r = sub.add_parser("run")
    r.add_argument("group", choices=GROUPS)
    r.add_argument("--dir", choices=("ltr", "rtl"), required=True)
    r.add_argument("--run", type=int, required=True)
    r.add_argument("--steps")
    r.add_argument("--out", required=True)
    sub.add_parser("report").add_argument("--out", required=True)
    b = sub.add_parser("reset")
    b.add_argument("--dir", choices=("ltr", "rtl"), required=True)
    b.add_argument("--out", required=True)
    args = p.parse_args()
    sys.exit({"check": check, "run": run, "reset": reset, "report": report}[args.command](args))


if __name__ == "__main__":
    main()

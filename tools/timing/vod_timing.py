#!/usr/bin/env python3
"""Timing run of the Movies and Series pages on a TV, with the keys, checks and stops of live_timing.py.

Only for a debug build made with -Powntv.devTools=true, and only when the owner has said the TV is free.
It never plays anything: OK is pressed only on "All", on an open category's chip or on a poster, each
confirmed by the log line of the step before. The Continue watching row, where OK plays, is passed over.

  vod_timing.py --serial TV open --page movies|series --dir ltr|rtl --run 1 --out FOLDER [--restart]
  vod_timing.py --serial TV run --page movies|series --dir ltr|rtl --run 1 --out FOLDER [--restart]
  vod_timing.py report --out FOLDER [--against OLDER_FOLDER]

Start positions: open = app just started, focus on the For you tab ([--restart]: the script ends
the app and starts it again first, only when the owner allowed it). run = the page open, focus on its tab
(with [--restart] the script starts the app and opens the page itself, so that every run is equally cold).
"""
import argparse, base64, json, pathlib, statistics, struct, subprocess, sys, time

from live_timing import KEY, PKG, SILENCE, Stop, Tv

TABS = {"movies": 2, "series": 3}  # presses from For you
KINDS = ("vod_page", "vod_focus", "vod_return", "vod_hub_build", "vod_grid", "vod_grid_read", "vod_details", "vod_read", "image_decode")
CONTINUE = "hub_continue"


class Wrong(Stop):
    """Something is wrong with the app or the page: exit code 2, and no run may simply be repeated."""


def last(tv, mark, kind):
    found = tv.since(mark, kind)
    return found[-1] if found else None


def tap_for(tv, key, kind, what, seconds=4):
    mark = tv.mark()
    tv.tap(key)
    tv.expect(mark, kind, seconds, what)
    time.sleep(0.7)
    return last(tv, mark, kind)


def burst(tv, keys):
    """Several presses written in one go, so that no tab passed on the way rests long enough to open."""
    long = "q" if tv.sh("head -c5 /system/bin/sh | tail -c1 | od -An -tu1").stdout.strip() == "2" else "i"
    events = b"".join(struct.pack(f"<{long}{long}HHi", 0, 0, *e) for k in keys for e in ((1, KEY[k], 1), (0, 0, 0), (1, KEY[k], 0), (0, 0, 0)))
    tv.front()
    if tv.sh(f"echo {base64.b64encode(events).decode()} | base64 -d > {tv.event}").returncode != 0:
        raise Stop("the presses were not sent")


def listen(tv):
    """Follows the log, proven by a line of its own: now and then the listener starts and hears nothing."""
    for _ in range(4):
        tv.listen()
        tv.sh("log -t OwnTVPerf 'listener ready=1'")
        end = time.time() + 5
        while time.time() < end:
            if tv.since(0, "listener"):
                return
            time.sleep(0.2)
        tv.close()
    raise Stop("the log cannot be followed")


def awake(tv):
    if "mWakefulness=Awake" not in tv.sh("dumpsys power | grep mWakefulness=").stdout:
        raise Stop("the screen is not on")


def restart(tv):
    """Ends the app and starts it again, data untouched. Only when the owner allowed it for these runs."""
    tv.sh(f"am force-stop {PKG}")
    time.sleep(3)
    mark = tv.mark()
    started = tv.sh(f"am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -n {PKG}/tv.own.owntv.MainActivity")
    if started.returncode != 0 or "Error" in started.stdout + started.stderr:
        raise Stop("the app did not start")
    # For you decodes pictures; a profile or PIN screen, or a start that hangs, does not. No key before that.
    tv.expect(mark, "image_decode", 75, "For you did not appear after the start")
    time.sleep(30)  # start-up work is over, focus is on For you


# --- moving about, each step confirmed ---

def into_rows(tv):
    """From the tab bar over the hero's buttons to the hub's first row; a card or a chip answers."""
    for _ in range(5):
        mark = tv.mark()
        tv.tap("DOWN")
        time.sleep(1.2)
        if tv.since(mark, "vod_focus") or tv.since(mark, "vod_tile"):
            return mark
    raise Stop("the focus did not reach the hub's rows")


def to_tab(tv):
    """Back from a hub row to the tab bar. Only right after a hub card or chip answered."""
    tv.tap("BACK")
    time.sleep(1.5)


def to_poster(tv):
    """Down from the tab bar to the first full row of posters (never Continue watching; My List can be short)."""
    mark = into_rows(tv)
    for _ in range(6):
        seen = last(tv, mark, "vod_focus")
        if seen and seen["row"].startswith("hub_") and seen["row"] not in (CONTINUE, "hub_my_list"):
            return seen["row"]
        mark = tv.mark()
        tv.tap("DOWN")
        time.sleep(1.2)
    raise Stop("no row of posters found")


def to_chip(tv, end, wanted):
    """Down from the tab bar to the Categories row, then to a chip that [wanted] accepts."""
    mark = into_rows(tv)
    for _ in range(6):
        chip = last(tv, mark, "vod_tile")
        if chip:
            break
        mark = tv.mark()
        tv.tap("DOWN")
        time.sleep(1.2)
    else:
        raise Stop("the Categories row was not found")
    for _ in range(5):
        if wanted(chip["key"]):
            return chip["key"]
        chip = tap_for(tv, end, "vod_tile", "no next category chip")
    raise Stop("the wanted category chip was not found")


def open_details(tv, times):
    """OK on the poster that has focus, 5 seconds, Back; the card must have focus again before the next OK."""
    for _ in range(times):
        mark = tv.mark()
        tv.tap("OK")
        tv.expect(mark, "vod_details", 3, "Details was not opened")
        time.sleep(5)
        mark = tv.mark()
        tv.tap("BACK")
        tv.expect(mark, "vod_return", 6, "the card did not take focus after Details")
        time.sleep(3)


# --- the steps ---

def check_moves(count):
    def check(tv, mark):
        seen = len(tv.since(mark, "vod_focus"))
        if seen < count:
            raise Stop(f"{seen} of {count} moves reached a card")
    return check


def check_hold(tv, mark):
    if len(tv.since(mark, "vod_focus")) < 3:
        raise Stop("the held keys moved nothing")


def no_crash(tv):
    """A crash or a hang of the app during this run ends it. Only the kind is read, never a message."""
    found = tv.sh(f"logcat -d -b events -v epoch -t '{tv.started}' -s am_crash am_anr | grep {PKG}").stdout
    if found.strip():
        raise Wrong("the app crashed or hung")


def same_title(tv, mark):
    """Back from Details must land on the title that was opened."""
    opened, back = last(tv, mark, "vod_details"), last(tv, mark, "vod_return")
    print(f"opened id {opened['id']}, back on id {back['id']} at {back['index']}: {'same title' if opened['id'] == back['id'] else 'WRONG TITLE'}", flush=True)
    if opened["id"] != back["id"]:
        raise Wrong("Back from Details landed on another title")


def no_check(tv, mark):
    return None


def hub_hold(tv, end):
    tv.hold("DOWN", 14)
    tv.hold("UP", 8)


def hub_hold_short(tv, end):
    tv.hold("DOWN", 6)
    tv.hold("UP", 6)


def row_move(tv, end):
    start = {"RIGHT": "LEFT", "LEFT": "RIGHT"}[end]
    tv.tap(*[end] * 10)
    tv.tap(*[start] * 5)


def steps(short=False):
    """(name, how to get there, what is timed, how the log confirms it, how to get back)"""
    # Short: only to see that every step works. The grid is held as long, so that its first titles leave memory.
    category = lambda key: key not in ("all_categories", "all", "other", "favorites")
    return [
        ("hub hold", lambda tv, e: into_rows(tv), hub_hold_short if short else hub_hold, check_hold, lambda tv, e: hub_top(tv)),
        ("hub presses", lambda tv, e: to_poster(tv), lambda tv, e: tv.tap(*["DOWN"] * 8, gap=1), no_check, lambda tv, e: to_tab(tv)),
        ("hub row", lambda tv, e: to_poster(tv), row_move, check_moves(12), None),
        ("hub details", None, lambda tv, e: open_details(tv, 1 if short else 3), no_check, lambda tv, e: to_tab(tv)),
        ("open all", lambda tv, e: to_chip(tv, e, lambda k: k == "all"), open_chip, no_check, None),
        # Near the top: far down the list a card may not take focus again after Details.
        ("grid details", lambda tv, e: into_grid(tv), lambda tv, e: open_details(tv, 1 if short else 3), no_check, None),
        ("grid presses", None, lambda tv, e: tv.tap(*["DOWN"] * 10 + [e] * 3, gap=0.7), check_moves(10), None),
        ("grid hold", None, grid_hold, check_hold, None),
        ("grid details far down", lambda tv, e: into_grid(tv), lambda tv, e: open_details(tv, 1), same_title, leave_grid),
        ("open category", lambda tv, e: to_chip(tv, e, category), open_chip, no_check, leave_from_top),
    ]


def hub_top(tv):
    """After holding Up the focus is on a row, on Play or on the tab bar; Up until nothing answers ends on the tab bar."""
    for _ in range(12):
        mark = tv.mark()
        tv.tap("UP")
        time.sleep(1)
        if not (tv.since(mark, "vod_focus") or tv.since(mark, "vod_tile")):
            tv.tap("UP")
            time.sleep(1)
            return
    raise Stop("the top of the hub was not reached")


def open_chip(tv, end):
    mark = tv.mark()
    tv.tap("OK")
    tv.expect(mark, "vod_grid", 15, "the category showed no titles")
    time.sleep(4)


def into_grid(tv):
    """Focus on a card of the grid: after opening it, it is on the tab bar, a pill or a card."""
    for _ in range(4):
        mark = tv.mark()
        tv.tap("DOWN")
        time.sleep(1)
        seen = last(tv, mark, "vod_focus")
        if seen and seen["row"] == "grid":
            return
    raise Stop("the focus did not reach the grid")


def grid_hold(tv, end):
    tv.hold("DOWN", 20)
    tv.hold("UP", 10)


def leave_from_top(tv, end):
    """A newly chosen category starts at its first row, however far down the last one was left."""
    mark = tv.mark()
    into_grid(tv)
    index = int(last(tv, mark, "vod_focus")["index"])
    print(f"the category starts at place {index}", flush=True)
    if index >= 12:
        raise Wrong("the category did not start at its first titles")
    out_of_grid(tv)


def leave_grid(tv, end):
    into_grid(tv)
    out_of_grid(tv)


def out_of_grid(tv):
    tap_for(tv, "BACK", "vod_tile", "Back did not return to the category's chip", 6)
    to_tab(tv)


# --- running ---

def timed(tv, act, end, check):
    tv.front()
    tv.sh(f"dumpsys gfxinfo {PKG} reset > /dev/null")
    mark = tv.mark()
    act(tv, end)
    time.sleep(1)
    result = {"frames": tv.frames(), "log": {k: tv.since(mark, k) for k in KINDS}}
    check(tv, mark)
    return result


def measure(args, jobs, prepare=None):
    out = pathlib.Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    name = f"{args.command}-{args.page}-{args.run}"
    tv = Tv(args.serial, args.adb, out / f"{name}.log")
    end = "RIGHT" if args.dir == "ltr" else "LEFT"
    done = {}
    try:
        awake(tv)
        tv.find_keyboard()
        tv.started = tv.sh("date '+%m-%d %H:%M:%S.000'").stdout.strip()
        listen(tv)
        if prepare:
            prepare(tv)
        tv.front()
        for label, before, act, check, after in jobs:
            awake(tv)
            if before:
                before(tv, end)
                time.sleep(2)
            done[label] = timed(tv, act, end, check)
            no_crash(tv)
            (out / f"{name}.json").write_text(json.dumps(done, indent=1))
            print(f"{label}: ok  {done[label]['frames']}  " + " ".join(f"{k}={len(v)}" for k, v in done[label]["log"].items() if v), flush=True)
            if after:
                after(tv, end)
            time.sleep(SILENCE / 2)
        print("finished")
        return 0
    except (Stop, subprocess.TimeoutExpired) as e:
        print(f"STOPPED: {e}. No more keys are sent.")
        return 2 if isinstance(e, Wrong) else 1
    finally:
        tv.close()


def open_page(tv, end, page):
    mark = tv.mark()
    burst(tv, [end] * TABS[page])
    try:
        tv.expect(mark, "vod_page", 10, "")
    except Stop:
        raise Wrong("the page did not open: another page, a profile or a PIN screen, or the focus was not on For you")
    if any(l["series"] != str(page == "series").lower() for l in tv.since(mark, "vod_page")):
        raise Wrong("another page opened: the focus was not on For you")
    time.sleep(12)


def start(args):
    prepare = restart if args.restart else None
    opening = lambda tv, end: open_page(tv, end, args.page)
    if args.command == "open":
        return measure(args, [("first opening", None, opening, no_check, None)], prepare)
    jobs = steps(args.short)
    if args.restart:
        label, before, act, check, after = jobs[0]
        jobs[0] = (label, lambda tv, end: (opening(tv, end), before(tv, end)), act, check, after)
    return measure(args, jobs, prepare)


# --- the report ---

def values(step):
    f, log = step["frames"], step["log"]
    found = {"frames": f["frames"], "slow frames %": round(100 * f["janky"] / max(f["frames"], 1), 1),
             **{f"p{n} ms": f[f"p{n}"] for n in (50, 90, 95, 99)}}

    def times(kind, field, label, scale=1):
        got = [int(l[field]) / scale for l in log.get(kind, [])]
        if got:
            found[f"{label}, median"] = round(statistics.median(got), 1)
            found[f"{label}, highest"] = round(max(got), 1)

    times("vod_focus", "ms", "key to focus ms")
    times("vod_focus", "cards", "cards composed per step")
    times("vod_focus", "cardUs", "card facts per step ms", 1000)
    times("vod_focus", "heroUs", "grid hero per step ms", 1000)
    times("vod_hub_build", "us", "hub text build ms", 1000)
    times("vod_hub_build", "titles", "titles per hub build")
    times("vod_return", "ms", "back to card ms")
    times("vod_grid", "ms", "category to titles ms")
    times("vod_grid_read", "ms", "grid page read ms")
    times("vod_read", "ms", "database read ms")
    times("image_decode", "ms", "picture decode ms")
    if log["vod_hub_build"]:
        found["hub text builds"] = len(log["vod_hub_build"])
        found["hub text total ms"] = round(sum(int(l["us"]) for l in log["vod_hub_build"]) / 1000)
    if log["vod_focus"]:
        found["steps seen"] = len(log["vod_focus"])
    for l in log["vod_page"]:
        found.setdefault(f"page {l['stage']} ms", int(l["ms"]))
    return found


def collect(folder):
    """{(page, step): {number: (median, worst, runs)}}"""
    each = {}
    for path in sorted(pathlib.Path(folder).glob("*.json")):
        _, page, _ = path.stem.split("-")
        for label, step in json.loads(path.read_text()).items():
            each.setdefault((page, label), []).append(values(step))
    result = {}
    for key, runs in each.items():
        for number in dict.fromkeys(n for v in runs for n in v):
            got = [v[number] for v in runs if number in v]
            worst = min(got) if number in ("frames", "steps seen") else max(got)
            result.setdefault(key, {})[number] = (statistics.median(got), worst, len(got))
    return result


def report(args):
    now = collect(args.out)
    then = collect(args.against) if args.against else {}
    cell = lambda v: f"{v[0]:g} ({v[1]:g})" if v else "-"
    print("| Page | Step | Number |" + (" Before |" if then else "") + " Median (worst) | Runs |")
    print("| :-- | :-- | :-- | --: | --: |" + (" --: |" if then else ""))
    for (page, label), numbers in now.items():
        for number, v in numbers.items():
            old = f" {cell(then.get((page, label), {}).get(number))} |" if then else ""
            print(f"| {page} | {label} | {number} |{old} {cell(v)} | {v[2]} |")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--serial")
    p.add_argument("--adb", default="adb")
    sub = p.add_subparsers(dest="command", required=True)
    for name in ("open", "run"):
        r = sub.add_parser(name)
        r.add_argument("--page", choices=TABS, required=True)
        r.add_argument("--dir", choices=("ltr", "rtl"), required=True)
        r.add_argument("--run", type=int, required=True)
        r.add_argument("--out", required=True)
        r.add_argument("--restart", action="store_true")
        r.add_argument("--short", action="store_true")
    r = sub.add_parser("report")
    r.add_argument("--out", required=True)
    r.add_argument("--against")
    args = p.parse_args()
    if args.command == "report":
        return report(args)
    sys.exit(start(args))


if __name__ == "__main__":
    main()

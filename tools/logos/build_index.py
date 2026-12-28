#!/usr/bin/env python3
"""Builds the TV app's channel logo index: which logo link belongs to which channel name and country.

The index holds links only, no pictures. Sources: iptv-org's channel list and one fixed commit of picons.
Usage: see README.md in this folder. To remove one logo no rebuild is needed: add a line to
tv/app/src/main/assets/channel_logos_removed.txt.
"""
import collections
import gzip
import json
import re
import struct
import sys
import unicodedata

MAGIC = 0x4D4C4F47
MAX_PICON_BYTES = 200_000
NUMBER_WORDS = {w: str(i + 1) for i, w in enumerate("one two three four five six seven eight nine ten".split())}
RANKS = {"PNG": 0, "WebP": 0, "JPEG": 0, "SVG": 1, "GIF": 1}
LANGUAGES = set("english french german spanish italian portuguese arabic turkish russian greek hungarian polish persian".split())
# This site refuses every app that asks for a picture (403).
CLOSED_HOST = "//static.wikia.nocookie.net/"
# Playlists name the countries of former Yugoslavia in one word, which iptv-org has no region for.
MORE_REGIONS = {"exyu": "ba hr me mk rs si xk"}
# A region or language of more countries than this says too little.
MANY_COUNTRIES, MANY_SPEAK = 100, 12
# So many of a name's owners must be one company before the name is its brand everywhere.
OF_ONE_COMPANY = 0.6
# LogoIndex.SHORT: a name of so few letters can be another channel's in a region of many countries.
SHORT = 7
# How a feed is written when it only names a picture quality: "SD" of "TF1" is TF1 itself.
PLAIN_FEED = re.compile(r"(?:SD|HD|FHD|UHD|4K|HDR|Digital|\s)+", re.I)
CALL_SIGN = re.compile(r"([KW][A-Z]{2,3})(?:-[A-Z]{1,3}\d?)?")
QUALITY_END = re.compile(r"(?:\s+(?:HD|FHD|UHD|4K|SD))+$", re.I)
ARABIC = {"\u0623": "\u0627", "\u0625": "\u0627", "\u0622": "\u0627", "\u0671": "\u0627", "\u0629": "\u0647", "\u0649": "\u064a"}


def name_key(text):
    """A port of core's NameKey.kt. LogoAssetTest compares the two on the written samples."""
    if not text.isascii():
        text = unicodedata.normalize("NFKC", text)
    return " ".join("".join(map(fold_char, text)).split())


def fold_char(c):
    code = ord(c)
    if code < 128:
        return c.lower() if c.isalnum() else "" if c == "'" else " "
    if 0x600 <= code <= 0x6FF:
        if code == 0x640 or 0x64B <= code <= 0x65F or code == 0x670:
            return ""
        if 0x660 <= code <= 0x669 or 0x6F0 <= code <= 0x6F9:
            return str(unicodedata.digit(c))
        return ARABIC.get(c) or (c if letter_or_digit(c) else " ")
    if c in "\u0130\u0131":
        return "i"
    if code > 0xFFFF:
        return " "
    if unicodedata.name(c, "").startswith(("LATIN ", "CYRILLIC ", "GREEK ")):
        return "".join(lower(d) for d in unicodedata.normalize("NFD", c) if unicodedata.category(d) != "Mn")
    if letter_or_digit(c) or unicodedata.category(c) in ("Mn", "Mc"):
        return lower(c)
    return "" if c in "\u2019\u02bc" else " "


def letter_or_digit(c):
    return unicodedata.category(c) in ("Lu", "Ll", "Lt", "Lm", "Lo", "Nd")


def lower(c):
    low = c.lower()
    return low if len(low) == 1 else c


def fold(name):
    """A port of core's LogoKeys.fold."""
    words = name_key(name.replace("+", " plus ").replace("&", " and ")).split(" ")
    return "".join(NUMBER_WORDS.get(w, w) for w in words)


def key_hash(key):
    h = 0xCBF29CE484222325
    for b in key.encode():
        h = ((h ^ b) * 0x100000001B3) & 0xFFFFFFFFFFFFFFFF
    return h - (1 << 64) if h >> 63 else h


def usable(logo):
    return CLOSED_HOST not in logo["url"] and logo["in_use"] and not logo["feed"] and logo["format"] in RANKS and logo["url"].startswith("http")


def pick_logos(logos):
    best = {}
    for logo in logos:
        if not usable(logo):
            continue
        rank = RANKS[logo["format"]]
        if logo["channel"] not in best or rank < best[logo["channel"]][0]:
            best[logo["channel"]] = (rank, logo["url"])
    return {channel: url for channel, (_, url) in best.items()}


def with_main_feeds(logos, feeds):
    """[logos], where a channel with none of its own gets its main feed's: France 3 is listed only with its feeds'."""
    own = {l["channel"] for l in logos if usable(l)}
    main = {(f["channel"], f["id"]) for f in feeds if f["is_main"]}
    lent = [{**l, "feed": None} for l in logos if l["channel"] not in own and (l["channel"], l["feed"]) in main]
    return logos + lent


def own_fold(name):
    return fold(QUALITY_END.sub("", name))


def iptv_org_entries(channels, logos):
    entries, primary, other = {}, collections.defaultdict(list), collections.defaultdict(list)
    for c in channels:
        main = own_fold(c["name"])
        value = f"{logos.get(c['id'], '')}\t{main}"
        entries["i|" + c["id"].lower()] = value
        primary[(c["country"].lower(), main)].append(value)
        for alt in {own_fold(a) for a in c["alt_names"]} - {main}:
            other[(c["country"].lower(), alt)].append(value)
    for (cc, name) in primary.keys() | other.keys():
        found = primary.get((cc, name)) or other[(cc, name)]
        if name:
            entries[f"n|{cc}|{name}"] = found[0] if len(found) == 1 else "\t?"
    return entries


def brand_entries(channels, logos):
    """A brand whose language versions ("Euronews French") all have one same logo: the bare name gets it in any country."""
    versions = collections.defaultdict(list)
    for c in channels:
        *brand, last = name_key(c["name"]).split() or [""]
        if brand and last in LANGUAGES:
            versions[fold(" ".join(brand))].append({l["url"] for l in logos if l["channel"] == c["id"] and usable(l)})
    entries = {}
    for name, urls in versions.items():
        shared = set.intersection(*urls)
        if name and len(urls) >= 3 and len(shared) == 1:
            entries["b|" + name] = f"{shared.pop()}\t{name}"
    return entries


def world_brand_entries(channels, best):
    """
    A brand one company has in three countries or more (TLC, HBO), or in two when its name begins with such a brand's
    ("Discovery Science"), or in one when the company's names begin with it in three ("beIN"): its name gets the logo most of them share, also where iptv-org lists none. Names that only
    happen to be the same ("TV 7") belong to different companies.
    """
    named = collections.defaultdict(list)
    for c in channels:
        for name in {own_fold(n) for n in [c["name"], *c["alt_names"]]}:
            named[name].append(c)
    begun = collections.defaultdict(set)
    for c in channels:
        words = name_key(c["name"]).split()
        for count in range(1, len(words)):
            for owner in c["owners"]:
                begun[(company(owner), fold(" ".join(words[:count])))].add(c["country"])
    found = {}
    for name, all_of_it in named.items():
        companies = [{company(owner) for owner in c["owners"]} for c in all_of_it if c["owners"]]
        if not name or not companies:
            continue
        top = max(sorted(set().union(*companies)), key=lambda word: sum(word in c for c in companies))
        theirs = [c for c in all_of_it if top in {company(owner) for owner in c["owners"]}]
        # A channel that was renamed has the brand only among its other names: "TNT" of Warner TV.
        with_logo = [c for c in sorted(theirs, key=lambda c: c["id"]) if c["id"] in best]
        by_name = [c for c in with_logo if own_fold(c["name"]) == name]
        logos = collections.Counter(best[c["id"]] for c in by_name or with_logo)
        if logos and len(theirs) >= OF_ONE_COMPANY * len(companies):
            found[name] = (top, len({c["country"] for c in theirs}), logos.most_common(1)[0][0], bool(by_name))
    wide = {(top, name) for name, (top, countries, _, _) in found.items() if countries >= 3}
    parts = lambda name: (name[:n] for n in range(3, len(name)))
    return {
        "b|" + name: f"{url}\t{name}" for name, (top, countries, url, own_name) in found.items()
        if countries >= 3 or countries == 2 and any((top, part) in wide for part in parts(name))
        or own_name and len(name) >= 3 and len(begun[(top, name)]) >= 3
    }


def only_entries(channels):
    """The short names that one channel of the world has: "RTNC", but not "ETV". See LogoIndex."""
    owners = collections.defaultdict(set)
    for c in channels:
        for name in [c["name"], *c["alt_names"]]:
            owners[own_fold(name)].add(c["id"])
    return {"o|" + name: "" for name, ids in owners.items() if 0 < len(name) <= SHORT and len(ids) == 1}


def company(owner):
    """A company's branches differ in the rest of its name: "Paramount Networks EMEAA", "Paramount Global"."""
    return next((word for word in name_key(owner).split() if word != "the"), "")


def feed_entries(channels, feeds, logos, areas, cities, taken):
    """
    iptv-org keeps what a channel sends as its feeds, each with the area it is sent to. From them come the names a
    channel has besides its own: in the other countries it is sent to ("beIN Sports 1" in Turkey), with its feed's name
    ("TF1 +1"), and for an American network its local station ("CBS Hartford", "CBS WFSB", "CBS Hartford WFSB").
    Names a channel has of its own ([taken]) come first; one that means two different logos is left out.
    """
    by_id, best = {c["id"]: c for c in channels}, pick_logos(logos)
    own = {(l["channel"], l["feed"]): l["url"] for l in reversed(logos) if l["feed"] and usable({**l, "feed": None})}
    found = collections.defaultdict(set)
    for feed in feeds:
        channel = by_id.get(feed["channel"])
        url = channel and (own.get((feed["channel"], feed["id"])) or best.get(channel["id"]))
        if not url:
            continue
        countries = {cc for area in feed["broadcast_area"] for cc in areas(area)}
        names = [channel["name"], *channel["alt_names"]]
        plain = PLAIN_FEED.fullmatch(feed["name"])
        ends = [] if plain else [feed["name"], *feed["alt_names"]]
        sign = CALL_SIGN.fullmatch(feed["name"])
        if sign:
            towns = [cities[a[3:]] for a in feed["broadcast_area"] if a[3:] in cities]
            towns += ["New York"] if "New York City" in towns else []
            signs = {feed["name"], sign[1]}
            ends = [*signs, *towns, *(f"{t} {s}" for t in towns for s in signs)]
        for cc in countries:
            for name in names:
                if channel["id"] in best:
                    found[(cc, own_fold(name))].add(best[channel["id"]])
        for cc in countries | {channel["country"].lower()}:
            for end in ends:
                for name in names:
                    found[(cc, own_fold(f"{QUALITY_END.sub('', name)} {end}"))].add(url)
    return {
        f"n|{cc}|{name}": f"{next(iter(urls))}\t{name}" if len(urls) == 1 else "\t?"
        for (cc, name), urls in found.items() if name and f"n|{cc}|{name}" not in taken
    }


def area_reader(regions):
    """The countries of a broadcast area: "c/TR", "s/US-CT", "ct/USHFD" or "r/MENA". Worldwide says nothing."""
    members = {r["code"]: [c.lower() for c in r["countries"]] for r in regions if len(r["countries"]) < 200}

    def read(area):
        kind, code = area.split("/", 1)
        return members.get(code, []) if kind == "r" else [code[:2].lower()]

    return read


def picon_files(tree):
    files = {}
    order = [(v, e) for v in ("light", "default", "white") for e in ("svg", "png")]
    for item in tree:
        match = re.fullmatch(r"build-source/logos/([^/]+)\.(light|default|white)\.(svg|png)", item["path"])
        if match and item.get("size", 0) <= MAX_PICON_BYTES:
            rank = order.index((match[2], match[3]))
            if match[1] not in files or rank < files[match[1]][0]:
                files[match[1]] = (rank, item["path"].rsplit("/", 1)[1])
    return {name: file for name, (_, file) in files.items()}


def picon_entries(channels, files, lines):
    """picons names no country, so a name that several channels of the world share is left out."""
    owners = collections.defaultdict(set)
    for c in channels:
        for name in [c["name"], *c["alt_names"]]:
            owners[own_fold(name)].add((c["id"], c["country"].lower()))
    wanted = collections.defaultdict(set)
    for service, _, logo in (line.strip().partition("=") for line in lines):
        if logo in files:
            wanted[fold(service)].add(logo)
            wanted[fold(logo)].add(logo)
    entries = {}
    for name, found in wanted.items():
        owned = owners.get(name, set())
        if name and len(found) == 1 and len(owned) <= 1:
            entries["p|" + name] = files[next(iter(found))] + "\t" + "".join(cc for _, cc in owned)
    return entries


def place_entries(country_names, regions, languages, countries):
    """
    The countries a word stands for, asked when a name's own country code finds nothing: "c|" a country's name in many
    languages, "l|" a language, "a|" a region's or a three-letter country's code. A name of two countries is left out.
    """
    own_code = lambda code: {"gb": "uk"}.get(code, code)
    named, codes, spoken = collections.defaultdict(set), dict(MORE_REGIONS), collections.defaultdict(set)
    for region in regions:
        if len(region["countries"]) < MANY_COUNTRIES:
            codes[fold(region["code"])] = " ".join(sorted(own_code(c.lower()) for c in region["countries"]))
    for line in country_names:
        code, long_code, *names = line.rstrip("\n").split("\t")
        codes[long_code] = own_code(code)
        for name in map(fold, names):
            # "USA" and "UAE" are codes, not names; three Arabic letters are a whole name.
            if len(name) > (3 if name.isascii() else 2):
                named[name].add(own_code(code))
    language_names = {l["code"]: fold(l["name"]) for l in languages}
    for country in countries:
        for language in country["languages"]:
            if language in language_names:
                spoken[language_names[language]].add(own_code(country["code"].lower()))
    entries = {"c|" + name: next(iter(found)) for name, found in named.items() if len(found) == 1}
    entries.update({"l|" + name: " ".join(sorted(found)) for name, found in spoken.items() if len(found) <= MANY_SPEAK})
    entries.update({"a|" + code: found for code, found in codes.items()})
    return entries


def write_index(entries, path):
    values = sorted(set(entries.values()))
    number = {v: i for i, v in enumerate(values)}
    rows = sorted((key_hash(k), number[v]) for k, v in entries.items())
    if len({h for h, _ in rows}) != len(rows):
        sys.exit("two keys have the same hash")
    blobs = [v.encode() for v in values]
    offsets = [0]
    for b in blobs:
        offsets.append(offsets[-1] + len(b))
    data = struct.pack(">ii", MAGIC, len(rows)) + struct.pack(f">{len(rows)}q", *(h for h, _ in rows))
    data += struct.pack(f">{len(rows)}i", *(n for _, n in rows))
    data += struct.pack(f">i{len(offsets)}i", len(values), *offsets) + b"".join(blobs)
    with open(path, "wb") as out:
        out.write(gzip.compress(data, 9, mtime=0))
    return len(rows), len(values), len(data)


def main():
    channels_json, logos_json, feeds_json, regions_json, cities_json, languages_json, countries_json, country_names, tree_json, names, sha, out_index, out_samples = sys.argv[1:]
    load = lambda p: json.load(open(p, encoding="utf-8"))
    channels = [c for c in load(channels_json) if not c["is_nsfw"] and not c["closed"]]
    feeds = load(feeds_json)
    logos = with_main_feeds(load(logos_json), feeds)
    entries = iptv_org_entries(channels, pick_logos(logos))
    entries.update(world_brand_entries(channels, pick_logos(logos)))
    entries.update(brand_entries(channels, logos))
    named = len(entries)
    towns = {c["code"]: c["name"] for c in load(cities_json)}
    entries.update(feed_entries(channels, feeds, logos, area_reader(load(regions_json)), towns, entries))
    print("keys from feeds", len(entries) - named)
    iptv_keys = len(entries)
    entries.update(picon_entries(channels, picon_files(load(tree_json)["tree"]), open(names, encoding="utf-8")))
    print("iptv-org keys", iptv_keys, "picons keys", len(entries) - iptv_keys)
    places = place_entries(open(country_names, encoding="utf-8"), load(regions_json), load(languages_json), load(countries_json))
    entries.update(places)
    entries.update(only_entries([c for c in load(channels_json) if not c["is_nsfw"]]))
    print("words for countries", len(places))
    entries["sha"] = sha
    print("keys, values, bytes unpacked:", *write_index(entries, out_index))
    raw = sorted({n for c in channels for n in [c["name"], *c["alt_names"]] if "\t" not in n and "\n" not in n})
    plain, foreign = [n for n in raw if n.isascii()], [n for n in raw if not n.isascii()]
    samples = plain[:: max(1, len(plain) // 500)] + foreign[:: max(1, len(foreign) // 1000)]
    with open(out_samples, "w", encoding="utf-8") as out:
        out.writelines(f"{n}\t{fold(n)}\n" for n in samples)


if __name__ == "__main__":
    main()

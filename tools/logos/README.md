# Channel logo index

`tv/app/src/main/assets/channel_logos.bin` says which logo link belongs to which channel name and country. It holds links, no pictures; the app loads each picture itself and keeps it in its picture cache.

Order in the app: the logo of a guide the user switched on, iptv-org, the provider, picons, the channel's name.

iptv-org lists a channel once, with its feeds and the area each one is sent to. The index has the channel's own name in its country, its name in the other countries it is sent to ("beIN Sports 1" in Turkey), and its name with a feed's ("TF1 +1") or with an American station's town and call sign ("CBS Hartford", "CBS Hartford WFSB"). A name that would mean two logos is left out.

**Remove one logo:** add a line to `tv/app/src/main/assets/channel_logos_removed.txt`. Nothing to rebuild.

**Newer links:** in an empty folder outside the repo, with `SHA` a commit of [picons](https://github.com/picons/picons):

```sh
for f in channels logos feeds regions cities languages countries; do curl -O https://iptv-org.github.io/api/$f.json; done
curl -o tree.json "https://api.github.com/repos/picons/picons/git/trees/$SHA?recursive=1"
curl -O "https://raw.githubusercontent.com/picons/picons/$SHA/build-source/utf8snp.index"
R=/path/to/MonoTV
java -Dstdout.encoding=UTF-8 $R/tools/logos/CountryNames.java > countries.tsv
python3 $R/tools/logos/build_index.py channels.json logos.json feeds.json regions.json cities.json languages.json countries.json countries.tsv \
  tree.json utf8snp.index $SHA \
  $R/tv/app/src/main/assets/channel_logos.bin $R/tv/app/src/test/resources/logo_key_samples.tsv
```

Then run `LogoAssetTest` in `tv/`. The script folds names like `LogoKeys.kt` and `NameKey.kt`; the test compares them.

Sources: [iptv-org/database](https://github.com/iptv-org/database) (the list is public domain, the linked pictures have no clear licence) and picons (GPL-3.0). The logos stay their channels' trademarks.

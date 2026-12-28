# Channel logo index

`tv/app/src/main/assets/channel_logos.bin` says which logo link belongs to which channel name and country. It holds links, no pictures; the app loads each picture itself and keeps it in its picture cache.

Order in the app: the logo of a guide the user switched on, iptv-org, the provider, picons, the channel's name.

**Remove one logo:** add a line to `tv/app/src/main/assets/channel_logos_removed.txt`. Nothing to rebuild.

**Newer links:** in an empty folder outside the repo, with `SHA` a commit of [picons](https://github.com/picons/picons):

```sh
curl -O https://iptv-org.github.io/api/channels.json
curl -O https://iptv-org.github.io/api/logos.json
curl -o tree.json "https://api.github.com/repos/picons/picons/git/trees/$SHA?recursive=1"
curl -O "https://raw.githubusercontent.com/picons/picons/$SHA/build-source/utf8snp.index"
R=/path/to/MonoTV
python3 $R/tools/logos/build_index.py channels.json logos.json tree.json utf8snp.index $SHA \
  $R/tv/app/src/main/assets/channel_logos.bin $R/tv/app/src/test/resources/logo_key_samples.tsv
```

Then run `LogoAssetTest` in `tv/`. The script folds names like `LogoKeys.kt` and `NameKey.kt`; the test compares them.

Sources: [iptv-org/database](https://github.com/iptv-org/database) (the list is public domain, the linked pictures have no clear licence) and picons (GPL-3.0). The logos stay their channels' trademarks.

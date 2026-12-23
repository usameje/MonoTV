# Movies and Series on TV: speed

Measured on 2026-12-22 on the Fire TV (AFTANNA0), app in Arabic, debug build with `-Powntv.devTools=true`. Before: `e270cfa` plus timing lines. After: `2527811`.

## How it is measured

`tools/timing/vod_timing.py`, with the keys, checks and stops of `live_timing.py` (`docs/live-rewrite-plan.md`, section 10). `open` times the first opening after an app start, `run` the nine or ten steps of one page, `report --against` puts two folders side by side. With `--restart` the script ends and starts the app itself, so every run is equally cold; only when the owner allowed it. Three runs each; Series before the change has two. The app writes `vod_*` and `image_decode` lines (`VodPerf`): ids, counts and times, never a name.

## Causes that were proven

| Cause | Proof | Fix |
| :-- | :-- | :-- |
| The hub worked out the hero text of every loaded title (up to 308) again at each picture, detail or row that arrived | 0.16-0.33 s each time on the main thread, 24-27 times while Down was held: 3.9 s (Movies) and 5.0 s (Series) in about 22 s | Only for the 7 slides and the focused card |
| A focus step in the grid redrew nearly every card | 27-32 cards a step in Movies, 21-54 in Series | One slot for all cards; the focused title is read by the hero alone |
| The page built the whole settings view model to read a few switches | a third of the sampled first opening | `MonoBrowseSettings` |
| A poster behind the hero was enlarged to 1920 x 2880 while decoding | up to 1.8 s; median grid step 288-881 ms while one was decoded, 212-233 ms otherwise | It keeps its own size, the GPU stretches it |

## Before and after

Median of the runs (worst run).

| Step | Number | Movies before | Movies after | Series before | Series after |
| :-- | :-- | --: | --: | --: | --: |
| First opening | page asked to first frame, ms | 1,987 (2,034) | 1,493 (1,997) | 2,550 (2,805) | 1,489 (2,086) |
| | p99, ms | 2,500 (2,550) | 1,900 (2,200) | 2,100 (2,650) | 2,000 (2,200) |
| Hub, hold Down then Up | frames | 95 (82) | 134 (111) | 81 (72) | 117 (116) |
| | p50, ms | 300 (350) | 150 (200) | 375 (400) | 200 (200) |
| | p99, ms | 1,150 (1,750) | 600 (700) | 2,425 (3,550) | 650 (700) |
| Hub, single presses | p99, ms | 250 (250) | 81 (85) | 75 (85) | 81 (81) |
| Hub, along one row | p99, ms | 300 (300) | 300 (300) | 300 (300) | 300 (300) |
| Hub, Details and Back | page rebuilt to card in focus, ms | 1,469 (1,573) | 888 (909) | 1,610 (1,667) | 968 (979) |
| Grid, single presses | key to focus, ms | 139 (147) | 65 (67) | 217 (306) | 82 (93) |
| | cards redrawn a step | 32 (32) | 11 (11) | 54 (56) | 10 (11) |
| | p99, ms | 850 (900) | 300 (300) | 325 (350) | 300 (350) |
| Grid, hold Down then Up | frames | 184 (169) | 273 (240) | 166 (158) | 157 (141) |
| | p50, ms | 150 (150) | 121 (150) | 150 (150) | 150 (150) |
| | p99, ms | 1,000 (1,050) | 300 (400) | 600 (650) | 600 (650) |
| Grid, Details and Back | page rebuilt to card in focus, ms | 636 (694) | 647 (652) | 745 (763) | 697 (725) |
| Open All | first titles, ms | 2,183 (2,233) | 2,094 (2,111) | 658 (669) | 662 (690) |

**Not better:** the share of slow frames (still 60-98% in nearly every step), moving along one row of the hub, holding a key in the Series grid, Back from Details in the grid, and opening All. The first opening is shorter, but still freezes for up to about 2 seconds.

## Two numbers that look slower

**Opening one category in Movies, 308 to 513 ms: not a slowdown.** The line does not mean the same in both builds. Before, the category opened where the last list had been left (place 498 to 610). The line came as soon as the list had its length, while that place was still empty. Now it opens at its first title, and the line comes after the first posters. What the user sees got faster:

| Movies, from the choice (three runs) | Before | After |
| :-- | --: | --: |
| First poster starts to decode | 1,524 / 1,542 / 1,753 ms | 317 / 269 / 292 ms |
| Eight posters ready | 1,824 / 1,964 / 2,192 ms | 487 / 422 / 493 ms |

Posters already in memory write no line. In Series, whose category has only 27 titles, both numbers are about the same as before.

**Open point: key to focus along a Series hub row, 109 to 169 ms.** The logs cannot tell whether this is real.

- *Against a real slowdown:* the runs overlap (before 82 and 135 ms, after 116, 169 and 170), with only two runs before. Movies uses the same code and went the other way (151 to 119 ms). Cards redrawn per step (3), p50, p99 and the slowest step (323 before, 355 ms after) are nearly the same.
- *Why the median is weak here:* in every run, before and after, the time climbs from about 60 to about 300 ms over four or five presses and then drops back, although the presses are an even 0.67 s apart. The median mostly depends on where in that climb the 15 presses fall.
- *To find out:* what makes the time climb. That is in both builds, so it is worth more than the difference. Next time: more presses, and the focus time taken without the two frames after it.

## "All" is slow because of the rating sort (for the filter and sort rewrite)

Not changed: it needs work on the database.

- **Numbers:** All movies (69,164 titles, sorted by rating) shows its first titles after 2.1 s; the read is 1.8 s of that. Every further page takes about 0.9 s (39 reads, slowest 1.8 s). All series (18,144 titles; the sort was not checked): 0.66 s, further pages 0.34 s.
- **Cause:** `rankedMoviesSql` (`RankedPaging.kt`) orders by a calculated value, the vote floor: "has enough votes, yes or no". For each title it looks up the votes in up to four other tables. No index can serve such an order, so SQLite sorts the whole list again for every page. The query plan on 69,000 invented titles shows `USE TEMP B-TREE FOR ORDER BY`; page times grow with the depth.
- **Idea for the rewrite:** store the result of the vote floor with the title, when its rating is written, and index it with the rating and the name. Then a page can be read straight from the index. The sorts by playlist order (index `sourceId, sortOrder, name`) already work that way.
- By date added across several playlists also sorts the whole list; by name mostly uses its index.

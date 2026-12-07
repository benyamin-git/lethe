# Performance

Lethe targets a 10,000-track / 1,000-album library on a mid-range 2022
phone: warm library open under a second, first search results under 200 ms,
and a list that scrolls without jank. This page records how the targets are
checked and what the reference library measures.

## Reference library

`app/src/debug/java/dev/benyamin/lethe/dev/SeedDatabase.kt` generates a
deterministic library: 10,000 tracks, 1,000 albums, 96 artists and 5,000 play
events. Titles, paths, artwork hashes and play timestamps are derived from
the row index, so every run seeds the same data. It is debug-only code.

## Configuration

- Paging: page size 50, initial load 100, prefetch distance 20, placeholders
  disabled (`LibraryRepository`).
- Artwork: Coil disk cache 256 MiB, memory cache 25% of app memory
  (`ImageModule`). There is no network image loader.
- The songs list is paged into a `LazyColumn`; the full library is never
  composed at once.

## Automated checks

`app/src/androidTest/java/dev/benyamin/lethe/perf/LibraryPerfTest.kt` seeds an
in-memory library and checks:

- First page visible in under 1 s after the library content is set.
- A cold prefix search (`glass`) and warm searches under 200 ms each.
- Ten paging loads (500 rows) each under 200 ms.
- Scrolling to 500 rows in the songs list succeeds.

The paging test calls the real `PagingSource` with the app's 50-row page size,
so it measures the query and Room overhead without test composition time.

Run it on one device:

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w \
  -e class dev.benyamin.lethe.perf.LibraryPerfTest \
  dev.benyamin.lethe.test/dev.benyamin.lethe.HiltTestRunner
```

Add `-e seedPersistent true` to also copy the reference library into the
app's real database. That is only for manual launch and scroll measurements;
run `adb shell pm clear dev.benyamin.lethe` afterwards.

## Results

Reference devices: `kumiho-api36` (phone, 1080×2400) and `kumiho-tv-api36`
(TV, 1920×1080), debug builds on the Android 16 emulator. Timings vary by
run; the ranges below are from repeated runs.

| Check | Phone | TV |
|---|---|---|
| First page visible | 483 ms (425–566) | 771 ms |
| Cold prefix search | 29 ms (14–48) | 69 ms |
| Warm prefix search | 12 ms (8–13) | 27 ms |
| 10 pages / 500 rows | 236 ms total, 91 ms worst page | 442 ms total, 131 ms worst page |
| Scroll to 500 rows (test harness) | 4.0 s | 7.9 s |

Warm launch with the 10,000-track library on the phone, measured with
`adb shell am start -W -n dev.benyamin.lethe/.MainActivity`: **828 ms** (cold
start 1,555 ms). The warm target is under one second.

## Query plans

Plans below are from `EXPLAIN QUERY PLAN` against schema version 4 with
10,000 tracks and 5,000 play events (SQLite 3.45.1; Android's SQLite is
newer, and the same queries are exercised by the on-device test).

```text
songs search
  SCAN tracks_fts VIRTUAL TABLE INDEX 7:
  SEARCH t USING INTEGER PRIMARY KEY (rowid=?)
  USE TEMP B-TREE FOR ORDER BY

stats
  SCAN play_events USING INDEX index_play_events_playedAtUtc

artist detail
  SEARCH t USING INDEX index_tracks_artist (artist=?)
  USE TEMP B-TREE FOR ORDER BY

artist summaries
  SCAN tracks USING INDEX index_tracks_artist
  USE TEMP B-TREE FOR count(DISTINCT)
  USE TEMP B-TREE FOR ORDER BY

album summaries
  SCAN tracks
  USE TEMP B-TREE FOR GROUP BY
  USE TEMP B-TREE FOR ORDER BY

songs paging (any sort)
  SCAN t
  CORRELATED SCALAR SUBQUERY ... exclusions (trackId=?)   [index]
  USE TEMP B-TREE FOR ORDER BY
```

Search uses the FTS4 index. Play history is read in `playedAtUtc` order from
its index. Detail and summary queries use the artist index where the filter
allows it; album summaries and the songs pager aggregate or sort the 10,000
rows.

The songs pager serves five sort orders (title, artist, album, date added,
duration) from one statement, so SQLite sorts the filtered rows instead of
walking an index. Measured worst page is 91 ms on the phone and 131 ms on the
TV, well inside the one-second open target, so no schema change was made. A
sort-indexed version would need case-insensitive expression indexes (the
current ordering is `COLLATE NOCASE`) and duplicated SQL per sort order.

## Frame pacing

Frame-level jank is not asserted by the instrumented test: Compose's test
clock batches a whole animation into one frame, so `FrameMetrics` reports the
test harness rather than the UI. The reference emulator also renders with
SwiftShader (software GL), where `dumpsys gfxinfo` reports 100% janky frames
with a 89–109 ms median even on static Settings rows. Those numbers describe
the software renderer, not the app. Release-build frame timing on real
hardware should be measured before a release if the jank target needs a hard
gate.

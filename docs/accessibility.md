# Accessibility

Lethe targets the practical accessibility floor: it works with TalkBack, large
text, and reduced motion, and it never depends on color alone. Accessibility is
part of the definition of done for every screen, not a separate mode.

## What is covered

- **Labels.** Every icon-only button has a `contentDescription` from
  `strings.xml`. Rows read their title, subtitle and state as one item, and the
  mini player and now-playing screen name the current track.
- **Touch targets.** Interactive controls are at least 48×48 dp. Small visual
  elements (queue drag handles, banner dismiss buttons, transport icons) get a
  larger hit area without changing the drawn size.
- **Headings.** Section titles on Library, Search, Stats, Settings, Now Playing,
  Queue, the tag editor, Year in Review, onboarding and the detail screens carry
  `semantics { heading() }`, so TalkBack can jump between sections.
- **Selected state.** Selection is conveyed by a check icon, a border, a
  checkbox/radio role and the selected semantics — never by color alone.
- **Dynamic type.** Up to 200% font scale, critical labels stay readable. Long
  titles ellipsize instead of overlapping neighbours, settings rows stack their
  trailing value below the text, and dense screens scroll rather than clip.
- **Reduced motion.** When the system animation scale is off,
  `LetheNavHost` uses `EnterTransition.None`/`ExitTransition.None` for screen
  changes. Compose animations (pager snaps, drag reorder spring-back) follow the
  system duration scale and become instant.
- **No analytics.** There is no analytics, crash-reporting or accessibility
  telemetry SDK, and no listening data leaves the device except through the
  user's own optional sync server.

## Automated checks

`app/src/androidTest/java/dev/benyamin/lethe/a11y/AccessibilityTest.kt` runs
Android Accessibility Test Framework checks directly against Compose semantics
using `compose.enableAccessibilityChecks()` and
`compose.onRoot().tryPerformAccessibilityChecks()`
(`androidx.compose.ui:ui-test-junit4-accessibility`, ATF 4.1.1).

It covers the ten approved states — Library Home, Songs in multi-select, a
playlist detail, Now Playing, Queue, the tag editor, the bulk-edit sheet, the
stats dashboard, Year in Review and sync setup — plus Settings, Search, the
conflict inbox and the Download page (empty, error, expanded preview/options and
active/failed/recent states). The test fails on any ATF error, including
touch-target and label violations.

Run the whole connected suite:

```sh
./gradlew :app:connectedDebugAndroidTest
```

Run only the accessibility class on one device:

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb -s <serial> install -r app/build/outputs/apk/debug/app-debug.apk
adb -s <serial> install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s <serial> shell am instrument -w \
  -e class dev.benyamin.lethe.a11y.AccessibilityTest \
  dev.benyamin.lethe.test/dev.benyamin.lethe.HiltTestRunner
```

The suite is run on a phone and a TV emulator before a release. `emulator-5554`
is the phone (`kumiho-api36`); `emulator-5556` is the TV (`kumiho-tv-api36`).

## Manual TalkBack pass

Performed with TalkBack on the phone emulator at the default font scale. Focus
was moved with the keyboard (the same accessibility-focus path TalkBack uses)
and each screen was checked for a sensible order and complete announcements.
**Re-verification pending:** the pinned full-bleed chrome and scrolling changes
of 2026-12-16 affect Library, detail/secondary pages, Now Playing, Queue, Search,
Settings, Year Review, the tag editor and sync setup; the whole manual TalkBack
pass below needs re-running on the phone emulator before release:

- **Library.** Header, tabs, sort/filter, song rows, mini player, then bottom
  navigation. Song rows announce title, artist, album and duration; the overflow
  button announces the track it belongs to.
- **Now Playing.** Header, title, Tags, favourite heart, seek bar, transport
  controls with Repeat, then playback mode. Transport buttons announce their
  action; the shuffle mode announces its state and Repeat announces off/all/one.
- **Queue.** Header and overflow menu, the queue rows (with reorder and remove
  actions), then Clear queue. The selected row is announced as current; the
  current track also appears in the standard mini player above the bottom nav.
- **Tag editor.** Back and Change first, then the fields in visual order. Field
  labels stay associated with their inputs, and the year/track/disc row reads
  each label before its value.
- **Sync setup.** Back, status card, the server/token/device rows and their
  Rename/Add actions, the URL list, then Connect server and Test connection.
  Token values are never announced; only the masked state is.

## Dynamic type

Screenshots at 200% font scale were checked in Light, Dark and OLED for Library
Home, Songs, Now Playing, Queue, the tag editor, Settings and Sync setup. Results:

- Settings and sync rows stack their trailing value or action under the label at
  large font scales (≥ 150%), so descriptions keep the full width and never
  interleave with a value.
- Now Playing fits without scrolling at the default font scale: artwork absorbs
  the leftover height down to a 96 dp floor, with 16 dp gaps; below that floor
  (very large font scales or short viewports) the body scrolls so the transport
  controls stay reachable below the artwork instead of being clipped.
- Bottom navigation labels may wrap to two lines. Both lines stay visible and
  TalkBack still reads the full destination name; short labels are not truncated
  with an ellipsis.
- Long album, track and artist names ellipsize in rows and cards; the full value
  remains available to TalkBack and on the detail screens.

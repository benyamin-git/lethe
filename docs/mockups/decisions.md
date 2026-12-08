# Lethe mockups — decisions

**Approved:** 2026-12-05
**Coverage:** Android phone 411×891; Light, Dark and OLED; English-only copy; one cohesive direction.
**Direction:** Quiet Current — house tokens and JetBrains Mono, compact density, hairline grouped panels, single blue accent, artwork-first playback. Selected controls (segmented options, active library tab, active bottom-nav destination) use a solid accent fill with on-accent content; checkboxes and switches use the same filled treatment.
**Screens:**
- Library Home (balanced)
- Songs tab with multi-select active
- Playlist detail
- Now Playing
- Queue
- Tag editor (single track)
- Bulk edit sheet over selection
- Stats dashboard
- Year in Review
- Sync setup

**Shots:** `docs/mockups/shots/` — 10 states × 3 themes (30 PNGs):
`01-home-{light,dark,oled}.png`, `02-songs-{light,dark,oled}.png`,
`03-playlist-{light,dark,oled}.png`, `04-now-playing-{light,dark,oled}.png`,
`05-queue-{light,dark,oled}.png`, `06-tag-editor-{light,dark,oled}.png`,
`07-bulk-edit-{light,dark,oled}.png`, `08-stats-{light,dark,oled}.png`,
`09-year-review-{light,dark,oled}.png`, `10-sync-{light,dark,oled}.png`.

**Departures:** Active selection controls use a solid primary fill instead of the house selected state (rung 2 plus `primary-line`), per review. Now Playing artwork fills the content width and the secondary actions are pinned to the bottom. No other departures; no production code or implementation decisions are captured here.

**Post-approval revision (2026-12-05):** Full file sync was added to v1 after the mockup approval. The Sync screen copy and Last sync rows were updated to state that audio files sync through the server and every device keeps the full library locally; a Sync conflicts row was added. Screenshots for `10-sync-*` were regenerated. The layout and design direction are unchanged.

**Final reference set (2026-12-08):** The 30 state screenshots are copied to
`docs/screenshots/` as the final Light/Dark/OLED reference for the release. The
design source and regeneration script remain in this directory.

**Icon (2026-12-06):** Old Persian la sign `𐎾` (U+103BE) from Noto Sans Old Persian, in the Quill-family monochrome treatment: white glyph on a near-black tile (`#0a0a0b`), adaptive monochrome layer, and a blue in-app mark (`#7daeec` tile with `#00284a` glyph). Splash centers the glyph on the themed background with no tile. Sheet: `docs/mockups/icon.html`; shot: `shots/lethe-icon-sheet.png`.

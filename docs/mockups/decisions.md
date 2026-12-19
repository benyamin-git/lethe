# Lethe mockups — decisions

**Approved:** 2026-12-16
**Style direction:** Full — Light / Dark / OLED, six accents with blue default, App/System font, one Settings appearance area
**Coverage:** Android phone 411×891; English chrome with a Persian font specimen; Light, Dark and OLED; glass on and off; App and System font; blue default and teal accent sample
**Visual direction:** Quiet Current — house pure-grey neutral tokens, JetBrains Mono + Vazirmatn (App) or the system UI font (System), compact density, hairline grouped panels, single blue accent by default, artwork-first playback.
**Glass:** approved 2026-12-16, pool updated 2026-12-19 — app-wide quiet-field backdrop (one centered pool tinted from the active accent's theme primary at fixed per-theme alphas, default blue; a circular vignette and a static grain tile); floating shared `glass-chrome` stacks for the top bar + section tabs and the bottom mini player + navigation/action bars (one lift, divider only between stacked bars, no border on the last bar in glass-on); panel tier blur on page cards, summary panels, the Now Playing dock, sheets, dialogs and the sync summary; sub tier fill without blur on grouped panels, lists, stats cards and fields; controls use glass tint/field/track; switches, theme previews, chart marks and accent primary/selected states stay solid. Glass effects toggle lives in Settings appearance, default on; glass off restores the opaque rungs and per-bar hairlines.
**Screens:**
- Settings appearance — themes state (info line, `THEMES` eyebrow, three solid live theme-preview cards)
- Settings appearance — accent/font/glass state (six 3-circle accent swatches, App/System font specimen cards, Glass effects row) and the start of the next Settings section
- Library Home
- Songs selection
- Playlist detail
- Now Playing
- Queue
- Tag editor
- Bulk edit sheet
- Delete confirmation dialog
- Stats
- Year in Review
- Sync setup
**Shots:** `docs/mockups/shots/` — 46 PNGs: the 13 base states × 3 themes, plus `14-home-glass-off-{light,dark,oled}.png`, `15-now-playing-system-{light,dark,oled}.png` and `16-home-teal-dark.png`.
**Departures:** Ban 2 (glass surfaces) — approved as the opt-in app-wide glass mode; theme, accent and font selection cards use the documented `primary-surface` + `primary-line` + check treatment; Now Playing uses the same quiet-field backdrop as every other screen (the old artwork backdrop is removed); appearance controls live inline in Settings rather than a separate page; glass-on captures hold the scroll viewport slightly under the floating chrome so the frost is visible.

**Addendum (2026-12-16):** The chrome/navigation batch supersedes the corresponding parts of the shots above: the top bar now floats full-bleed behind the status bar on every shell screen with whole-page content scrolling beneath it (detail pages use lazy panel rows); Now Playing is the centre bottom-bar page with a standard "Now Playing" header, a fit-to-height layout (96 dp artwork floor plus scroll fallback), Repeat inside the timeline/controls dock and Tags before the favourite heart; Queue drops its custom now-playing card and shows the standard mini player above the bottom nav; Settings cards use a uniform 16 dp gap. Reference screenshots were not regenerated.

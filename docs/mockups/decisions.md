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

## Download page mockups — addendum

**Approved:** 2026-12-20
**Style direction:** Full — house Quiet Current / glass system, Dark theme only for this pass
**Coverage:** Android phone 411×891; Dark only; glass on; one direction
**Visual direction:** Quiet Current — pure-grey Dark tokens, quiet-field glass backdrop, floating glass chrome, ordinary glass-panel playlist preview, single accent feature panel for the active-download and downloaded-summary states, solid primary fills for selected controls and the Download action, compact density.
**Screens:**
- Download — empty/default: YouTube link field (focused), collapsed Options summary, empty Recent
- Download — fetching playlist: link filled with Fetching button and loading skeleton panel
- Download — selectable playlist preview: cover/title, Select all, checkbox rows with "In library" chip, expanded Download options (format segmented control + Embed tags & cover art switch), Show all 12 tracks, Download 11 tracks button inside the panel
- Download — active downloads: Active accent panel with overall progress and per-track downloading/queued rows with cancel actions, Recent list below
- Download — completed: Downloaded accent summary and Recent list with Clear
- Download — error: invalid/private link message, retained URL and Try again
- Library Home — the new download icon beside Search in the top bar, with the current five-destination bottom navigation and mini player
**Shots:** `docs/mockups/shots/downloads/` — 7 PNGs: `01-download-empty-dark.png`, `02-download-fetching-dark.png`, `03-download-preview-dark.png`, `04-download-progress-dark.png`, `05-download-completed-dark.png`, `06-download-error-dark.png`, `07-library-entry-dark.png`. Source: `docs/mockups/downloads.html`; capture: `node docs/mockups/downloads-shot.mjs`.
**Departures:** Dark-only and glass-on-only coverage per user choice (Light, OLED, tablet and glass-off were offered and declined); new Library top-bar download icon as the page entry point; the preview panel stays an ordinary glass panel rather than the accent feature panel because it carries the filled primary Download button, while the single accent feature panel is used on the Active downloads and Downloaded summary states.

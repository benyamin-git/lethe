# Screenshots

The final Quiet Current reference screens for the ten v1 states, in Light, Dark
and OLED. They are generated from the approved design source in
[`../mockups/mockups.html`](../mockups/mockups.html) and are the visual
reference the implementation is checked against.

| State | Light | Dark | OLED |
| --- | --- | --- | --- |
| Library Home | [01-home-light.png](01-home-light.png) | [01-home-dark.png](01-home-dark.png) | [01-home-oled.png](01-home-oled.png) |
| Songs | [02-songs-light.png](02-songs-light.png) | [02-songs-dark.png](02-songs-dark.png) | [02-songs-oled.png](02-songs-oled.png) |
| Playlist | [03-playlist-light.png](03-playlist-light.png) | [03-playlist-dark.png](03-playlist-dark.png) | [03-playlist-oled.png](03-playlist-oled.png) |
| Now Playing | [04-now-playing-light.png](04-now-playing-light.png) | [04-now-playing-dark.png](04-now-playing-dark.png) | [04-now-playing-oled.png](04-now-playing-oled.png) |
| Queue | [05-queue-light.png](05-queue-light.png) | [05-queue-dark.png](05-queue-dark.png) | [05-queue-oled.png](05-queue-oled.png) |
| Tag editor | [06-tag-editor-light.png](06-tag-editor-light.png) | [06-tag-editor-dark.png](06-tag-editor-dark.png) | [06-tag-editor-oled.png](06-tag-editor-oled.png) |
| Bulk edit | [07-bulk-edit-light.png](07-bulk-edit-light.png) | [07-bulk-edit-dark.png](07-bulk-edit-dark.png) | [07-bulk-edit-oled.png](07-bulk-edit-oled.png) |
| Stats | [08-stats-light.png](08-stats-light.png) | [08-stats-dark.png](08-stats-dark.png) | [08-stats-oled.png](08-stats-oled.png) |
| Year in Review | [09-year-review-light.png](09-year-review-light.png) | [09-year-review-dark.png](09-year-review-dark.png) | [09-year-review-oled.png](09-year-review-oled.png) |
| Sync setup | [10-sync-light.png](10-sync-light.png) | [10-sync-dark.png](10-sync-dark.png) | [10-sync-oled.png](10-sync-oled.png) |

Regenerate the mockup renders with `node docs/mockups/shot.mjs`; the script
writes to `docs/mockups/shots/`. Copy the updated state files here when a
release changes the reference screens. Device screenshots captured during
verification are compared against these files and are not committed.

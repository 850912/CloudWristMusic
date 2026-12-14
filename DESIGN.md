# Cloud Wrist Music — Material 3 playback surface

## Navigation

The launch destination is the player. A three-page horizontal pager starts on the player page: one swipe right opens the local/NetEase library hub, one swipe left opens lyrics. The player has no corner buttons. The library hub owns local/NetEase switching, search and settings actions in its top row. Remote playback still uses the authorized NetEase media session.

## Player interaction

The current player follows Google's Wear media five-button pattern: previous,
play/pause, next, volume and overflow. Shuffle and detailed progress live in the
overflow page. Song artwork is a small leading thumbnail beside the title;
artist text has its own line. Metadata and control bands use round-screen
percentage insets, with a compact breakpoint below 210dp. All secondary controls
retain at least 48dp touch targets.

The combined play/progress control morphs between a circle and a soft eight-lobe
shape using AndroidX Graphics Shapes. Its progress contour follows the same
morph. Previous/next use the secondary color role; auxiliary controls use the
tertiary container. State, press, route and cover transitions honor custom motion
settings and power saving. Rotary first opens the selected control page, then
further input adjusts that page. Back preserves local/cloud origin and returns
from detailed progress to overflow when that was the entry point.

## Color and background

The current cover is quantized with Google's Celebi/Score utilities. Material
Color Utilities SchemeTonalSpot generates primary, secondary, tertiary and
neutral roles; these map to Wear's black-based ColorScheme across the app.
Without artwork the official Wear dynamicColorScheme supplies system colors
when available, otherwise SchemeMonochrome provides a neutral fallback. The
implementation follows the media color guidance; it does not claim to reproduce
the private System UI seed selection exactly. Existing configurable background
and reduced-power policies are retained.

## Lyrics and library

Lyrics retain current-line centering, manual scroll, click-to-seek, offline persistence, online fallback, and persisted blur radius/strength. The library hub filters title and artist locally, shows a cloud/local toggle, search field and settings button, and keeps 48dp targets.

## Option consistency

NetEase library mode displays the official MediaSession playback queue, including
queue IDs, media IDs, performer, artwork and active queue selection. Search is
local to that published queue. Selection uses skipToQueueItem or playFromMediaId
only when the official session advertises the corresponding action. Unsupported
queues remain visible but cannot be selected. Account playlists are not claimed
to be available through this interface.

Remote artwork supports ART, ALBUM_ART, DISPLAY_ICON, notification large icons
and their URI equivalents. URI loading runs on IO with bounded download/decoding;
an identity and session-token guard excludes stale results. Hardware bitmaps are
copied to readable pixels on Default before cover palette extraction. Remote
library selection and remote settings retain the cover-derived theme.

Settings menus, selected choices, switches, song rows and adjustment surfaces
share a 28dp resting corner. Interactive option rows morph to 22dp on press,
with the same restrained scale response. Option content uses 14dp horizontal
and 12dp vertical padding, 13sp labels and 10sp supporting text. Song rows keep
the larger artwork and metadata reserves required for scanning a library.
Neutral and selected fills use the same cover-derived surface and accent roles.
Numeric values have a fixed 36dp slot with two-line wrapping for compact screens.
The source selector in the library uses the same corner and fill roles.
Icon controls and the combined play/progress control use native media shapes.

Downloaded song information lives in app-private atomic storage. Embedded song
artwork takes priority; downloaded artwork fills missing covers. Automatic
fetching is opt-in. Bulk scans support skipping saved matches and cancellation;
deleting downloaded information preserves audio and excludes automatic refetch.

## References

Interaction references checked online: Android Wear OS Samples and WearJelly (Nanakusa-Nazuna7/WearJelly). GPL source from WearJelly is not copied; only public interaction ideas are used. Full-screen artwork blur was removed after performance review on Galaxy Watch7.

Playback refresh references checked live on 2026-10-05:
- https://developer.android.com/design/ui/wear/guides/patterns/media
- https://developer.android.com/design/ui/wear/guides/patterns/media/color
- https://developer.android.com/design/ui/wear/guides/styles/color
- https://developer.android.com/design/ui/wear/guides/components/buttons
- https://developer.android.com/design/ui/wear/guides/get-started/design-language
- https://developer.android.com/training/wearables/versions/6/features
- https://android-developers.googleblog.com/2025/08/introducing-material-3-expressive-for-wear-os.html
- https://github.com/material-foundation/material-color-utilities
- https://github.com/android/wear-os-samples

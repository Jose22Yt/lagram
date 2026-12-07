# Native Lagram bubbles

Source reference: [TelegramMessenger/Telegram-iOS, 4334a025cfdfcbf10ed5d98d5f07914797e7c19f](https://github.com/TelegramMessenger/Telegram-iOS/tree/4334a025cfdfcbf10ed5d98d5f07914797e7c19f).
This is the official iPhone client source inspected for this port; “iOS 27” is the requested visual reference, not a separately verified upstream tag.

## Upstream contracts

- `submodules/TelegramUIPreferences/Sources/PresentationThemeSettings.swift`: default main/auxiliary radii 16/8, merged corners enabled.
- `submodules/TelegramPresentationData/Sources/ComponentsThemes.swift`: regular message font size 17.
- `submodules/TelegramUI/Components/Chat/ChatMessageItemCommon/Sources/ChatMessageItemCommon.swift`: default compact layout, text sides 11, text top/bottom 6 ± one screen pixel, body minimum 40×35, tail column 6, width fill `width - 36` up to 500 and `floor(width * .85)` above it; merged spacing zero, separate run spacing 2 + one screen pixel; inner media corners 15/7.
- `submodules/TelegramPresentationData/Sources/ChatMessageBubbleImages.swift`: 33-point body seed; quadratic lower tail from ellipse `(24,16,27,17)` and subtraction of ellipse `(33,14,23,21)`; incoming mirrors outgoing. The neighbor cases set near corners and suppress the tail within a run.
- `submodules/TelegramUI/Components/Chat/ChatMessageTextBubbleContentNode/Sources/ChatMessageTextBubbleContentNode.swift`: line spacing factor .12.

- `submodules/TelegramUI/Components/Chat/ChatMessageItemCommon/Sources/ChatMessageMergeFingerprint.swift`: strict `< 10 minutes` merge interval; both imported messages use their original forward timestamps.

## Android integration

`LagramBubbleMetrics` is the immutable layout contract. Logical points map to density-independent Android units. Physical display DPI is never overwritten. Android's system font scale remains supported; old per-app `fons_size`, `bubbleRadius`, `roundingPreset` and `showBubbleTails` values do not override the native contract. Shape preferences are no longer imported/exported and the customization screen and upstream sliders are removed.

`LagramBubbleGeometry` ports the tail composition to reusable Android paths, including all four vertical neighbor cases and media/button rows. Shared draw-path caches include geometry and direction so selection and run changes do not reuse the wrong outline. Paths are rebuilt on geometry changes, not for every progress/frame update.

`ChatMessageCell` keeps native Android text selection, timestamp placement, replies, reactions, albums, voice/audio controls and Lagram's existing media behavior. Its text-body width adapter includes Android's 3-unit cell inset and 4 units of drawable padding; these are not new iPhone measurements. Existing Glass rendering/theme colors remain supported. The independent compact/bubble-free mode remains a distinct existing presentation.

The regular body size is 17 at system scale 1; font rasterization and emoji stay with Android. This port does not bundle Apple's system font or claim pixel identity with a specific iPhone. Pixel-level comparison with the requested iPhone build and testing of long messages, RTL, replies, reactions and albums on a device are still required before declaring visual parity.

## Integration regression checks

Clipping and vector drawing share the same complete cached outline. Scroll/shader offsets do not invalidate its geometry; bounds, grouping, keyboard rows, radii, explicit invalidation and density do. Bitmap/shadow caches also invalidate on density changes even when rounded radii stay identical. Shared cache references are released in `finally`, including the original crossfade drawable if a draw swaps it before failing.

`LagramBubbleCacheTest` exercises these lifecycle and reuse rules on Android paths. In the controlled 100-frame clipping/vector-drawing case, the previous code rebuilt the outline 200 times; the corrected code rebuilds it once. This is a geometry-rebuild count, not a device frame-rate measurement.

Plain text layout now invalidates on every available-width change, including the native width policy's 500-unit boundary. Standalone emoji retain their existing tolerance. Isolated tests of the production invalidation block check that boundary as well as font, density and compact-mode changes.

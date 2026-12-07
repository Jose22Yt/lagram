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

`LagramBubbleMetrics` supplies Lagram's compact defaults. The current user-selected baseline is text 15 on phones/foldables and 17 on ordinary tablets, body minimum height 32, line spacing factor .06, and width fill `width - 76` up to 500 units / `floor(width * .78)` above it. These are Lagram adaptations; the upstream values above remain source provenance, not the active text defaults.

Compatibility requirement: preserve the original Telegram settings, including text size and bubble radius, their persistence, reset behavior, search entries and deep links. `fons_size` and `bubbleRadius` remain authoritative. Phone/tablet/fold reset defaults share one policy. Radius zero remains valid and grouped corners cannot exceed the chosen radius. The old independent `roundingPreset` value remains retired to avoid overriding the original radius control. Lagram Glass finishes and the `showBubbleTails` preference are restored alongside the original controls. Physical display DPI is never overwritten.

`LagramBubbleGeometry` ports the tail composition to reusable Android paths, including all four vertical neighbor cases and media/button rows. Shared draw-path caches include geometry and direction so selection and run changes do not reuse the wrong outline. Paths are rebuilt on geometry changes, not for every progress/frame update.

`ChatMessageCell` keeps native Android text selection, timestamp placement, replies, reactions, albums, voice/audio controls and Lagram's existing media behavior. Its compact text-body width adapter retains the user-selected 31-unit cell padding and the original aligned text, author and reaction offsets; these are Android integration values, not new iPhone measurements. Existing Glass rendering/theme colors remain supported. The independent compact/bubble-free mode remains a distinct existing presentation.

The text-size setting controls the body font; font rasterization and emoji stay with Android. This port does not bundle Apple's system font or claim pixel identity with a specific iPhone. Pixel-level comparison with the requested iPhone build and testing of long messages, RTL, replies, reactions and albums on a device are still required before declaring visual parity.

## Integration regression checks

Clipping and vector drawing share the same complete cached outline. Scroll/shader offsets do not invalidate its geometry; bounds, grouping, keyboard rows, radii, explicit invalidation and density do. Bitmap/shadow caches also invalidate on density changes even when rounded radii stay identical. Shared cache references are released in `finally`, including the original crossfade drawable if a draw swaps it before failing.

`LagramBubbleCacheTest` exercises these lifecycle and reuse rules on Android paths. In the controlled 100-frame clipping/vector-drawing case, the previous code rebuilt the outline 200 times; the corrected code rebuilds it once. This is a geometry-rebuild count, not a device frame-rate measurement.

Plain text layout now invalidates on every available-width change, including the native width policy's 500-unit boundary. Standalone emoji retain their existing tolerance. Isolated tests of the production invalidation block check that boundary as well as font, density and compact-mode changes.

Original Telegram text/radius settings are guarded by `scripts/lagram_check.py`. Clearing local history invalidates pending cache-load publications by generation so deleted cache rows cannot reappear after a purge; newer message markers remain intact.

## Compact-bubble polishing after the user corrections

The user-selected vertical insets and compact dimensions remain intact. Text, author labels and reactions use the original aligned offsets with the 31-unit compact width adapter. The Glass rim keeps its visible 1.25-unit width but is clipped inside the cached outline, so its stroke cannot bridge adjacent bubbles. Radius zero is honored; joined corners are capped by the selected outer radius. Native path caches continue to be reused.

Regression coverage includes radius 0–17 at multiple densities, clear gaps between Glass rims, canvas-state restoration, original control/search/link presence, and phone/tablet/fold reset consistency. Local-history tests also reproduce a queued load followed by clearing and a new marker: rows from the canceled load are discarded while the newer marker survives. The complete app still needs visual/device testing; isolated renderer tests use controlled app-service dependencies.

## Restored Lagram Glass controls

Appearance → Bubbles and Glass provides real ChatMessageCell previews over the current wallpaper, Liquid Glass / Crystal / Solid iOS / Compact finishes, continuous 20–100% opacity, an inner specular rim, tails, the shared original radius control, and chat-bar blur. Finishes do not change text size or radius; solid finishes preserve the previous opacity and border preference. Tail visibility keeps the original body/text column and invalidates both vector and bitmap caches. Paint-only preview updates are coalesced per frame without resetting message layout; radius changes still update actual media masks. All labels resolve through LocaleController.

## Native compact timestamps

The official [ChatMessageDateAndStatusNode](https://github.com/TelegramMessenger/Telegram-iOS/blob/4334a025cfdfcbf10ed5d98d5f07914797e7c19f/submodules/TelegramUI/Components/Chat/ChatMessageDateAndStatusNode/Sources/ChatMessageDateAndStatusNode.swift#L620) uses `Font.regular(floor(baseDisplaySize * 11 / 17))`. Lagram now applies that ratio to the original selected message font size: 15 → 9 logical units, 17 → 11, 30 → 19. Android renders the regular platform font; no Apple font is bundled. No extra setting or preference is introduced.

`LagramMessageTimeStyle` configures the shared timestamp paint both when common message fonts refresh and when chat resources recreate it. The same paint measures timestamp widths and draws real messages and previews, so short bubbles reserve the smaller measured width naturally. The compact maximum-width policy, original text/radius controls, Glass finishes, checkmarks and sending/error animations are preserved. This change does not force all bubbles to a fixed narrow width.

Additional timestamp lines in text, captions and reaction layouts reserve at least the existing 14 logical units, expanding from the actual regular font metrics at larger text settings. Matching caption-height bookkeeping uses the same value. Native Android text-layout tests cover localized 12/24-hour labels, edited labels and seconds, fractional densities, font changes and large original text-size settings. Visual comparison on a phone is still required for final spacing and font-rasterization assessment.

## Compact single-line height and separated contours

Plain, one-line text with an inline timestamp now measures the visible bubble from the real text/metadata height, a 24-unit minimum and three units of padding on each side. `LagramBubbleLayout` accounts for the ordinary ChatMessageCell drawable bounds and their joined-edge expansion, keeping the body height and centered text consistent across all four neighbour cases. Its text offset is applied during layout as well as drawing, and cleared when a recycled cell binds another message. Replies, author/forward headers, previews, code/quotes, reactions, media, keyboards, bubble-free mode and separate timestamp lines keep their existing content-aware layout.

Every drawable edge reserves two separately rounded one-unit insets, ensuring a gap of at least two logical units between ordinary adjacent text contours even at fractional display densities. Tails are clipped to the outline and the Glass rim remains inside it. Short solid bubbles reuse the cached vector path instead of compressing the fixed-corner 40-unit nine-patch seed; taller solid bubbles keep their bitmap path. No per-frame path allocation is added.

Native renderer tests cover regular and large fonts, all four grouping cases, incoming/outgoing shapes, densities 1/1.5/2.625/3/4, radii 0/8/16/17, tails on/off, solid/Glass and short/tall draw paths. The tests compare visible body bounds with the text and inspect the rendered gap for non-transparent pixels. These are geometry/rendering checks; final visual assessment on a phone remains pending.

## Combined-change audit

Timestamp alpha updates no longer generate unused solid bitmap textures for Glass or short vector bubbles. Cached drawables synchronize their alpha when requested, and the cell's background getter no longer eagerly builds a bitmap. A native 100-frame alpha regression check exercises both Glass and short solid paths with zero bitmap requests, then verifies the correct opacity and cache reuse after switching to a tall solid bubble.

Profile actions now reuse label layout at unchanged widths and invalidate it when the title changes. Multi-line captions reserve their measured height below the circular Glass surface, and loading indicators follow that same circle. Clearing an explicit/fallback gradient releases its shader. Finishing a media pinch restores the theme header (or the expanded photo's black backdrop), avoiding a leftover photo tint. These fixes preserve the shared native Glass engine, original text/radius controls and the segmented settings.

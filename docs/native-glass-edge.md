# Native Lagram QR Glass: attached edge

Based on the self-sufficient Glass update `613b9fa8`.

## Cause and correction

QR's `RimTune` used an inset of -1 dp: it expanded the rim while most controls filled only their original body. This exposed raw backdrop between the fill and the dark side ring. All four QR rim groups now use zero inset, so the inner highlight and outer dark ring meet the surface's actual boundary. The translucent fill recipe is unchanged. The initial thin refinement (0.45 dp / 22% dark sides) was too faint in device screenshots, particularly against white. The current control recipe uses a 0.90 dp attached dark ring with 36% side opacity and gentle top/bottom anchors (8% / 12%). The inner luminous crests are 0.90 dp / 64% white above and 0.80 dp / 56% below. Smaller controls, sheets and swatches receive proportionate values. This strengthens the silhouette on white without widening the body or creating a detached outline. `LagramGlassEdgeStyle` remains the single recipe for QR bitmap painting and the general path/older-platform painter. `RimTune.version` is incremented to invalidate cached QR masks. Neither the fill nor the blur/shader pipeline changes.

`BlurredBackgroundDrawable` uses this same cached QR painter for both small rounded controls and larger rounded cards/sheets. Explicit custom rims, uneven corners and arrow shapes retain their existing path renderer and selection colors. `LagramMusicPlusHelper.LagramGlassDrawable` uses the same QR rim for player controls and queue search, with its existing path renderer as the older-Android fallback. This covers the common drawables used by search, folders, navigation, chat header/input controls and menus rather than duplicating an effect per screen.

The QR bitmap cache is bounded to 2 MiB and includes stroke density in its key. Normal frames reuse the bitmap; a density change cannot reuse a rim with the wrong dp thickness. No new capture, blur pass or shader is created per control/frame.

## Independence

`LagramGlassPolicy` derives backdrop-blur capability from Android RenderEffect support (API 31+), without Telegram power-saving flags. GlassEngine, QR screen and the shared surface color providers use this policy. Provider opacity and header capture padding no longer follow Telegram's Liquid Glass switch; chat capture offsets and message visibility use native capability consistently. Below API 31 the existing static/frosted background and rim fallback remain; this does not enable an unsupported RenderEffect. The user's global disabling of the legacy Liquid Glass lens remains intact.

## Verification

`LagramQrGlassRimTest` draws the production QR painter with native Robolectric graphics: attached sides at densities 1, 1.5, 2.625, 3 and 4; circles, pills and cards; alpha transitions; cache reuse, density invalidation and memory bound; native platform capability. The pre-fix tuning reproduces a detached outer ring in the pixel regression test. With the correction all seven tests pass locally, including the real player circle/queue-search drawable and its alpha handling. Raster regressions measure side ink in both painters, reject the former almost-invisible contour, bound the stronger ring and keep the upper/lower crests brighter than the sides. A white-backdrop regression tests circles and pills at five densities: both dark side anchors, top/bottom contrast, visible inner highlights and no detached ring. Actual player drawables are also rendered on white, dark, green and warm uniform backgrounds for inspection; these are native Android renderings, not screenshots of a signed-in app. The full Android Java/unit-test workflow must also pass before delivery. Device-level visual confirmation remains necessary; no APK is requested for this change.

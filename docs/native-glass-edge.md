# Native Lagram QR Glass: attached edge

Based on the self-sufficient Glass update `613b9fa8`.

## Cause and correction

QR's `RimTune` used an inset of -1 dp: it expanded the rim while most controls filled only their original body. This exposed raw backdrop between the fill and the dark side ring. All four QR rim groups now use zero inset, so the inner highlight and outer dark ring meet the surface's actual boundary. The translucent fill recipe is unchanged. A subsequent visual refinement replaces the heavy 1.15 dp control ring with a 0.45 dp edge and reduces side darkness from 33% to 22%. Narrower, brighter upper/lower crests keep the light visible without a thick frame. `LagramGlassEdgeStyle` shares this recipe between the QR bitmap painter and the general path/older-platform painter, so custom profile rims and menus receive the same refinement.

`BlurredBackgroundDrawable` uses this same cached QR painter for both small rounded controls and larger rounded cards/sheets. Explicit custom rims, uneven corners and arrow shapes retain their existing path renderer and selection colors. `LagramMusicPlusHelper.LagramGlassDrawable` uses the same QR rim for player controls and queue search, with its existing path renderer as the older-Android fallback. This covers the common drawables used by search, folders, navigation, chat header/input controls and menus rather than duplicating an effect per screen.

The QR bitmap cache is bounded to 2 MiB and includes stroke density in its key. Normal frames reuse the bitmap; a density change cannot reuse a rim with the wrong dp thickness. No new capture, blur pass or shader is created per control/frame.

## Independence

`LagramGlassPolicy` derives backdrop-blur capability from Android RenderEffect support (API 31+), without Telegram power-saving flags. GlassEngine, QR screen and the shared surface color providers use this policy. Provider opacity and header capture padding no longer follow Telegram's Liquid Glass switch; chat capture offsets and message visibility use native capability consistently. Below API 31 the existing static/frosted background and rim fallback remain; this does not enable an unsupported RenderEffect. The user's global disabling of the legacy Liquid Glass lens remains intact.

## Verification

`LagramQrGlassRimTest` draws the production QR painter with native Robolectric graphics: attached sides at densities 1, 1.5, 2.625, 3 and 4; circles, pills and cards; alpha transitions; cache reuse, density invalidation and memory bound; native platform capability. The pre-fix tuning reproduces a detached outer ring in the pixel regression test. With the correction all six tests pass locally, including the real player circle/queue-search drawable and its alpha handling. A raster regression measures side ink in both painters, rejects the heavier pre-refinement contour and checks that the top/bottom crests stay brighter than the sides. The full Android Java/unit-test workflow must also pass before delivery. Device-level visual confirmation remains necessary; no APK is requested for this change.

# MIUIX Glass integration

This folder documents the **active integration boundary and source
attribution**, not an alternative UI implementation or historical build log.
The exact accepted revision is defined by `gradle.properties` and the matching
source checkout in `.github/actions/miuix-source/action.yml`.

## Source and licensing

- The accepted `dev` graph pins official `0.9.5-rc08` at
  `14a5fe7c8f897f65f3041bc3348b19a1b7fc89cd`. Independent published-Maven,
  source-matched Full CI and maintainer acceptance of B2127 are recorded in
  [#2326](https://github.com/CHS-Haple/Guiyuan/pull/2326). RC08 includes the
  upstream [#563](https://github.com/compose-miuix-ui/miuix/issues/563) Vulkan
  fix, with a reporter-confirmed retest. Retain the local separate-pass
  action-bar adapter for the public API gaps, not merely the previous GPU
  concern. Rapid menu exits now use the existing session owner rather than
  duplicate visible-frame witnesses. The earlier `abf5e6d5` snapshot shared
  RC07 module sources and corrected the Sheet seam; evidence is in
  [#2296](https://github.com/CHS-Haple/Guiyuan/pull/2296).
  See [CURRENT](../../docs/development/CURRENT.md) for the device boundary.
  The preceding `73b8e854` graph and B2112 acceptance are recorded in
  [#2280](https://github.com/CHS-Haple/Guiyuan/pull/2280).
  For that revision, upstream CI passed:
  [publish](https://github.com/compose-miuix-ui/miuix/actions/runs/52073160487),
  [tests](https://github.com/compose-miuix-ui/miuix/actions/runs/52073160343) and
  [demo](https://github.com/compose-miuix-ui/miuix/actions/runs/52073160349).
  All nine Android modules list matching AAR/POM/module snapshot assets.
  [#556](https://github.com/compose-miuix-ui/miuix/pull/556) isolates exiting popup
  input while preserving visual content and scroll state; the source-matched
  `GlassPopupInteraction.kt` adaptation retains Apache-2.0 attribution and
  local anchor/retirement contracts without using the upstream internal API.
  [#557](https://github.com/compose-miuix-ui/miuix/pull/557) corrects native
  navigation interruption and Back lifecycle. Keep explicit OOBE input policy.
  [#524](https://github.com/compose-miuix-ui/miuix/pull/524) unifies smooth
  outlines, shader edges and clip/fill geometry; use the public squircle
  resolver/capsule and path APIs. [#549](https://github.com/compose-miuix-ui/miuix/pull/549)
  supplies the live Glass navigation action transition and input guards.
  The Liquid-only layout follows its fixed action slot and finer group spring
  using the public Folme primitive; transition outsets use the actual Liquid
  shadow radius and self-blur. Blur navigation uses the public squircle resolver.
  Liquid rail explicitly retains circular corner extension because its refraction
  SDF resolves circular radii; outline, clipping, shadow and rim share that shape.
  Ordinary Glass rail follows the upstream extended outline. Preserve Liquid
  optics, safe touch extension and wide-screen rail.
  The native contextual action bar lacks per-item disabled semantics used by
  performance history; alternate top-bar slots do not replace Guiyuan's
  long-press, held state and local transformed-anchor contracts. Preserve these
  adapters instead of forcing visually similar but incompatible replacements.
  Upstream [#550](https://github.com/compose-miuix-ui/miuix/pull/550)
  fixes dismissal during bottom-sheet drag rebound in the shared layout;
  only an already off-screen sheet skips the slide and scrim fade.
  Guiyuan uses the published overlay host without a local dismissal patch.
  See [CURRENT](../../docs/development/CURRENT.md) for device evidence and limits.
  The graph retains backdrop self-sampling and
  detach guards, public named `onDrawUnderlay`, smooth Glass corners and
  Pager accessibility. Keep capture/consumer ownership and do not bypass
  the guards. The local navigation inset value follows the upstream rule
  (corner radius × 0.38 clamped to 12–28 dp, unknown radius 21 dp,
  navigation bars, cutout and animated caption inset) for
  Liquid, preview and Glass touch extension; the native bar owns its layout.
  The optional extra hit strip intersects Compose safe-content insets in window
  coordinates, preserves the 4 dp bottom buffer and 12 dp cap, and waits for
  the trailing action slot to settle rather than taking over its motion.
  Cascading menus record the primary backdrop only while a submenu is active
  or exiting. Controlled search keeps local query ownership and uses the
  public search capsule material, without the local action-bar underlay.
  Manual Glass rail, title and search geometry now
  share the pinned bar safe area, including `MinTopInset`. The rail reserves
  max(bottom safe inset, Margin), not their sum; search results share the
  measured collapsed-capsule clearance via Scaffold padding. Native rail
  padding is unchanged.
  Future revisions require independent published-Maven and source-matched CI
  and applicable device evidence.
- Keep native short-scroll Sheet blur/reset, palette and surface defaults,
  wide-dialog motion and the opt-in overscroll unclipping contract in the
  pinned graph. Clipping remains enabled by default. The public Glass shader
  consumes the recorded backdrop origin and size, including asymmetric
  padding; use the dependency rather than an app-local copy.
  Source-matched and independent published-Maven builds are separate checks.
  Recheck short scroll/re-open, light/dark and dynamic palettes, wide dialogs,
  transformed backdrops, navigation, search and gestures when affected.
  A newer upstream commit without matching publication is not interchangeable.
- Use published `miuix-icons-symbol-android` for MIUIX navigation and action
  glyphs. The former regular and Glass icon artifacts and namespaces are
  removed upstream. Render through `rememberSymbolPainter`, using
  `toImageVector` only for APIs that require a vector.
  Embedded Material Symbols used for semantic settings-row icons are separate.
- Use the public backdrop underlay API for capture-only drawing that actually
  needs an underlay, keeping the same surface/host owner. A solid Hub page
  surface uses the public plain background color and one recording layer.
  The resolved outline clips the retained action-bar pipeline; isolate only
  non-SrcOver strokes. Its local RenderEffect caches are removed so
  the upstream node can recreate effects on resource invalidation. Progressive
  blur uses upstream's current curve and scrim without the old extra tint.
  Popup constraints are measured against the same window/host safe area used
  for placement. Predictive Back rebound follows the visible gesture fraction.
  Constant shadow alpha uses the public upstream shadow modifier.
- The public top-bar defaults are used directly. The remaining app-specific
  underlay, deferred-alpha shadow, unclipped title/action slots, held and
  long-press interactions, local popup host exit and Rail/Liquid ownership
  are retained because their matching upstream hooks are internal or absent.
- `app/src/main/kotlin/com/chaners/guiyuan/ui/glass/` contains an adapted,
  app-compiled subset of the upstream
  [MIUIX Glass implementation](https://github.com/compose-miuix-ui/miuix/pull/423).
  Its earlier source was reconciled at `45645854cd46c32275c5666e3aafa9980d8f104e`;
  the dependency graph later advanced to `9d4b9c85`. Some declarations are
  intentionally app-specific or from intermediate upstream commits.
  **This is not a byte-for-byte copy of the complete upstream module.**
- Reused and adapted MIUIX source is Apache-2.0. Preserve upstream SPDX and
  copyright headers, [the third-party notices](../NOTICE.md)
  and this folder's [license](LICENSE). Do not silently copy a new upstream
  revision into local packages while retaining an older dependency graph.
- MIUIX background effects are separately sourced; see
  [miuix-effect](../miuix-effect/README.md).

## Single published-API source

The pinned MIUIX Maven artifacts expose `DialogSurfaceScope`,
`BottomSheetSurfaceScope` and `TopAppBarLayout`. The single
`app/src/main/kotlin` implementation uses published Glass Dialog/Sheet
([migration #1521](https://github.com/CHS-Haple/Guiyuan/pull/1521));
MIUIX owns their native Overlay hosts and fallback material. Exact-source checkout
and independent published-Maven compilation remain separate verification
paths, not separate compiled source trees.

## Material model ownership

The pinned MIUIX Material graph owns the canonical shape, style, colour layers,
material, shadow and stroke presets. Adapted Glass components import published MIUIX Material shape, style,
stroke and shadow definitions directly; local Material type/factory bridges
and stroke aliases have been retired.
The app renders strokes, rim and shadows via Material; the accepted
#479 fused edge pass runs only when shading, positive stroke width and additive
blend mode allow it. Refraction is owned by the published MIUIX implementation.
The app-local action-bar underlay pipeline has no shading/refraction caller;
its unused refraction shader and uniform bindings are retired. It retains
only the colour-blend shader for the app-specific two-layer underlay, with
published Material stroke drawing and native outline clipping. Popup/Back lifecycles stay locally
owned. Do not copy shared shaders into the app or add a second Material model.

## Live app-specific boundaries

- Keep the native popup and transformed-anchor Back/dismiss lifecycle,
  single-owner backdrop/scrim and any necessary host/Sheet separation.
  `GlassIconButton` has Guiyuan-used long-press, hold-down and enabled APIs;
  upstream source equivalence alone cannot replace them.
- `UiNativeTitleBar` uses the upstream `TopAppBarLayout` with native title
  blur, retaining accepted title-local clipping and measured unclipped
  navigation/action controls.
- Search top-bar fade/scale/blur now uses the published MIUIX
  `rememberGlassSearchBarAlpha` and `glassSearchBarTransition` directly.
  `PageSearch` retains query and result ownership,
  while its own search geometry still uses the source-matched easing curve.
  The search and cancel capsules use the published `glass` material with
  shading disabled. The Hub owns one raw backdrop using
  `rememberLayerBackdrop(backgroundColor = ...)`; its solid Scaffold surface
  does not need the additional `onDrawUnderlay` recording layer. B2120 still
  reproduced the moving hard-edged group-title tint, while the single-variable
  B2121 capture comparison passed on the maintainer's target device (#2315).
  This validates that change for the tested scenario, not all GPU drivers.
  Native `SmallTopAppBar` still clips actions; the measured outer shadow slot
  remains only for compact mode. `TopAppBarLayout` clips title layers, not
  controls.
- Navigation retains noninteractive preview behavior, touch-safe bottom
  extension and exact native icon/material semantics. Do not replace a
  caller-owned touch or animation boundary with a similar-looking upstream
  sample. Glass icon canvas and displayed navigation icon size differ.
  The independent Glass search and sandbox scroll-to-top buttons use the
  published GlassIconButton; retain the existing regular shadow and backdrop.
  Liquid optics, hot-reload held/disabled feedback, custom header context
  and transformed popup anchors still require their respective adapters.
  The pinned GlassPage example uses 28 dp for glass toolbar and independent
  navigation action icons, distinct from the 25 dp destination size.
  Apply that action canvas to the search, refresh and sandbox controls;
  retain semantic Material glyphs for theme switching and scroll-to-top
  rather than substituting unrelated symbols. No settings-row icon changes.
- Battery Colors preserves its outer/inner card hierarchy in Glass sheets,
  using upstream `GlassCard` translucent fill and 20 dp corner without custom
  alpha. Card-embedded actions retain native IconButton; progressive Sheet
  header actions inherit upstream material and shadow. Preserve existing
  popup and floating-action shadow behavior.
- Prefer native MIUIX progress, material, shape and motion; do not introduce
  ad-hoc geometry, z-order, shader, seam or delayed-animation workarounds.
  Reproduce an actual deviation before changing native ownership.

## Migration and verification

The published MIUIX Glass module is now linked directly. The app uses its
`GlassDialog`, `GlassBottomSheet`, `glassDialogSurface`, `glassBottomSheetSurface`,
`GlassDropdownPreference`, `GlassDialogButton`, `GlassMotion`, `glassPressScale`,
and `glassPanel` APIs instead of maintaining corresponding component copies.
Its published material, edge and shader APIs also remain authoritative.
The preview sandbox's segmented Glass tabs use the published upstream
`GlassSegmentedTabRow` and defaults.
The scroll-safe segmented tab adapter in `ui/glass/ScrollAwareGlassSegmentedTabRow.kt` now
owns only the X/Y gesture arbitration needed for scrollable containers. In the pinned
upstream RC08, `GlassTabRow.kt` claims a drag by X touch-slop without first
excluding a dominant vertical swipe.
Guiyuan still delegates all material, indicator motion, selection and accessibility
to the published native Glass tab.
On each MIUIX revision update, check this recognizer and exercise vertical,
horizontal, diagonal and RTL gestures; when the upstream component fixes axis
arbitration, delete the adapter's pointer overlay without modifying its callers.
The standard basic contour TabRow and pager header indicator are different
gesture owners and are not patched speculatively.
Navigation destinations and `GlassNavigationBarDefaults` use public upstream types. The live Glass bottom bar now calls upstream `GlassNavigationBar` directly, so the published library owns its drag/selection, visuals, action and show/hide motion; Guiyuan attaches only its optional system-gesture-safe bottom tap strip. The noninteractive `GlassNavigationPreviewBar` retains placeholder label bars which the published API does not expose, and uses the public navigation shape without an unused action layout. The separate Glass Rail retains its Guiyuan-specific layout and interaction ownership.
The identical `GlassNavigationRailDefaults` object is likewise taken from upstream; app-specific rail state remains local because it uses a private morph clock and supports a trailing action absent from the public upstream Rail API.
The public glass surface and constant-alpha shadow modifiers resolve to
MIUIX's published API. Only app-specific action-bar underlay and state-driven
shadow helpers remain local; upstream component defaults own dynamic material
selection.
Integer, custom-scheme create/rename and card-embedded HEX/RGB fields use the
published state-based `GlassTextField` with `TextFieldState`. Scheme names keep
native placeholder mode and the Unicode code-point limit; precise channels
retain their labels and native input transformations. The editor observes
channel drafts once and keeps persisted colors under the existing repository
owner. Programmatic wheel/slider projections update the same native states
only when text differs, without dispatching a duplicate color write.
Local Glass rendering retains Guiyuan's action-bar underlay and reusable
edge/rim brush caches from the upstream Material APIs. Colour-blend
RenderEffects are rebuilt by the upstream blur node on state/resource
invalidation rather than cached independently by the app-local pipeline. Local button press feedback uses the upstream
`MiuixIndication`, with explicit Guiyuan long-press, disabled and held-state
bridges. The transformed popup anchor tracks attached Compose coordinates via
upstream-style Modifier Nodes and releases them on detach. The local navigation
bar scopes pressed-item state to each item while preserving Guiyuan's
touch-extension and pointer selection owner.

The remaining app-local Glass files preserve the accepted navigation/rail,
noninteractive preview and touch exclusion, controlled search, popup anchor
and Back lifecycle, long-press/held-state button, title slots and action-bar
underlay colour blending where upstream does not expose an equivalent
public entrypoint. These are app-specific adapters, not a second complete MIUIX
module implementation.
The accepted published module and exact-revision composite source build use
distinct upstream and app-local packages. Do not modify upstream source in CI.

For later upstream alignment, preserve adapted backdrop/underlay and
popup, Back/scrim and navigation ownership. Validate both source-matched and
published-Maven builds; for rendering changes review relevant navigation choices,
capability fallbacks, light/dark rims, alpha transitions, title clipping and
dismissal on device.
CI alone is not device acceptance.

Historical revision-by-revision migration and acceptance records are in
[Git history](https://github.com/CHS-Haple/Guiyuan/blob/9eb7aefe9976bc50cd54f62640acd0de6594e15a/third_party/miuix-glass/README.md)
and the corresponding PRs, including
[#2215](https://github.com/CHS-Haple/Guiyuan/pull/2215),
[#1440](https://github.com/CHS-Haple/Guiyuan/pull/1440),
[#1384](https://github.com/CHS-Haple/Guiyuan/pull/1384) and
[#1370](https://github.com/CHS-Haple/Guiyuan/pull/1370).

The adapted top bar measures title height and gradient overhang. Cascading
menus do not record a secondary backdrop or compose submenu content before
activation, and retain submenu content through exit. Card-embedded More
uses the public ordinary 40 dp IconButton without a floating rim/shadow. Private navigation
first-layout bounds and deferred-alpha shadow caching stay in their existing
owners. Do not introduce another stroke provider without a caller.

## Upstream alignment and optional API decisions

- **Adopt with scoped gesture admission:** MIUIX owns Slider and HSV slider
  rendering, thumb dragging and accessibility. Guiyuan's `SliderTouchGate`
  admits off-thumb taps only on release, with native step/magnet behavior;
  movement remains available to the parent scroll or Pager. `BatteryColorField`
  uses the same tap contract and native touch slop for cursor dragging. An
  empty-area gesture claims down before the Sheet click interceptor, but leaves
  movement to the parent.
  Retire this gate if upstream exposes an equivalent public gesture policy.
  MIUIX owns Squircle drawing and zero-radius fast paths, TopAppBarState
  observation and navigation runtime fixes.
  The About title follows example commit `84ce2a0a`: threshold 0.45 and
  200 ms tween instead of the old continuous scroll ramp. Keep the existing
  title-only alpha boundary in SettingsPage and all hero/background motion.
  Native OverlayBottomSheet uses SheetMotion.Default, GlassBottomSheet uses
  SheetMotion.Glass internally (#496); do not add a redundant motion setting
  or a second scrim/drag clock.
- **Adopt:** the controlled search field uses public SearchClearButton
  and keeps query/focus ownership and a localized accessibility label. The
  adapted transformed menu carries its glass anchor shadow receipt and reads
  shadow alpha during drawing. It calculates settled placement once, with
  window-safe horizontal alignment. The host already mounts on demand and
  retires after both menu exits; the upstream lazy initial mount does not
  justify a second visibility owner.
- **Adopt scoped horizontal alignment:** the diagnostics filter is in
  the leading navigation slot, so use Start; trailing More and scheme
  management stay End. Carry upstream's alignment through the adapted primary
  menu into its one settled placement, preserving safe-area clamping and RTL.
  Secondary menus retain their native row geometry. Shader-unavailable hosts
  retain the native menu; published dropdown preferences retain their value anchor.
  Center is supported by the same upstream-aligned policy, with no current
  caller or additional setting.
- **Adopt scoped route Expansion:** only Home's preview
  sandbox Card binds AppRoute.PreviewSandbox via public navTransitionSource,
  the actual CardDefaults corner and surfaceContainer colour, and stable
  sourceKey. The destination uses the upstream per-entry Expansion preset;
  the Scaffold's normal opaque surface and NavDisplayEffects supply the
  container. Upstream owns capture, shape, predictive Back and missing-source
  fallback. No custom navigation clock, source registry, or change to the
  preview lease/theme lifetime. All other routes and onboarding retain their
  existing transitions. Device-test same-window capture, missing/restored
  source, swipe/Back cancellation, theme switching and lease cleanup.
  Align ordinary navigation with the example's multi-window-only corner
  disabling; retain onboarding's existing no-corner policy.
- Icon updates (XiaomiListen/CheckSelection and private backing names) are
  consumed through upstream dependencies; the app's regular glass icon
  accessors use unrelated names. Example desktop packaging, example icon
  lists and baseline-profile changes are not app source migrations.
  The pinned graph includes the upstream graphics-resource recreation fix
  #461; do not copy the platform-specific recovery into Guiyuan.

- **Adopt 03d15786 overlay lifecycle:** native Dialog, Sheet, and dropdown
  touch release and exit motion come from the matched dependency graph.
  The app-local transformed popup uses upstream's visible bounds/center
  threshold instead of waiting for the spring tail. Its page-owned anchor
  receives the closing position and velocity for the remaining rebound.
  The root-hosted popup transfers that rebound only when leaving the active
  effect; retiring the inactive host must not restart it. The controlled
  search row follows upstream's 1/255 visible-progress gate. Keep the
  existing submenu, Back, query, material and capability-fallback owners.
  No extra timer, input lock or animation is introduced. The nullable
  dropdown completion callback does not remove any caller-owned retirement
  obligation. Resume recovery is consumed from the pinned dependency.

- **Adopt a09d4f32 Sheet header and material defaults:** consume the new public
  `GlassBottomSheet` header padding inside each actual scroll container.
  The battery overview places its existing dot rail in `headerBottomContent`,
  shares the pager and keyed page scroll states for the native header's
  `scrollOffset`, and retains the deck until upstream dismissal completes.
  The detail and agreement sheets keep one scroll container each. The detail
  sheet enables the progressive header and shares its actual request-scoped
  ScrollState with the header and scrollbar. Its public GlassIconButton
  inherits the header's backdrop and floating material; retain local
  top-bar context only where its internal motion, touch or hold contracts
  remain necessary. No second blur engine, custom alpha or new preference.
  The updated top-bar BandOverhang and GlassCard, GlassTextField and
  GlassDialogButton defaults come from the dependency. Predictive Back
  reset and upward overscroll surface fixes are upstream-owned.

- **Align later top-bar and Sheet behavior:** the local GlassTopAppBar follows the
  upstream one-pass fixed-fade shader (removing the split draw and
  translation), bounded collapse offset and progressive scrim. Use the
  pinned progressive blur default curve and minimum overhang; retain larger
  caller-owned extents. The public progressive blur keeps Android's offscreen
  pipeline without opting into internal leaf-band APIs. Retain measured
  native title/compact slots and existing backdrop ownership.
  The shared GlassBottomSheet wrapper explicitly selects a
  non-overlay default, now matching the pinned upstream default. The battery overview and long-form Terms/Privacy
  readers explicitly opt into progressive blur and apply header padding
  to their scroll content and native scrollbar. The long battery detail
  editor also uses that progressive header contract, sharing the live editor
  scroll offset rather than accumulating another scroll position. Pinned
  RC07 fixed and progressive sheet headers both provide native
  GlassIconButton material context; fixed headers stay in the resting state.
  All current app Sheet call sites supply their actual scroll offset.
  `UiOverlayBottomSheet` uses the native dim default and the existing top-bar
  progressive-blur preference as the sole header policy. Start actions use
  the same native GlassIconButton for both modes; only report-menu floating
  endpoint state depends on progressive mode and real scrolling.
  Card menus keep their existing native anchor, and no new preference or
  shadow override is introduced. Agreement sheets share their document-scoped
  ScrollState with the header and scrollbar.
  No additional local Sheet effect is needed. The new GlassScrollableTabRow
  is an independent scrolling pill row, not a replacement for fixed
  segmented tabs. No current caller warrants migration; the segmented
  recognizer still checks X touch slop alone, so its axis adapter remains.
  Library baseline profiles are now supplied by the pinned MIUIX graph;
  do not copy generated example profiles into Guiyuan.

- **Dropdown scroll indicators:** upstream `588d029f` provides a non-interactive,
  non-fading indicator for scrollable menus. The local shared
  `GlassPopupSurface` mirrors its 16 dp vertical track padding, using the
  same ScrollState for the indicator and scrolling. Both transformed and
  secondary popups inherit this surface. Published GlassDropdownPreference,
  ListPopupColumn and overlay/window dropdown dialogs inherit their native
  indicators directly; no second indicator is added. Page scrollbars retain
  their interactive defaults and existing lazy-list stability policy.

### Remaining public API limits

Private popup, shader and measured title entrypoints cannot be replaced by
reflection. Controlled search uses the same native `TextFieldState` input as
the pinned GlassSearchOverlay, retaining one page-owned query, its existing
prefix limit and close lifecycle. The upstream overlay clears the query as
part of its expansion lifecycle, so it is not a drop-in replacement. Generic
floating toolbars do not replace the shared navigation action's held/enabled
state, touch exclusion and Liquid press linkage. Revisit the remaining adapters
when the public API or caller requirements change.

## Public permission transform and conformance boundaries

OOBE permission explanations use the published `GlassTransformPopup` and
`glassPopupAnchor`/`glassPopupAnchorContent`, with the Scaffold popup host
above the scroll viewport. Retain the three anchors across native exit motion
and block guide swipe dismissal while help is open; keep its description
read-only and the permission actions independent. The toolbar and battery
scheme menus still need their local host-completion contract because the
public primary transform does not expose anchor-hidden state or a completion
callback. The `text_fields` Material W300 asset is an intentional prior
visual choice (#1154), not an unreviewed default-weight migration.

Search keeps its controlled query, native muted-colour selection and
published capsule dimensions and material. Its solid Hub background uses
the single-layer capture contract above. Liquid bottom navigation uses
content-driven minimum height and deferred measured
lens/capture layers, with upstream tab insets, instead of allowing a backdrop
child to expand the Scaffold. The public regular Glass bar owns its own
layout. No public upstream Liquid lens API exists in this revision. MIUIX removed
its iOS-like floating navigation example in
[4d051792](https://github.com/compose-miuix-ui/miuix/commit/4d051792b82233215d33abbb8f54a6c56ba3ad84).
Guiyuan retains its adapted Liquid implementation and source attribution;
AndroidLiquidGlass is not a direct dependency. The retained Liquid
adaptation uses the final upstream example's input/capture separation,
Axial lighting and outline reuse. Its position spring supplies optical
velocity directly; a bounded smooth outer-edge envelope maintains clearance
in portrait and collapsed Rail without adding another motion owner.

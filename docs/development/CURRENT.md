# Current Development State

This is a **current-state handoff**, not a build diary or replacement for Git,
the source tree, CI or device evidence. Verify the live `main`/`dev` heads,
`gradle.properties`, open PRs/issues and exact-head checks before making
changes. Durable design decisions belong in [DECISIONS](DECISIONS.md);
execution ownership is in [architecture](../architecture/README.md).

## Supported scope and release state

- **Runtime OS family:** Xiaomi HyperOS 4 with compatible LSPosed / Modern
  Xposed API 102. The single active compatibility target is Xiaomi 15 Pro,
  HyperOS `4.0.5.0`, SystemUI `17.03.260226.r`. The maintainer confirms
  that the installed SystemUI binary is unchanged from the archived
  `4.0.3.0.XOBCNXM.D02` target; the archived APK fingerprint was reverified.
  The supplied target APK's static contracts remain pinned in
  `compat/targets/hyperos-17.03.260226.r.json`; this is **not** comprehensive
  device, OTA/Framework, Hot Reload or unusual-host acceptance. The companion
  app has one current MIUIX interface; HyperOS 3 runtime is unsupported.
- **Stable release:** [v1.2.4][stable-release] was republished on 2027-01-01
  as signed B2133 (MIUIX RC08), after the maintainer's B2133 device acceptance
  and separate explicit replacement authorization. The existing Release record
  and URL were retained; the tag points to
  `8a7cf3a4448e179a3aa67b297ab7a20cd1758f3a`. The
  [Release workflow](https://github.com/CHS-Haple/Guiyuan/actions/runs/53150521149)
  verified the source, signed APK and replacement identity. The published APK
  was independently verified against the signed CI artifact; official
  `update.json` binds its identity and preserves all six previous stable
  release notes. The release tag, installed APK and current branch heads
  remain separate identities. Changes after the accepted B2133 runtime are
  release notes and engineering/workflow changes; CI and APK verification
  do not replace device acceptance.
- **Current `dev` build identity:** read `combinedStatus.versionName`,
  `combinedStatus.versionCode` and `combinedStatus.buildId` directly from
  `gradle.properties`. The active source and published MIUIX dependency
  coordinates must resolve to its same exact full revision; a newer upstream
  Git commit alone is not proof that matching Maven artifacts are published.
- **Branches:** work enters `dev` through reviewed PRs, then `main` through
  stable promotion. Retired `it` is historical only. A source-only change does
  not consume a Build; installable/signing gates are defined in
  [CONTRIBUTING](../../CONTRIBUTING.md).

## Runtime and ownership contracts

- **Home:** Guiyuan projects its indicator within the verified native end-side
  carrier, not a second permanent status-bar participant. SystemUI owns peer
  layout, native status slots, system scene facts and native fallback.
  `SysUiPresentationOwner` owns only verified, receipt-scoped masking and
  reservation; the observer observes native state without taking writer
  ownership.
  The Home overlay follows native layout MOVE eligibility observed within the
  owned status-icon layout, then commits the final anchor at native pre-draw.
  Only its own translation uses the native Folme MOVE contract; inherited host
  motion is not duplicated. When the module adds end padding to an otherwise
  unpadded Home peer row with native child clipping disabled, its reservation
  lease preserves native drawing outside that added padding and restores the
  original clip-to-padding flag when released. B2076 was accepted on device
  and integrated in [#2177](https://github.com/CHS-Haple/Guiyuan/pull/2177).
- **Keyguard/AOD:** these use one host-scoped family. AOD is never a Control
  Center transition source. Scene change, host replacement and stale native
  references invalidate only the affected projection; do not retain old View
  objects after replacement or recreate competing native writers.
- **Control Center:** fully expanded CC remains native. Partial handoff
  requires verified native FAKE/FINAL state and measured native peers.
  The CC session owns only its temporary presentation, listeners and native
  receipts. Failed independent release must keep ownership/ineligibility
  visible rather than declaring a successful rollback or reusing the session.
  Do not modify native FINAL geometry to hide drawing differences.
  Exact ROM403 source confirms native peer-row underflow, signal exceptions
  and `paddingEnd` ownership. QS_FAKE reserves only its compact steady width;
  unfolding controls visual reveal, not extra native padding. Native FAKE
  width, FINAL geometry, alpha and motion remain OEM-owned. After rotation,
  reacquire capacity only after native layout settles; virtual motion extent
  does not relax physical slot admission. The landscape-to-portrait close
  regression and focused B1939 acceptance are recorded in
  [#1817](https://github.com/CHS-Haple/Guiyuan/pull/1817).
- **Network and dual SIM:** native connectivity, subscription identity, radio
  state, tint and resource visibility are authoritative. The accepted
  [dual-SIM work #1205](https://github.com/CHS-Haple/Guiyuan/pull/1205)
  includes a bounded SIM2-default-data activity check. Missing/ambiguous
  native facts fail native for the smallest surface without resetting saved
  user preferences.
- **Battery, geometry and fonts:** preserve verified native resource identity
  and charging/optimization semantics; keep native slot occupancy separate
  from drawing and transition geometry. Use measured native font geometry for
  optical clearance; do not invent permanent pixel, shader or alpha patches
  to mask unverified behavior. The observed mobile-type and battery-number
  fonts are resolved independently at the native report boundary. Automatic
  matching is the default; explicit font family and weight method are shared
  visual preferences, including backup and reset. Variation methods expose
  verified axis ranges or verified discrete values. Typeface matching exposes
  bounded requests (100–1000), not a promise of distinct weights, and may
  recover a same-source variable family after bounded glyph/style/ink checks.
  The captured face remains the fallback and native transition endpoint.
  Font-size controls stay independent. Device acceptance remains specific
  to the tested font, ROM and signed build; see PR #2024 for candidate evidence.
- **Hot Reload (API 102):** transfer neutral V10 data, retire old callbacks,
  Views and listeners on the SystemUI main thread before accepting generation
  retirement, and revalidate the live host before reacquiring. Old V9 callback
  transfer is rejected and crossing that migration boundary requires a SystemUI
  restart. A brief native-only visual gap can occur; no frame-atomic handoff
  is claimed. Failures must not reuse an old ClassLoader callback.
- **Companion app and diagnostics:** UI preferences have one persisted writer;
  Preview Sandbox is a temporary Home-only lease, not stored radio/battery
  state. Diagnostics are bounded, on-demand observations, not authority for
  runtime ownership. App screens follow accepted MIUIX UI-style rules.

For reusable scene/geometry guidance see
[architecture](../architecture/README.md),
[layout policy](../architecture/layout-policy.md) and
[scene policy](../architecture/scene-policy.md).
For SystemUI behavior see
[public integration contracts](../reference/systemui-contracts.md);
detailed binary investigations remain in the maintainer-controlled private
reference, not this public repository.

## Current UI integration boundaries

The accepted `dev` MIUIX graph pins official `0.9.5-rc08`, source revision
`14a5fe7c8f897f65f3041bc3348b19a1b7fc89cd`. [#2326](https://github.com/CHS-Haple/Guiyuan/pull/2326)
records independent published-Maven and source-matched Full CI and the
maintainer's B2127 device acceptance. RC08 fixes first-frame overlay content,
rapid dropdown retirement and focused-dialog keyboard dismissal, and optimizes
squircle rendering. The prior snapshot `abf5e6d5` shared RC07 module sources.
Upstream [#563][miuix-vulkan] reported a specific Adreno 830 Vulkan failure
when a non-progressive native Glass top bar merged two underlay and three
button color layers. RC08 splits the affected blend passes; the original
reporter confirmed retesting but did not provide a retest SHA. All app top
bars retain their local separate-pass adaptation; native Sheet headers have
no button underlay and search capsules use one public material. The reported
path was not present in the previous Guiyuan runtime. Keep the local adapter
for its non-equivalent public API requirements (underlay, held/long-press,
disabled and transformed-anchor behavior), not as an unverified GPU workaround.
Device acceptance is limited to the tested target, not all GPUs.
The earlier `73b8e854` graph was validated in
[#2280](https://github.com/CHS-Haple/Guiyuan/pull/2280) with independent Maven,
source-matched Full CI and B2112 device acceptance. Upstream
[#556](https://github.com/compose-miuix-ui/miuix/pull/556)
releases popup input during exit while retaining content and scroll state;
[#557](https://github.com/compose-miuix-ui/miuix/pull/557) corrects interrupted
navigation and predictive Back lifecycle. Native binary checkboxes use the
published Boolean overload. The earlier `b461048b` progressive-blur revision
was deferred after Sheet banding; the upstream spatial backdrop cache fix in
`abf5e6d5` addresses the observed seam. The v1.2.2 B2107 release retains its
`07186eb1` dependency graph.
Upstream [#550](https://github.com/compose-miuix-ui/miuix/pull/550)
corrects Sheet dismissal during drag rebound using the native shared layout.
Its convex squircle contours keep curved card sources eligible for Expansion.
Local Liquid, Glass touch and preview geometry follow the upstream floating-bar
corner-derived minimum inset (12–28 dp, 21 dp for unknown corners).
The previous `07186eb1` graph passed the independent published-Maven check and
source-matched Full CI in
[#2248](https://github.com/CHS-Haple/Guiyuan/pull/2248). The maintainer
accepted the signed B2093 device candidate on 2026-12-25. Font-family labels
were checked against the actual system font configuration; they reflect
resolved faces rather than assuming OEM aliases. Acceptance applies to the
tested device, not all devices or HyperOS 4.0.100.

- The [MIUIX Glass integration boundary](../../third_party/miuix-glass/README.md)
  owns published Material, Dialog/Sheet/TopBar, overlay lifecycle, transformed
  menu, search and app-local adapter details. Source-matched and published-Maven
  builds remain independent.
- Guiyuan keeps the leading diagnostics filter alignment, the preview
  sandbox's route-bound Expansion and its existing lease/theme lifecycle,
  About title threshold/tween, and full-screen corners except multi-window.
  Native overlay touch release and closing rebound follow the pinned graph;
  local anchored popup exit releases input without dropping content or a committed
  action; retirement and controlled query ownership stay local.
  Battery and agreement Sheet header padding follows their actual scroll
  states; the battery deck retains its dot rail and active page offset.
- Dynamic color follows the pinned ThemeController and style-first example:
  system palette delegates to MIUIX; custom style uses the existing wallpaper
  seed, exposes every ThemePaletteStyle, and displays the effective fixed
  Spec2026 for CMF or Spec2021 for styles without 2025 support. The requested
  specification and palette style remain independent of the source preference;
  legacy nullable specification settings retain their previous source choice.
  App and sandbox share this contract; MIUIX owns actual color generation.
  On first enabling dynamic color, the source defaults to following the
  system; explicit prior source choices survive a later off/on toggle.
  A fixed seven-color preset seed selector uses the pinned native
  GlassDropdownPreference via Guiyuan's existing adapter rather than a custom
  row of swatches; the selected name is sufficient, since the actual theme
  updates immediately. Blue remains the default seed, and stored choices
  use stable preset names rather than ordinal positions.
- The single MIUIX interface retains Glass navigation's selection-before-Pager
  contract, release-committed pointer selection, fixed icons and noninteractive
  preview. Standard/Blur floating navigation, native Rail and native capability
  fallback remain available; they are not a second OS-style implementation.
  All floating navigation choices share the label preference. Upgrade preserves
  the active legacy style's label choice and retires the old style and separate
  Liquid label keys; Liquid finish, theme and other preferences remain separate
  only where they represent actual features.
- Progressive top-bar material and menu/popup ownership follow the pinned
  implementation, retaining native title slots and popup Back lifecycle.
  The progressive-blur switch applies to app bars and eligible Sheet headers,
  including onboarding. All app Sheet callers supply actual scroll offsets;
  layout and action material use that same preference, and dim remains native.
  Fixed and progressive headers use the native GlassIconButton context.
  Eligible scrollable lists feed MIUIX's explicit elastic offset into the bar
  without a second overscroll engine; refresh/Sheet retain their owners.
  Battery Colors uses upstream `GlassCard` defaults inside `GlassBottomSheet`
  and preserves the scheme/editor hierarchy. Navigation-level battery colour
  and performance report Sheets sample the original page backdrop independently,
  using native dim and preserving the local backdrop for owned menus and dialogs.
  The custom-scheme More control remains an ordinary `basic.IconButton`; see
  the Glass integration boundary for header and material details.
- Scroll ownership follows the public MIUIX scrollbar APIs: measured columns
  use ScrollState; lazy log lists use the native estimated indicator. Hub
  browsing and search lists with heterogeneous card heights retain the
  measurement-only stable adapter, while MIUIX owns drawing and interaction. Shared
  page tracks follow Scaffold's live content padding, as in pinned MIUIX
  examples, without custom large-title height correction. Battery scheme decks
  expose one active-page
  indicator rather than separate bars in every pager child. The removable
  `ScrollAwareGlassSegmentedTabRow` adapter arbitrates horizontal versus
  vertical intent using platform touch slop; upstream still owns tab rendering,
  material, animation and accessibility. Its retirement condition is documented
  in the MIUIX Glass source boundary. The slider and color-field gesture
  admission follows the same documented native-scroll boundary; B2131 device
  acceptance is recorded in [#2339](https://github.com/CHS-Haple/Guiyuan/pull/2339).
  Lazy indicator estimation and pager transitions do not justify unverified
  smoothing or timing compensation.
- OOBE permission help uses the public GlassTransformPopup at the Scaffold
  popup host, with one persistent anchor per permission and one selected
  explanation. The native transform owns bounds, material, Back and exit;
  no inline expansion or separate tooltip animation. Required-document cards
  follow native ArrowPreference arrow geometry while keeping their click label.
  Controlled search follows public dimensions, material and muted-colour
  selection. The Hub captures its solid page background with one native
  recording layer; the maintainer confirmed the search tint artifact no
  longer reproduced in signed B2121 ([#2315][search-capture]). This is
  focused device evidence, not a blanket GPU qualification. The maintainer
  also accepted the numeric editors, wide navigation and Sheets in B2121.
  Liquid bar content determines its measured height (54 dp minimum); the lens
  and capture layers only occupy those actual bounds. The independent
  action remains 54 dp. Liquid uses the position spring's instantaneous
  velocity for optical deformation and a bounded continuous outer-edge
  handoff for action clearance. Wide Rail keeps its own morph/press motion;
  the action's group-centering correction follows its visibility progress.
  No separate avoidance spring is introduced.
  Exhaustive RTL, extreme font scale, GPU resume, keyboard/cutout geometry,
  predictive Back and every Framework/ROM combination remain unverified.

## Remaining evidence and quality boundaries

- The archived ROM403 APK pin remains the **static compatibility baseline**
  for the maintainer-confirmed unchanged ROM405 SystemUI binary. A fresh
  ROM405 extraction has not been independently hashed. Device
  validation of VPN toggles, multi-SIM activity, charging, AOD/Keyguard,
  CC handoff, Hot Reload and exceptional native lifecycle remains
  scenario-dependent; do not claim blanket verification.
- Native exceptional property acquisition/release and third-party variable
  fonts were historically examined and closed without a reproduced blocking
  defect ([#758](https://github.com/CHS-Haple/Guiyuan/issues/758),
  [#769](https://github.com/CHS-Haple/Guiyuan/issues/769)).
  A new fix requires an actual witness and ownership review; never override
  a foreign writer or replay stale native state.
- [Whole-source quality tracking #1206][quality-tracker]
  is closed. Review current Codacy findings, code paths and CI continuously;
  resolve coherent batches without changing accepted behavior for cosmetic cleanup.

Historical qualification and experiments belong in
[Releases](https://github.com/CHS-Haple/Guiyuan/releases),
[CHANGELOG](../../CHANGELOG.md), related PRs/issues, CI and the
[previous handoff](https://github.com/CHS-Haple/Guiyuan/blob/1f9b428cce5eb2be54ff6c97b9637d0e2d9c9909/docs/development/CURRENT.md),
not separate current baselines.

[stable-release]: https://github.com/CHS-Haple/Guiyuan/releases/tag/v1.2.4
[quality-tracker]: https://github.com/CHS-Haple/Guiyuan/issues/1206
[search-capture]: https://github.com/CHS-Haple/Guiyuan/pull/2315
[miuix-vulkan]: https://github.com/compose-miuix-ui/miuix/issues/563

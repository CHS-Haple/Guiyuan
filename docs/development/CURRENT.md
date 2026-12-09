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
- **Stable release:** [v1.1.0][stable-release]
  was published on 2026-11-09 with a signed B1822 Release APK. The release tag,
  installed APK and current `main` or `dev` head are separate identities;
  compare their exact commits rather than assuming source equivalence.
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
  and integrated in [#2177](https://github.com/CHS-Haple/Guiyuan/pull/2177);
  this is not exhaustive motion or alternate-host certification.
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
- **Integrated SystemUI work [#1817](https://github.com/CHS-Haple/Guiyuan/pull/1817):**
  retain Home and CC projections in their separate native lifecycles.
  Exact ROM403 source confirms native peer-row underflow, signal exceptions
  and `paddingEnd` ownership. The work-branch retains only the compact steady
  QS_FAKE end reservation;
  the unfolding component envelope now controls visual reveal only and no
  longer writes extra native peer padding. The parallel all-candidate width
  cap and canvas clipping remain removed. Native FAKE host
  width, native FINAL, native alpha/motion and Hot Reload remain OEM-owned.
  The rotated FAKE native capacity lease is reacquired only after settled
  native layout; a virtual motion carrier may exceed the current physical
  host width without relaxing physical slot admission. The signed B1939
  Canary passed the reported landscape-to-portrait first upward-close
  disappearance on the maintainer's device. This does not certify every
  crowded peer, charging/island, slow-close or alternative ROM scenario.
  See the merged PR for exact-source acceptance and validation; dev's
  post-merge CI passed.
- **Network and dual SIM:** native connectivity, subscription identity, radio
  state, tint and resource visibility are authoritative. The accepted
  [dual-SIM work #1205](https://github.com/CHS-Haple/Guiyuan/pull/1205)
  includes a bounded SIM2-default-data activity check; it does not certify
  every SIM switch, VPN transport transition, idle-activity visibility or
  alternate carrier tree. Missing/ambiguous native facts fail native for the
  smallest surface, without resetting saved user preferences.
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

The accepted MIUIX graph is specified in `gradle.properties`. It uses the
published Symbol API, backdrop underlay and mask APIs, and native progressive
blur and popup bounds. The accepted graph includes the published
`aae541d3` snapshot with short-scroll Sheet blur, Monet palette mapping,
surface hierarchy, wide-screen dialog motion, optional overscroll clipping,
backdrop detach guarding, Pager accessibility and Nucleus 3.0.4.
These are upstream-owned presentation changes; no new local renderer, extra
blur ramp or global clipping override is introduced. Signed B2072 received
focused device acceptance in [#2165](https://github.com/CHS-Haple/Guiyuan/pull/2165)
after exact-source CI and signing; the merged tree matches that candidate.
This does not establish exhaustive device or performance certification.

- The pinned MIUIX graph retains the verified native and Glass
  sheet motion,
  Slider/ColorPicker interaction, Squircle rendering, top-bar state and the
  navigation runtime through the matched dependency graph. Search uses
  the public `SearchClearButton`; transformed menus share one settled placement
  and follow upstream's shadowless glass-anchor material transition. The
  diagnostics filter uses Start alignment; other menus keep their existing
  anchors. Only Home's preview sandbox Card uses route-bound Expansion;
  the existing route-owned lease and theme lifecycle are unchanged.
  About title reveal follows the new upstream threshold/tween, not the old
  scroll ramp. Full-screen navigation retains system corners, except in
  multi-window mode. See the
  [integration boundary](../../third_party/miuix-glass/README.md) for optional
  feature decisions. The maintainer accepted signed B1940 from exact source
  `323773127dc532765aacfaa5f38928ca0e1db787` after source/Maven CI and signing
  passed ([#1834](https://github.com/CHS-Haple/Guiyuan/pull/1834#issuecomment-7118485814)).
  This is a focused device acceptance, not exhaustive certification. Integrate
  source without a second distribution Build; the delivered B1940 identity
  remains attached to its original signed work-branch artifact.
- The subsequent overlay update releases touch blocking at the visible exit
  boundary and transfers any closing rebound to the persistent anchor. The
  controlled search uses the matching visible-progress mount gate. Native
  Dialog/Sheet motion and dropdown lifecycle come from the pinned graph;
  local host retirement, submenu and Back ownership stay unchanged. The
  overlay and Sheet changes received focused B1958 acceptance in
  [#1867](https://github.com/CHS-Haple/Guiyuan/pull/1867), followed by source
  promotion in [#1870](https://github.com/CHS-Haple/Guiyuan/pull/1870).
  The public GlassBottomSheet header
  consumes actual current-page scroll offset in the battery scheme deck;
  content padding follows the measured header, with the existing dot rail
  in the fixed header slot. The colour detail editor also opts into the
  progressive header, sharing its request-scoped ScrollState with the header
  and scrollbar; the Back action inherits the upstream scroll-linked material.
  The agreement/colour editor scroll containers consume the supplied padding.
  Agreement sheets also expose their document-scoped ScrollState to the header.
  Dynamic glass fills and modal/overscroll fixes follow upstream defaults.

- The `dev` MIUIX source/dependency graph includes `miuix-material` and
  uses app-local Glass adapters. Do not adopt upstream changes or
  `miuix-glass-android` wholesale based on commit similarity alone. The
  [MIUIX Glass source boundary](../../third_party/miuix-glass/README.md)
  documents the unified Dialog/Sheet/TopBar implementation using published
  MIUIX APIs. Source-matched and published-Maven builds remain independent.
- Glass shape, material, style, shadow and stroke presets reuse the pinned
  upstream Material API. The #479 fused rim/stroke pass is enabled only under
  its upstream shading, width and additive-blend conditions. Published MIUIX
  owns refraction; the local action-bar pipeline retains only the required
  underlay colour blending, and Guiyuan owns its popup, button and Back
  lifecycle boundaries.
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
  including onboarding. All seven app Sheet callers supply actual scroll
  offsets; the wrapper derives header layout and action material from the
  same preference and leaves dim to the native default. Fixed headers use
  native ordinary actions. The card More remains ordinary regardless of the
  setting.
  Eligible scrollable lists feed MIUIX's explicit elastic offset into the bar
  without a second overscroll engine; refresh/Sheet retain their owners.
  Battery Colors uses upstream `GlassCard` defaults inside `GlassBottomSheet`
  and preserves the scheme/editor hierarchy. Navigation-level battery colour
  and performance report Sheets sample the original page backdrop independently,
  using native dim and preserving the local backdrop for owned menus and dialogs.
  The individual surface/background roles remain unchanged. Its custom-scheme More control
  uses upstream `basic.IconButton` without the floating glass shadow.
  Progressive Sheet header Glass actions inherit the scroll-linked material
  and shadow; fixed non-overlay Sheet headers use ordinary actions as in the
  pinned upstream half-sheet example.
- Single-interface migration and battery color controls received focused
  B1952 device acceptance in [#1866](https://github.com/CHS-Haple/Guiyuan/pull/1866);
  the integrated source tree matched that candidate and dev CI passed. This
  does not by itself certify later overlay motion changes.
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
  in the MIUIX Glass source boundary. Focused B1963 device acceptance and
  source-matched CI/signing are recorded in
  [#1871](https://github.com/CHS-Haple/Guiyuan/pull/1871) and
  [#1206](https://github.com/CHS-Haple/Guiyuan/issues/1206#issuecomment-7148377108).
  Lazy indicator estimation and pager transitions remain bounded risks, not
  reasons to add unverified smoothing or timing compensation.
- OOBE permission help uses the public GlassTransformPopup at the Scaffold
  popup host, with one persistent anchor per permission and one selected
  explanation. The native transform owns bounds, material, Back and exit;
  no inline expansion or separate tooltip animation. Required-document cards
  follow native ArrowPreference arrow geometry while keeping their click label.
  Controlled search follows the upstream public dimensions and muted-colour
  contract. Liquid bar content determines its measured height (54 dp minimum);
  the lens and capture layers only occupy those actual bounds. The independent
  action remains 54 dp; existing Liquid optics and input ownership are retained.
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
  owns remaining Codacy/complexity work. Review the **current** findings,
  code paths and CI rather than dated issue exports, and resolve coherent
  batches without changing accepted behavior for cosmetic cleanup.

Historical signed candidates, rejected experiments and release qualification
are available in [Releases](https://github.com/CHS-Haple/Guiyuan/releases),
[CHANGELOG](../../CHANGELOG.md), related PRs/issues, CI and this document's
Git history.
They are not separate current baselines or authorization for old workarounds.

[stable-release]: https://github.com/CHS-Haple/Guiyuan/releases/tag/v1.1.0
[quality-tracker]: https://github.com/CHS-Haple/Guiyuan/issues/1206

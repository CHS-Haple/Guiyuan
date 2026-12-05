# Performance validation

Use independent evidence for work counts, elapsed responsiveness, CPU and energy.
A clean static analysis or high JVM coverage does not establish energy savings.

## Current measurements

The detailed diagnostic export summarizes existing current-SystemUI-session
pipeline.latency events. It reports up to 1024 recent unique trace IDs, observed
sample counts per stage and nearest-rank p50/p95/p99/max (microseconds). Negative
durations and missing/malformed fields are counted separately. The current
SystemUI PID and generation must be established. This is a bounded,
latest-visible-change-only diagnostic sample, not all native events, frame time,
CPU time, an idle-work count or a representative energy measurement. A cap,
log truncation or missing session limits interpretation. General diagnostics
does not run this aggregation; no new runtime observer or sampler is added.

The JVM StatusStateStoreWorkloadTest replays 60,000 duplicate receipts through
the real state writer, checking zero additional snapshot publications and
preservation of subsequent real updates. This is an operation-count invariant,
not a claim about allocation bytes or device CPU. Duplicate mobile signal and
charging-resource receipts now return before copying state.

## On-demand SystemUI resource measurement

The companion app owns a single manual test session. It offers 15, 30 and 60
second windows (default 30). Navigating away does not restart or cancel the
bounded job; cancellation keeps admission closed until RootShell completes
cleanup. Process death loses the in-memory result. No foreground service,
wake lock, permanent Hook, sampling thread or background polling is added.

Two fixed, read-only RootShell commands obtain the exact SystemUI PID,
verify the process name, and read `/proc/<pid>/stat` and aggregate `/proc/stat`.
The existing RootShell transport uses short-lived private temporary capture
files; the test adds no persistent history or automatic report writes.
Both endpoint reads have independent three-second timeouts. Endpoint brackets
use elapsed realtime and uptime; the combined read time may not exceed 5%
of the requested duration. The actual midpoint interval must be within
the requested duration plus two seconds. Observable suspend beyond 250 ms
invalidates a normal screen-on result. These conservative initial timing
budgets are engineering proposals pending target-device verification.

Report CPU ticks converted with `_SC_CLK_TCK`, one-core equivalent CPU time
per actual elapsed interval, all-core CPU time share, approximate RSS
(convert with `_SC_PAGESIZE`) and thread count before/after. Missing clock
rate or page size makes only the affected result unavailable. Reject PID or
start-tick changes and inconsistent CPU counters. Exclude guest columns
already represented in user/nice. Endpoint observations are not atomic;
RSS and thread count are snapshots, not peak or leak measurements.

The user may export only the immutable completed sample through Android's
standard CreateDocument picker. The report is formatted after a user action,
does not trigger another probe, and is written by the existing DiagFiles.write
helper only to the selected URI. It labels the installed app Build but leaves
the actually loaded SystemUI module Build and generation unverified. No
automatic upload, file history or performance ranking is added.

This layer measures the whole process, not Guiyuan-exclusive CPU, memory,
runtime Build, module generation, wakeups, frame latency or battery energy.
Module-specific counters and runtime identity need a separate, generation-
scoped protocol verified against the existing Xposed contract. Do not
label them available or infer them from installed app version. Use external
tracing for AOD, suspend and energy; no automatic diagnosis or score.
The current source candidate still needs exact-head CI and physical-device
validation, including background suspension and Root authorization latency.

## Module-local activity probe (candidate only)

The source candidate adds a deliberately narrow four-counter observer over
existing Guiyuan rendering operations: model evaluations, changed models,
redraw requests and completed draws. These counters are **not** a diagnosis of
redundant rendering or a frame-rate/energy measurement. Repeated redraws can
be legitimate animation, and model changes across Home/Keyguard/CC do not
share a single rendering owner. Preview-only RenderView drawing is excluded.

The recorder is off by default. Its idle hot-path branch checks a nullable
volatile session and does not allocate event records. During one bounded
session it accumulates four AtomicLongArray counters; concurrent observation
at an expiry boundary is approximate, not atomic. A single delayed main
callback ends the session and emits a structured `performance.activitySummary`
event through the existing diagnostic log transport. It is independent of
the detailed diagnostic level and produces no per-event logs.

The existing VisualPrefsOwner remote-preference listener multiplexes one
`performance.activity.request` command key, rather than installing another
listener or hook. The command includes a random session token and absolute
elapsed-realtime deadline. The transport technically persists its last value
until cleared, so the receiver validates strict bounds and ignores expired
requests; it never treats the value as a durable setting. The App-side candidate now issues a UUIDv4 request through the existing
XposedService remote-preference writer, waits for the absolute expiry boundary,
and reads an existing bounded diagnostic snapshot **after** the CPU sample.
A result is accepted only when its request token, current SystemUI PID,
module runtime session marker, expiry bounds and nonnegative counters match.
Missing, truncated, delayed, mismatched or retired summaries remain unavailable,
not zero. The request is cleared in the test job's cleanup; the module's
absolute deadline independently stops counting after an App crash.

The module summary declares its runtime Build, but this is not a source SHA or
a substitute for identifying the installed signed APK at a device checkpoint.
The module counting interval is separate from the whole-SystemUI CPU interval;
the four raw work counters cannot establish Guiyuan-exclusive CPU or battery
savings. Log capture can involve Root work and happens only after sampling.
Hot Reload retires pending counters without publishing a successful result.
A newly bound runtime loader also rejects any outstanding request issued
before the current generation began. This prevents a live remote preference
from resurrecting old collection activity after Hot Reload; an interrupted
test is therefore unavailable rather than partly sampled by a new loader.
The App rejects failed or truncated log captures explicitly and preserves
distinct missing-evidence reasons in both the result UI and the report.
Android Handler expiry callbacks are uptime-based, while requests use
elapsed realtime. If a device sleeps or the main Looper stalls past the
2-second completion grace, module-side counters are discarded and the App
rejects summaries finishing before the requested expiry. No wake lock,
alarm or new background observer is added to force an exact deadline.
End-to-end Xposed transport behavior and real-device accuracy are still
unverified; the combined integration source is not an accepted release.

## User-facing test protocol

The dedicated MIUIX-native **How to test / 测试指引** Section appears before
the Start action. It tells the user to choose exactly one manual screen-on
scenario: (1) **idle**, leaving the display awake without using the status bar,
Control Center or other apps; (2) **interaction**, performing ordinary status
bar and Control Center operations. The App observes but never performs actions.
There is no automatic workload or hidden scenario switch.

While running, the same Section changes to clear immediate instructions,
including automatic completion, safe navigation away from the page, the
selected sample duration and a brief additional read/log-processing interval.
When finished, it directs the user to read or export results and to compare
only matched durations/scenarios. If the session is cancelled, the guide
explains resource cleanup and the next action. No timer loop, new preference,
listener, Service or overhead is added: hints derive solely from the existing
PerformanceState. Screen-off / SystemUI restart must fail closed as before.

## Device comparison protocol

- Compare native-only (module disabled with fresh SystemUI process), an exact
  previously accepted signed Build, and an exact candidate signed Build. Record
  APK hash, source SHA, OS/SystemUI version, process start identity, feature
  settings and diagnostic level. Do not substitute a source commit for an APK.
- Repeat fixed idle Home, lock screen, AOD, screen-off and interactive CC/network/
  charging/Hot Reload workloads. Match refresh rate, brightness, radio,
  temperature, background apps and charging state. Alternate order and report
  raw repeats and median; do not assert a gain smaller than run-to-run noise.
- Measure SystemUI CPU scheduling time with Perfetto and system FrameTimeline;
  separate module-owned work from native proceed() and other modules. Screen-off
  wakeups and hardware energy rails/coulomb counters require device capability
  verification; unavailable readings are not zero. USB charging distorts power.
- Start with deterministic no-op/work-count regression tests before modifying
  presentation. On-device metrics must establish impact; avoid per-frame logs,
  polling, new permanent listeners or timers. Future on-demand CPU/call-count
  samples must be bounded, generation-scoped and disabled by default.
- Treat correctness as a gate: no missed true state changes, native handoff,
  layout readiness, AOD or hot-reload regressions. A draw witness cannot be
  removed merely because its triggering state appears equal.

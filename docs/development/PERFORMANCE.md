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

## On-demand whole-SystemUI CPU probe (source candidate)

The Performance testing screen offers a **manual**, fixed 5-second sample,
reading /proc/<SystemUI PID>/stat and the aggregate /proc/stat at both ends
through the already bounded RootShell transport. The sample is cancelled
when its screen coroutine is disposed. It does not add any SystemUI hook,
callback, persistent listener, preference or background collection.

CPU time share = delta(SystemUI user+kernel ticks) /
delta(all-core CPU ticks excluding duplicated guest columns). A separately
read OS clock rate may convert process ticks to CPU milliseconds; if the
rate cannot be verified, the time field is unavailable rather than guessed.
Compare PID and process start ticks before calculating; reject missing,
negative, decreasing or inconsistent counters. The denominator spans all
logical CPUs, so the percentage is *not* one-core CPU utilization.

This is a **whole SystemUI process** reading (including OEM and other
modules), not a Guiyuan-only attribution. It does not measure battery
energy, screen-off wakeups, frame times or power rails. It is a one-off
observation, not a steady-state energy benchmark. Device Root and /proc
access, positive CPU counters and the measured sampling lifecycle still
require real-device verification before interpreting numbers.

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

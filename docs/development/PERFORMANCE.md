# Performance validation

Use independent evidence for work counts, elapsed responsiveness, CPU and
energy.
A clean static analysis or high JVM coverage does not establish energy savings.

## Current measurements

The detailed diagnostic export summarizes existing current-SystemUI-session
pipeline.latency events. It reports up to 1024 recent unique trace IDs, observed
sample counts per stage and nearest-rank p50/p95/p99/max (microseconds).
Negative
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

The companion app owns a single test session. The selectable protocol
v8 fixed workloads are app-idle (60 s, one or three rounds) and Control Center
over the app (30 s, one round). Historical v4 protocol identities remain
readable. Retired Home protocols remain readable in historical
reports but are not selectable. The test page temporarily keeps its view awake;
leaving the host interrupts observation. Cancellation keeps admission closed
until RootShell completes cleanup. Process death loses an unfinished sample.
Fixed workloads do not use a foreground service. Manual reproduction uses a
user-initiated foreground service only while its session is active. No wake
lock, permanent Hook or periodic CPU polling is added.

Two fixed, read-only RootShell commands obtain the exact SystemUI PID,
verify the process name, and read `/proc/<pid>/stat` and aggregate `/proc/stat`.
The existing RootShell transport uses short-lived private temporary capture
files. The first app-process RootShell use retires abandoned output files
from previous processes; subsequent commands never sweep concurrent captures.
History IO and report generation run outside the measured window.
Both endpoint reads have independent three-second timeouts. Endpoint brackets
use elapsed realtime and uptime; the combined read time may not exceed 5%
of the requested duration. The actual midpoint interval must be within
the requested duration plus two seconds. Manual windows instead validate the
combined endpoint uncertainty against the actual elapsed interval. Observable
suspend beyond 250 ms
invalidates a normal screen-on result. These conservative initial timing
budgets are engineering proposals pending target-device verification.

Report CPU ticks converted with `_SC_CLK_TCK`, one-core equivalent CPU time
per actual elapsed interval, all-core CPU time share, approximate RSS
(convert with `_SC_PAGESIZE`) and thread count before/after. Missing clock
rate or page size makes only the affected result unavailable. Reject PID or
start-tick changes and inconsistent CPU counters. Exclude guest columns
already represented in user/nice. Endpoint observations are not atomic;
RSS and thread count are snapshots, not peak or leak measurements.

The user may export or share immutable terminal test evidence through
Android's CreateDocument picker or system chooser. ReportFiles owns UTF-8
writes and per-kind managed share cleanup, as for diagnostic reports. Keep the
device-accepted MediaStore Downloads transport; new managed shares use a
distinct Guiyuan-Share-* prefix and unique name. Never prune old ambiguous
names or user-owned exports by inference. History keeps the newest records
within both the count and byte limits, preserving committed data if the newest
record alone exceeds capacity. Schema 5
records test-start device metadata, test start/end and report generation time
separately; export never re-runs measurement. Installed app Build is separate
from module-reported runtime Build and generation, which remain unverified
without matching evidence. Exportable terminal evidence is also retained in the
app-private history store (up to 100 records, 4 MiB file limit). It uses one
mutex-serialized snapshot, atomic replacement and immutable captured report
text. Failed reads do not authorize overwriting history. There is no automatic
upload. The terminal and history pages share report export, share and delete
semantics; deletion targets the stored record ID and clears the matching
in-memory last result only after the storage operation succeeds.

This resource layer measures the whole process, not Guiyuan-exclusive CPU,
memory, wakeups, frame latency or battery energy. Module-specific counters
and runtime identity are separate generation-scoped observations, described
below. Never infer runtime identity from the installed app version. Use external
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
volatile session without reading a clock or allocating event records. During
one bounded session it accumulates four AtomicLongArray counters, optional
Control Center visibility receipt/pair evidence, and model/draw timing
aggregates (completed sample count, total and maximum elapsed nanoseconds).
Each path additionally keeps four fixed, exclusive elapsed-time counts:
[0,1), [1,4), [4,8) and [8,infinity) milliseconds. The four counters
are allocated only with the active lease and updated under the existing
timing lock, one bucket increment per completed sample. They are not
frame-time budgets, jank counts or exact percentiles. Optional V1 distribution
fields travel in the existing final summary; malformed or missing distributions
do not discard valid base timing aggregates. The report and existing detail
rows expose the counts without retaining individual samples. Timing uses
System.nanoTime and bounded synchronized accumulators, not per-event
samples. This is elapsed path time, not thread CPU or frame latency; the active
probe's own overhead and concurrent expiry boundary remain uncalibrated.
A single delayed main callback ends the session and emits a structured
`performance.activitySummary` event through existing diagnostic logging. It is
independent of the detailed diagnostic level and produces no per-event logs.

The existing VisualPrefsOwner remote-preference listener multiplexes one
`performance.activity.request` command key, rather than installing another
listener or hook. The command includes a random session token and absolute
elapsed-realtime deadline. Manual V2 requests renew that same token within a
45-second lease every 15 seconds, and send a token-scoped finish command.
Renewals do not reset observations or allow a retired generation to restart.
The transport technically persists its last value
until cleared, so the receiver validates strict bounds and ignores expired
requests; it never treats the value as a durable setting. The App-side
candidate now issues a UUIDv4 request through the existing
XposedService remote-preference writer, waits for the absolute expiry boundary,
and reads token-scoped diagnostic evidence **after** the CPU sample. The
performance reader filters source lines before RootShell's 2 MiB retained-output
limit. It searches the latest eight LSPosed module files in chronological
order, keeping current-PID generation markers, returned lifecycle stages and
the requested token's activity summary. The existing bounded logcat fallback
is scoped to the PID and diagnostic tags when no relevant LSPosed evidence is
available. Clearing the diagnostic page's visible history cannot exclude a
performance request. A result is accepted only when its request token, current
SystemUI PID, module runtime session marker, expiry bounds and nonnegative
counters match. Missing, truncated scoped output, delayed, mismatched or
retired summaries remain unavailable, not zero. Missing lifecycle stages do
not reject a matched summary. The request token is owned before the remote
write, so cancellation during publication also enters the same non-cancellable,
token-matched cleanup.
Uncertain publication is cleared before CPU-only fallback. The request is
cleared in the test job's cleanup; the module's
absolute deadline independently stops counting after an App crash.

The module summary declares its runtime Build, but this is not a source SHA or
a substitute for identifying the installed signed APK at a device checkpoint.
The optional V1 state receipt evidence counts completed calls into the existing
battery, Wi-Fi semantic state and mobile signal store update paths from the
selected live collector callbacks. A nonnull returned snapshot is counted as
a publication; a null result is not proof of wasted work, in particular mobile
presentation refresh still runs. Restore, other state writers, native calls
before collector filtering, and incomplete calls are outside this scope.
The disabled wrapper reads only the active lease before invoking the original
operation. The active lease uses six primitive counters, one bounded
synchronized update after a completed call, and a frozen summary at expiry.
There are no additional native Hook registrations, clocks or per-event logs.
Missing/invalid optional evidence remains unavailable. Active instrumentation
overhead still requires calibration.

The module counting interval is separate from the whole-SystemUI CPU interval;
the report and per-round detail show descriptive operation rates using the
actual observed module interval. Missing or invalid durations do not produce
rates. Neither these rates nor raw work counters identify unnecessary work,
Guiyuan-exclusive CPU or battery savings. Log capture can involve Root work and
happens only after sampling.
Hot Reload retires pending counters without publishing a successful result.
A newly bound runtime loader also rejects any outstanding request issued
before the current generation began. This prevents a live remote preference
from resurrecting old collection activity after Hot Reload; an interrupted
test is therefore unavailable rather than partly sampled by a new loader.
The App rejects failed or truncated **performance-scoped** log captures
explicitly and preserves distinct missing-evidence reasons in both the
result UI and the report. General diagnostic capture and export limits remain
independent.
Android Handler expiry callbacks are uptime-based, while requests use
elapsed realtime. If a device sleeps or the main Looper stalls past the
2-second completion grace, module-side counters are discarded and the App
rejects summaries finishing before the requested expiry. The producer and
reader share the same observation-window rule: the start must precede expiry;
the completion grace cannot authorize a late start. No wake lock,
alarm or new background observer is added to force an exact deadline.
End-to-end Xposed transport behavior and real-device accuracy are still
unverified; the combined integration source is not an accepted release.

## User-facing test protocol

The full-screen preparation page displays an immutable protocol before confirmation.
A separate bounded read of the existing SystemUI endpoint checks access before
the timed workload; a failed check disables confirmation. It is not a sample.
APP-IDLE-60-V8 uses 5 s preparation and 60 s sampling, with a view-owned native
keep-screen-on flag restored on disposal. No system setting is changed.
Control Center uses CC-APP-30-V8: 3 s preparation and 30 s
sampling, with a conservative minimum configured screen timeout of 60 s.
Both active scenarios keep the test page on screen with a view-owned native
keep-screen-on flag. The old HOME-IDLE and CC-30 protocol identifiers remain
readable only for historical evidence. No Home navigation is requested;
a changed configuration still requires fresh confirmation.

A dynamic receiver observes screen-off, charging connect/disconnect, power-save
changes and detectable orientation changes during the bounded job, with
interactive
checks before preparation, before sampling and at the observation boundary.
Protocol v8 retains the existing observation boundary: it closes observation after
the CPU endpoint and, when present,
the entire admissible module completion grace. It records environment endpoints
before diagnostic log reads and exposes a separate result-collection state.
Interference or cancellation during final result collection does not discard
the completed round; during intermediate collection it stops future rounds.
Detected noninteractive state during observation interrupts and discards the
current sample. App-idle also
interrupts on page disposal, Activity pause or observed window focus loss.
The existing app runtime preference listener reports runtime-setting changes
without initializing a session outside the test page. Both controlled modes
interrupt on orientation or runtime configuration changes during observation.
Quick v8 records charging and power-mode events instead of interrupting;
standard mode retains its controlled power inputs. FREE-MANUAL-V7 retains
all four event types. Ordinary thermal, brightness, temperature and refresh
mode changes are recorded at existing endpoints and do not terminate sampling.
Standard tests retain their severe thermal guard at round entry. Missing
endpoint evidence after a completed observation limits statistics; it does not
invalidate that observation. The receiver is
removed in
finally; no permanent listener, wake lock or system setting write. This
is not continuous physical-display, foreground-window or touch validation.
Control Center remains a single-round guided test. The user waits for
sampling, then opens and closes the shade over the test page in five planned
six-second cycles. Native visibility pairs are optional descriptive evidence.
The additional full-range witness requires visibility start, native expansion
fraction at least 0.98, a subsequent fraction at most 0.02, then hidden.
Neither count proves the instructed cadence, actual presented frames or intent.
Cross-record CC comparisons require five pairs and five full-range witnesses
per round, plus the existing nominal window overlap. Historical reports
without the full-range field remain readable but do not establish this
workload. Leaving the Activity (ON_STOP) or task route interrupts active
observation; shade-related focus loss and pause are permitted for the guided
scenario. App-idle retains its
stricter focus/pause rule. Actual shade lifecycle behavior still requires
device verification. The results page is reached when the session completes,
without a launcher transition.
App-idle supports one or
three fixed rounds with a fresh preparation period before each one. Endpoint
settings, app runtime configuration equality, process and observed module
generation are checked; completed rounds survive cancellation/interruption.
A final completed observation is not marked interrupted solely because of an
endpoint or between-round identity mismatch. Single returned observations remain
visible independently of series admission, CPU availability or optional timing
fields. CPU median/range requires a complete matched three-round series;
v8 additionally requires the existing display-mode and temperature comparison
gate. Historical protocols and captured reports retain their original identities.
The dedicated task route retains interrupted/cancelled results and permits a
fresh preflight before retry. Native cumulative progress represents planned
preparation and sample windows, not IO or evidence validity. The sampling
countdown starts after the first CPU read; text and guidance use monotonic time
and update at most once per second while the page is resumed. The MIUIX
indicator reads independent frame-clock state derived from the actual active
phase's monotonic start and deadline. It advances linearly within that window,
does not regress or predict later phases, and stops during inactive phases,
collection, cancellation or when the page is not resumed. Boundary reads and
result collection may extend the estimate; only the session owner declares
completion. The frame-rate drawing adds companion-app rendering work; its
incremental CPU/GPU cost is not measured by the SystemUI process report.
CPU endpoint midpoint timestamps and nominal CPU/module window intersection
are exported; the two windows are explicitly not interchangeable.
Endpoint/event evidence is not continuous observation. The two-record history
comparison checks protocol, device, app configuration fingerprint, recorded
environment endpoints and guided visibility evidence before labeling conditions
as matching. The displayed rates and mean path times remain descriptive;
missing values are not zero. Module relative changes additionally require
nominal CPU/module overlap of at least 95% of the planned sampling duration
in every round of both reports. This is a conservative comparison policy,
not a calibrated accuracy bound; raw values remain visible. Mean timing
changes additionally require the completed timing sample count to equal
the corresponding operation count in every round of both reports. Valid
partial timing means remain descriptive; invalid counts are unavailable.
Guided Control Center CPU relative changes also require this overlap because
visibility receipts support workload comparison. App-idle CPU-only
comparisons retain their existing condition gates. Matching recorded
conditions do not establish identical workloads or measured energy savings.
History comparison additionally requires the nominal default-display mode refresh
rate and battery temperature at all endpoints across both records. A refresh
mode difference or battery-temperature span above 2 °C withholds relative
changes; missing evidence also withholds changes, but raw rounds remain
readable (including older records). The temperature gate is a conservative
engineering proposal, not a calibrated thermal equivalence guarantee.
Display.Mode.refreshRate describes the reported mode, not actual frame cadence.
Read it only at existing condition snapshots, with no display listener,
polling or new permissions. Adaptive changes between endpoints are not
observed. Descriptive observations remain readable when these conditions
differ; controlled round admission does not require thermal or display equality.
Real-device timing and display-mode validation remain outstanding.

## Selected layout and transition call boundaries

The existing owned-work lease now also times the Home anchor layout, shared
Keyguard/AOD anchor layout, CC projection layout, the active CC pre-draw
coordination callback, and CC transition drawable session calls. Completion
includes ordinary early returns. The pre-draw callback remains the existing
listener and the transition drawable keeps its canvas save/restore boundary.
No new Hook, listener, timer, renderer, or state writer is installed. The
inactive path uses the existing nullable session branch. The V2 owned-work
field extends the fixed V1 config/font/inventory groups; old V1 records still
decode without inventing samples for the new paths. Slow-path IDs are appended,
not renumbered. Elapsed durations can include nested work, callback execution
and scheduling; they are not exclusive CPU time, frame durations, or proof of
jank. The detail sheet reuses existing MetricBlock and adaptive MetricTable
with the current MIUIX typography and semantic icons. Exact-head build,
on-device call coverage, and active-probe overhead remain acceptance gates.

## On-demand model change locations

The model-change count can be narrowed to the actual Home, Control Center,
Keyguard or AOD RenderController, and to differing rendered-model fields
(battery, center indicator, network activity, signal, selected data SIM, VPN,
initial model or preview). One changed model may include several fields.
Collection is under
the existing user-requested performance lease, with a fixed matrix of counters,
no new Hook, callback, listener, persistent sampler or per-event log. The
public report retains the complete surface-by-field matrix, and the detail
page displays only surfaces with observed changes and identifies partial
location coverage. Historical reports with no location evidence remain readable.

This locates *which owned presentation path changed* and *what display fields
differed*. It does not identify which native callback started the change,
claim a redundant update, measure independent CC transition drawing, reveal a
source stack or attribute whole-SystemUI CPU/RSS/frame delays to Guiyuan.
Slow model/draw calls at the existing 4 ms retention threshold additionally
carry the owning Home, Control Center, Keyguard or AOD path. Existing generic
slow-path IDs remain readable for historical reports. A BOOTTIME offset and
Linux TID permit offline scheduling correlation without storing per-call stacks.
Diagnosing frame delays still requires separately correlated FrameTimeline and
thread-scheduling evidence, or more specifically scoped instrumentation if a
verified location hypothesis survives.

## Module-first results

The purpose is module performance engineering rather than general SystemUI
monitoring. The existing result card leads with selected module path evidence:
completed timing sample counts, per-path accumulated elapsed time and the
longest observed model/draw call, and
visibility invalidation requests actually skipped by the existing
already-visible guard. Aggregate only complete, same-generation series with
at least 95% nominal CPU/module window overlap in each round; unknown optional
fields remain unavailable and zero samples do not imply zero duration.
SystemUI resources remain supporting detail, not module attribution.
The result and newly generated report use the same pure analysis function.
No arbitrary health score, inferred energy, frame latency or saved CPU time.
A skipped invalidation request does not prove a saved presented frame.
Historical captured report text stays immutable. Subsequent work prioritizes
module-owned path attribution, real production work-count regressions,
calibrated probes, actual frame evidence and startup timing; not yet-measured
capabilities are not exposed as completed test projects.

## Selected state-path evidence (V1)

The existing battery, Wi-Fi and mobile-signal collector-to-store calls now
capture six independent groups, each split by publication outcome. The same
lease and one observation lock hold bounded counts, elapsed totals, maximum,
four timing bands and the first maximum's relative start offset and Java
thread ID. This is a monotonic offset from probe activation, not wall time,
Linux TID, a stack trace, or a frame correlation. The measured store call
includes possible lock wait and excludes the native callback and downstream
presentation. No payload values, per-call logging, extra Hook or listener.
Inactive calls do not read the timing clock. Active overhead still requires
calibration. Count evidence survives missing/invalid optional timing.
The report includes human-readable path/outcome fields and the validated
versioned wire payload; UI only adds an existing semantic detail row.
The 10,000 repeated production-store calls per source regression verifies
unchanged input does not publish a new snapshot; invocation count does not
prove that actual processing is free or that later mobile refresh is redundant.

## Bounded slow-call records (V1)

During the same explicit activity lease, retain at most eight longest completed
calls across the existing model, draw and six selected state-store groups.
4 ms is a capture-selection threshold, not a health or frame deadline.
Count every eligible completed call, export retained and omitted counts, and
never log individual calls. The production host uses Android elapsedRealtimeNanos
(BOOTTIME) and obtains Linux TID only when a slow sample is admitted. All
measured paths use that same elapsed clock in the active lease; suspended time,
scheduling and lock wait can contribute to the duration. Export the BOOTTIME
anchor, relative start, duration, stable path name and TID for external trace
correlation. Do not treat a timestamp overlap as causal attribution. Host tests
may use a relative synthetic clock; unavailable clock/TID evidence stays absent.
No payloads, stacks, per-frame logging, extra Hook or permanent listener.
Eight primitive slots are allocated only during the explicit lease. This is
a global top-eight selection, not a complete event history, and does not cover
native proceed(), failed/incomplete calls or all module code. Actual Android
overhead and correlation against a matching Perfetto trace remain unverified.

## Exploratory screen-on reproduction

FREE-MANUAL-V7 has no planned duration. The user starts recording, reproduces
the issue with the screen on, and returns to Guiyuan to end the test. It does
not require a visible app host. Charging connection, power-mode, orientation
and configuration changes are permitted. The existing bounded observer retains
distinct detected event types through the endpoint boundary, including changes
that revert before the endpoint. Endpoint differences are descriptive, not
capture failures. Screen timeout changes do not invalidate a running free
session while the screen remains interactive. Screen-off and loss of the
capture channel still interrupt observation. Historical FREE-MANUAL-V6 retains
its original interruption policy. The elapsed timer
updates only while the page is resumed and freezes at user completion.
There is no percentage progress, countdown or automatic time limit.

An explicit non-exported special-use foreground service keeps the app process
eligible to run while reproducing outside the app. It starts only after the
user initiates a manual session, provides a system notification, and stops at
terminal cleanup. The app session remains the only control-state owner.
A token-scoped, renewable SystemUI lease expires when the app stops renewing
it. Process death, task removal, connection loss and runtime replacement do
not authorize replay or indefinite module collection. There are no additional
SystemUI hooks or permanent listeners.

A normal finish reads the CPU endpoint, sends the matching module finish
command and accepts only the corresponding actual observation interval.
Cancel discards the unfinished observation and removes its owned request.
No automatic fallback restarts a lost observation. Reports retain actual CPU
and module endpoints and mark manual completion rather than a planned
duration. Historical FREE-SCREEN-ON-60-V5 and v4 records keep their fixed
window semantics. Manual module findings require valid returned evidence,
not a percentage of an invented planned duration; relative comparison remains
disabled for exploratory workloads. Target-device background survival,
long-duration use, early completion, connection loss and process death are
acceptance requirements, not verified results.

## Recent lifecycle timing evidence

Record elapsed BOOTTIME and Linux TID once at returned cold-load and hot-reload
boundaries already executed by the runtime. Cold stages distinguish runtime
binding, compatibility, Home presentation, status icon/host hooks, battery,
network, presentation, control-center and island source installation. Reload
stages distinguish old-generation transfer/retirement, new transfer reading,
hook takeover, binding, source installation and main-thread restoration.
Timing includes any synchronous work/wait within the named call but excludes
its own log publication. Returned does not mean success: existing install,
restore and fallback diagnostics remain authoritative. Exceptions escaping a
boundary have no returned record. No new startup Hook or forced restart.
Retained records from the exact matching runtime generation and Build are
included in performance exports, even if they precede the capture window;
missing stages remain missing. Old-generation records are not joined across
reloads and remain in runtime logs, not inferred from the new-generation report.
This is not app/SystemUI TTID, first-frame timing or a controlled startup test.
The additional low-frequency instrumentation must still be measured on device.

## Selected owned-work timing

The existing active lease also measures four concrete module-owned paths:
visual/feature configuration reads, main-thread font-axis refresh requests
and native inventory tree inspection. Counts, elapsed totals, maximums and
the same validated timing bands are exported per path. Slow calls participate
in the existing bounded slow-event selection with append-only path IDs.
The inventory timing excludes its downstream reporting callback. A returned
call does not imply redundant work; zero samples means no completed call
at the selected boundary during this observation, not proof of no idle
activity. No new tasks, listeners, polling, or clock reads on the disabled
path. These are not a complete Handler/Coroutine/listener ownership audit.

## Selected listener and dispatch receipts

Count successful registration and returned removal calls (and removal failures)
for the existing diagnostic, feature, visual and sandbox preference owners. Count
host/Handler acceptance or rejection at the shared main dispatch site and
font-axis dispatch. These are operation receipts only: removal is not a
verified global live-listener census, acceptance is not execution, and a zero
count does not prove the absence of outstanding tasks. Do not create a
listener, queue wrapper, new task, or periodic poll for measurement. No
operation changes; ordinary removal failures remain owned by the existing
RetirementGate. The probe host additionally retires immediately if its sole
expiry callback cannot be posted. No UI expansion for raw receipts.

## Selected queued callbacks and deadline bounds

Observe existing feature, visual and font-axis callbacks from immediately
before posting until callback entry, separately from entry to normal return.
Queue duration includes the post operation and scheduling delay. Execution
includes existing guards and early returns, not proof of productive work.
Counts may differ when calls throw or cross the observation end. No new
queue or task is scheduled. A disabled probe returns the original Runnable;
an active wrapper retains only the original task, token, path and timestamp,
not the observation arrays. Replaced or expired leases never collect that
callback but do execute it unchanged. This is not a census of pending tasks.
With the Android BOOTTIME clock all observation paths also stop accepting
samples beyond the existing completion grace bound, even if the main
expiry callback is delayed by suspend or a blocked Looper. The completion
record still requires timely expiry and matching token. Host relative clocks
are not interpreted as BOOTTIME. Active-only receipt clock reads and wrapper
costs need physical calibration; inactive paths perform no clock reads.

## Optional system tracing (device validation required)

System tracing is an independent, default-off collection setting available for
application idle, Control Center, and free reproduction. The retired
JANK-TRACE-30 and JANK-TRACE-30-V5 scenario/protocol IDs remain readable;
retrying a retired trace record selects free reproduction with tracing enabled.
The immutable plan retains the trace setting across scenario and mode changes.
A standard test associates a distinct trace receipt with each recorded round.

The optional capture starts before the module request and CPU window, then
requests native finalization at the accepted observation boundary. A rejected
or unavailable tracer does not terminate the base sample. Fixed tests retain
their protocol duration and free reproduction still ends only on user action
or an actual interruption. Trace overhead is recorded as part of the plan;
cross-history relative comparisons are not admitted for traced workloads.
An incomplete or prematurely ended trace does not establish repeatability.

The proposed native transport uses Perfetto's service-owned output_path under
/data/misc/perfetto-traces with write_into_file and a UUID-scoped detach/attach
session. The previously rejected output-FD transport is not reused.
Separate 16/8/4 MiB buffers collect compact scheduling data, FrameTimeline,
and process metadata; periodic drains occur every second. Data sources also
include CPU frequency and gfx/view/input atrace for com.android.systemui.
A 256 MiB file cap and native duration safety bound (fixed sample plus 20 s,
or 10 min for free reproduction) constrain detached sessions independently of
the base test. The report distinguishes sample-end stop, failed final flush,
and unavailable re-attach. Exit 2 is accepted only with Perfetto's re-attach
diagnostic and does not establish the exact native stop cause. The execution
row reports acknowledged startup and finalization, not continuously verified
producer activity. No global process kill is used.

The owner journal records only the generated UUID. Cancellation stops the
owned session and discards staging. If cleanup fails or the process dies,
the next explicitly requested trace attempts to retire that exact owner;
the native bound limits orphan collection. Root and app-private staging files
are removed after readback or failure. Shared files are published through
MediaStore to Download/Guiyuan with pending-write rollback, a byte cap, outer
protobuf framing validation, SHA-256, and cancellation-aware copy. A published
row remains operation-owned until its receipt returns from the IO dispatcher.
Native readback exit status, timeout and bounded stderr are separate from the
stop command. Historical trace receipts remain readable. Raw trace files are
not uploaded or embedded in history. App-private history owns trace retention;
the published file is linked only after the terminal result is committed.
History load, deletion and successful result publication reconcile the files
with retained record references. At most 20 owned traces and 1 GiB are retained,
without calendar expiration; older records are evicted together with their
traces when capacity requires it. Failed history reads never authorize cleanup.
History deletion removes only unreferenced managed traces. Publication,
reconciliation and user copies share one mutex. Exact owner, directory,
generated name and metadata are required; explicit SAF copies and unknown
files are excluded. History receipts are immutable; UI checks current file
presence on entry, resume and cleanup.

Cold and reload binding measurements distinguish diagnostic, feature, visual and
sandbox bind requests. Reload source installation records its existing source
calls separately, in unchanged order, without adding nested aggregate timings.
Each stage measures elapsed return time, including synchronous callbacks and
waiting; the sandbox bind request can post work to main and is not proof of
completed binding. Older aggregate stage names remain readable.

Text report schema 6 reports the merged command output as output, not stderr
or an error, and emits one saved-directory field instead of two path fields.
History serialization and captured report text remain unchanged.

The inspector records observed event and frame spans, producer packet counts,
service markers, positive loss signals and failed flush counts/final outcome.
Session buffer, ftrace and producer packet loss are reported separately from
service-wide discarded chunk/patch and invalid packet counter changes. A
service-wide counter can include earlier or concurrent sessions. Its observed
monotonic delta requires at least two explicit samples and a completed scan;
missing or decreasing observations do not establish a delta. These counters
alone cannot establish loss in the current trace. Ftrace kernel overrun,
commit-overrun and dropped-event counters are compared only for matched
start/end producer-sequence and CPU observations. Reported maxima are observed
per-CPU deltas, not summed across repeated flushes or proof of full CPU coverage.
Slow-flush service events
report possible missing events, not a confirmed packet drop. Existing history
without the new fields remains readable; it is not reclassified retrospectively.
A saved file is not evidence of complete coverage. Report and result UI
distinguish startup failure, file failure, unavailable re-attach, failed flush
and observed loss. Correlation with
Perfetto Trace Processor and actual Root/SELinux/service compatibility,
long-session release, trace coverage, and measurement overhead require target
device validation before release. Do not infer module causation from temporal
overlap alone.

Managed share files are serialized per app process and cleaned only after a
successful same-kind publication. Cleanup limits eligibility to the exact
UUID-suffixed generated filename and rechecks MediaStore owner, location, name,
age and size at deletion. Document-picker exports and legacy ordinary filenames
remain outside that cleanup policy.

## Probe overhead calibration (not yet measured)

Separate two questions. Disabled-path overhead needs an otherwise identical
source build with instrumentation sites removed versus the instrumented
build with no active lease. Verify both signed artifacts and their runtime
identity; changing unrelated optimizations invalidates attribution. Active
overhead needs a same-build crossover in the same process, alternating
probe-off and probe-on windows of the same idle workload (e.g. ABBA then BAAB).
Use matched display mode, brightness, charging, temperature and settings.
Keep the existing CPU endpoints independent of the activity observer.
Do not treat service failure, missing log output, a zero counter, or failure
to deliver a request as proof that the observer was disabled. A future
in-app control needs explicit same-generation passive-window evidence and
cannot combine passive rounds with ordinary module activity summaries.
Exclude preparation, lease delivery and report IO from the CPU window;
record uncertainty and compare raw paired differences and repeat variability
rather than publish an uncalibrated pass/fail threshold. Whole-SystemUI
CPU remains a process-wide observation, not isolated module CPU.
Disabled-path branch counts and allocated counter sizes are structural
evidence only, not measured elapsed cost or battery energy.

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

## First installable candidate acceptance checklist

Record exact APK hash, installed Build, loaded module Build when available,
OS/SystemUI version, locale, display font scale and test protocol. Preserve
the report for any failure; a screenshot alone is not sampling evidence.

| Test | Expected evidence |
| --- | --- |
| App-idle quick and standard | One or three fixed 60 s samples; native keep-screen-on restored; one-second countdown with independent linear progress limited to active resumed timed windows |
| Retired Home protocols | Not selectable; historical protocol identifiers and reports remain readable |
| CC-APP-30 guided, timeout at least 60 s | No launcher transition; five planned cycles over the test page, optional paired native visibility receipts; leaving the host interrupts |
| Screen off, required focus loss, app departure, orientation or runtime setting change in a controlled observation | Current round interrupted; earlier completed rounds retained; reason and retry remain on task page |
| Natural endpoint changes; quick-mode power changes | Observation continues; recorded changes restrict comparison rather than hiding measured values |
| Return during final result collection | Completed observation retained; no new measurement or unexpected screen wake |
| Cancel and immediate retry | One session at a time; request cleanup or bounded expiry; no stale activity accepted |
| Free reproduction | No planned duration; continue across renewal windows; positive timer; End test records actual endpoints; cancel discards; service and notification retire |
| Root denied, missing Xposed service or truncated log | Explicit missing evidence; no fabricated zero counters |
| SystemUI restart / Hot Reload | Changed process or observed generation prevents matched-series aggregation; old request cannot replay |
| Result details, report, dark mode, English and larger fonts | Consistent tri-state endpoint evidence; readable native MIUIX layout; export matches stored data |

These are acceptance requirements, not results. Whole-SystemUI CPU and
module work counts do not establish energy savings; use the independent
device comparison protocol above for that claim.

### Report interaction acceptance

- Use the same report menu action model on terminal results, history rows and
  detail sheets. Export and share remain available for a valid frozen report;
  deletion belongs to a retained record and requires confirmation.
- Check opening and closing from the real button anchor, including a scrolled
  sheet, dark mode, and native fallback. A selection is delivered only after
  dismissal. Exiting or disposing a menu must not replay an action.
- History uses the leading filter slot shared with diagnostics; the trailing
  management menu owns ordering, selection and clear-all. Resetting filters
  preserves ordering. Long-press selects exactly that visible record, retaining
  the collapsing header, keyed list and trailing action slot. The first card
  has 12 dp leading space, and cards have 12 dp side and inter-card spacing.
- Multi-select overlays the upstream floating-toolbar row outside the sampled
  backdrop: 40 dp minimum buttons, 8 dp inner padding and spacing, and native
  press feedback. Compare requires exactly two records, delete at least one.
  Back exits selection before predictive route animation and clears checked IDs.
- Detail deletion waits for sheet dismissal before confirmation. A successful
  terminal deletion retains its presentation until dialog exit and route pop;
  a rejected or failed deletion must not remove the record.
- Diagnostics animated edge scrolling follows the pinned MIUIX ScrollBar
  no-bounce, medium-low stiffness height spring. Immediate clear-history
  repositioning synchronizes the actual endpoint. Test manual takeover and
  another manual scroll after each command, including a short list.
- Settings show the mode row only for app-idle. Single-round scenarios show
  their own sampling scope. Keep the estimated-time row and timer icon stable
  across scenarios. Manual reproduction has no predetermined duration;
  the estimate depends on the reproduction process. Trace selection updates
  the collected plan directly without reading environment settings.
  Preparation uses the shared OOBE permission row and help anchor, with
  check-only success and explicit failure explanations in the help.
- During sampling retain heading, progress card, two-column countdown and
  status region. CC protocol v8 provides five consecutive six-second action
  slots from the actual sampling clock after the user starts the test. No
  additional confirmation pauses or per-slot CPU samples are introduced.
  Slot numbers are instructions, not verified gesture counts. Test preparation
  through terminal, cancellation, retries, narrow/large-font layouts and
  background/resume; timer and toolbar updates must not rebuild the route.
  Verify that the native progress indicator advances continuously within each
  active timed window, freezes outside it, and resynchronizes on resume.
  Compare companion-app CPU/GPU and frame workload separately before claiming
  negligible animation overhead; SystemUI-only measurements cannot establish it.

### Detail presentation

The overview separates the result, module evidence, SystemUI resources,
trace receipt and recorded test/device identity. Per-round details group
state callbacks, path timings and retained lifecycle evidence separately.
MIUIX BasicComponent bottom slots carry aligned values and timing bands;
all titles use the shared semantic icon mapping. Zero completed state-path
calls show a dash rather than a measured zero-duration call. The static
band indicators use verified counts only; no new collection, report schema
or source attribution is introduced. Overview endpoint values appear only
for a single recorded, accepted CPU round. The exported report remains the
full evidence record.

Resident-memory values and fixed binary capacity limits use MiB/GiB (2^20
and 2^30 bytes). Actual file sizes use Android's locale-aware decimal file
size formatter. Exported evidence retains exact byte counts; collection,
retention and buffer limits are unchanged.

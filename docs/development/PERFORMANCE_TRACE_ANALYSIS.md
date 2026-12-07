# Guiyuan Perfetto trace analysis

Use this guide after a performance test with system tracing enabled,
including free reproduction. Historical JANK-TRACE-30 reports are also
supported. This is an offline developer workflow, not an in-app score.
Saving a trace proves only that a bounded, structurally framed binary file
was retained;
it does **not** establish frame coverage, sensor availability, exclusive
module CPU time, or a causal explanation of jank.

## Inputs and integrity

1. Export the immutable Guiyuan performance text report.
2. Locate the separately saved `Guiyuan-Trace-*.perfetto-trace` file in
   `Download/Guiyuan`, as recorded in `traceSavedDirectory`. Removing
   a test record also cleans up its unreferenced managed traces; explicit
   file-picker exports remain. Linked traces do not expire by age.
3. Match the `traceSavedName` and `traceSavedBytes` in the report; for newly
   exported traces also verify `traceSavedSha256`. If absent in older
   reports, mark hash verification unavailable rather than substituting one.
4. Keep the raw trace confidential: it may expose system and other app activity.
   Never upload it automatically or assume a shared trace is anonymized.

Open the file in [Perfetto UI](https://ui.perfetto.dev/) or use a locally
installed [Trace Processor](https://perfetto.dev/docs/analysis/trace-processor).
Do not upload sensitive traces to unrelated third-party viewers.

## Verify the capture before drawing conclusions

In the SQL editor (or with `trace_processor query FILE "SQL"`), check
whether the relevant data sources actually produced records.

**SystemUI actual FrameTimeline:**

```sql
SELECT a.ts, a.dur, a.jank_type, a.on_time_finish,
       a.present_type, a.layer_name, p.name AS process_name
FROM actual_frame_timeline_slice AS a
LEFT JOIN process AS p USING (upid)
WHERE p.name = 'com.android.systemui'
ORDER BY a.ts;
```

If the query returns no rows, do **not** infer that there were no janky
frames. FrameTimeline may be absent, disabled by the ROM, or have no
relevant frames in this capture. The frame deadline is not a fixed 8.33 ms
or 16.67 ms across display modes.

**Recorded SystemUI CPU scheduling:**

```sql
SELECT s.ts, s.dur, s.cpu, t.tid,
       t.name AS thread_name, p.pid, p.name AS process_name
FROM sched AS s
JOIN thread AS t USING (utid)
LEFT JOIN process AS p USING (upid)
WHERE p.name = 'com.android.systemui'
ORDER BY s.ts;
```

A lack of matching `sched` rows is unavailable scheduling evidence,
not zero SystemUI CPU use. These intervals are scheduled **on-CPU**
time, whereas Guiyuan path durations are monotonic **elapsed** time and
may include preemption, sleep, lock waits and nested work.

**Inspect a particular high-cost module event:**

Use a `slowPath=...` row from the text report. It gives the module
path, BOOTTIME start nanoseconds and Linux TID. Replace the placeholders
below with the **verified** PID and TID from the same SystemUI runtime:

```sql
SELECT s.ts, s.dur, s.cpu, t.tid, p.pid
FROM sched AS s
JOIN thread AS t USING (utid)
JOIN process AS p USING (upid)
WHERE p.pid = 12345 AND t.tid = 12346
ORDER BY s.ts;
```

Correlate the scheduling interval with the event's `startBootTimeNs`
(the fifth field in `slowPath`), or calculate it from
`slowPathBootTimeAnchorNs + startOffsetNs`. Use the event's `durationNs`
for the interval length. Check the trace's timestamp clock normalization
and clock-snapshot metadata first; **do not assume** the imported `ts`
clock equals the raw Android BOOTTIME nanoseconds without checking.
Multiple threads or process generations can reuse numeric TIDs.

Inspect `[Selected queued callback timing]`, `[Selected owned work]`,
`[Recent module lifecycle]` and `[Selected listener and dispatch receipts]`
for concrete module execution or ownership evidence. The eight slow-event
rows are the longest retained samples within each round, not a complete
event timeline. Read the eligible, retained and not-retained counts for
that round alongside the events.

## Limits on attribution

- A long module call and a delayed frame at similar times establish a
  **correlation for investigation**, not proof of causality.
- `actual_frame_timeline_slice` reports system/application frame behavior,
  not Guiyuan-exclusive drawn frames.
- A trace conducted in parallel with module probes adds its own overhead.
  Compare controlled builds, process identity, workload and environmental
  conditions before claiming an optimization.
- If the trace fails, the report contains the result status, command exit
  code, truncated/sanitized stderr evidence, and command BOOTTIME envelope.
  Reproduce or inspect those fields before changing the module code.

References: [Perfetto FrameTimeline](https://perfetto.dev/docs/data-sources/frametimeline),
[PerfettoSQL basics](https://perfetto.dev/docs/analysis/perfetto-sql-getting-started),
[Perfetto clock synchronization](https://perfetto.dev/docs/concepts/clock-sync),
[Perfetto CLI](https://perfetto.dev/docs/reference/perfetto-cli).

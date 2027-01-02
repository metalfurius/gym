# Local-only Doze proof: policy preflight and staged execution plan

Status: **policy parser, venue-only runtime and local app-alarm source harness
implemented.** The first actual venue run on exact 3406ad57 reached the read-only
policy parser but rejected on `policy-exceeds-job-budget` before any mutation.
The numeric effective policy was not recorded. The venue-only read-only inspection
is now separate from alarm-duration admission. The second actual venue run on exact b3c8d75b recorded H=3600000ms, Fmin=120000ms,
Fmax=900000ms, but failed `state-field-not-unique` before any mutation.
The exact raw field was not retained. The API36 source has a distinct
BatterySaverStateMachine `mIsPowered` field, so the shared power parser now
requires a unique canonical `Power Manager State` section before `Settings and
Configuration` and only admits the known separate battery-saver field outside.
Unknown or malformed duplicates fail with bounded redacted categories/counts.
The corrected d46716d1 venue run observed actual deep IDLE with matching cmd/power/DIC samples at 0/326/586ms, one acknowledged force and exact restoration; independently verified fixed redacted receipt, artifact 18205403450. It accessed no app/fixture and proved no alarm delivery. The first long-alarm run on exact 373daaf4 (run 52668026813, redacted artifact
18206971881) compiled the local variant and passed its local transport guard,
fixture/original and offline preparation, then failed the single
`startLocalDozeAlarm` instrumentation test with IllegalStateException.
The only recognized frame was AndroidJUnitRunner.onStart:463, which is the
generic TestExecutor call in official runner1.6.2 source. No private registration,
host receipt, normal kill, force-idle, prewake or delivery was proved. Teardown
restored the scoped local device state. The concrete exception subtype is unknown;
the diagnostic-only fixed checkpoints and source-owned framework frame categories
localized the next exact ac86 long run (artifact 18208666429) after the complete
actual body: all 33 checkpoints through exact timer persistence/visible counter,
PendingIntent/AlarmClock/offline/private fixture/dump and Home, then RULE_EXIT.
The one JUnit test still failed with IllegalStateException at the official
Compose1.8.0 AndroidComposeUiTestEnvironment teardown
`ComposeUiTest.android.kt:430`, calling testCoroutineScope.runTest {}.
That proves actual start registration in the body but not accepted test exit,
host normal kill/deep idle/prewake/delivery. The exact ISE subtype and Home
causality are unknown. This does not repair or waive the compact physical
keyboard gate, installed live gate, or shipped-device acceptance.

## Why the short cold-alarm result is not Doze acceptance

The production timer uses `setAlarmClock`. Android 16 deliberately avoids or
exits deep idle near a wake-from-idle alarm. DeviceIdleController compares the
next wake alarm against the **effective** `min_time_to_alarm`; the source default
is 30 minutes, but resource/runtime configuration may differ. AlarmManager also
may pull its idle-until alarm earlier using effective min/max device-idle fuzz.
A real notification after normal process death is still useful evidence, but an
attempted `force-idle` which reports INACTIVE is **not** deep-idle evidence.
Neither an attempted command nor a single screenshot establishes that property.

Primary sources, pinned Android tag `android-16.0.0_r1`:

- [DeviceIdleController](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-16.0.0_r1/apex/jobscheduler/service/java/com/android/server/DeviceIdleController.java):
  default/config/dump of MIN_TIME_TO_ALARM, `isUpcomingAlarmClock`,
  `stepIdleStateLocked`, shell `force-idle`, and actual current-state dump.
  Source blob `41fd4a29cfd1af59c127ad918cf3a7a5b7bd918b`.
- [AlarmManagerService](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-16.0.0_r1/apex/jobscheduler/service/java/com/android/server/alarm/AlarmManagerService.java):
  `adjustIdleUntilTime`, AlarmClock wake flags, effective fuzz constants/dump,
  `Idling until` and `Next wake from idle` records.
  Source blob `44e4999ccf44dd1e7a4bcaf72cf43ca44134a29e`.
- [TimeUtils](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-16.0.0_r1/core/java/android/util/TimeUtils.java):
  exact non-padded positive duration spelling used by those policy dumps.
  Source blob `bff8db13ad142afaaf3c1debc2b34ca16fac96b1`.
- [Official Doze testing](https://developer.android.com/training/monitoring-device-state/doze-standby):
  actual state and user-alarm behavior, not a replacement for raw proof.

These are source-defined supported formats, **not an observed emulator
transcript**. This checkout has no adb, Android SDK, or emulator. Synthetic
fixtures below prove only parsing/rejection behavior. A real device format that
differs must be investigated from private raw evidence, never normalized by
relaxing the parser until it returns a green result.

## Stage A: runnable read-only preflight (this cut)

```sh
python3 -B android/live-qa/test-doze-policy-preflight.py
python3 -B android/live-qa/doze-policy-preflight.py \
  --collect emulator-5554 --budget-seconds 3600 > "$PRIVATE/doze-policy-plan.json"
```

The second command requires **exactly one** connected device, whose serial must
be an emulator, `ro.kernel.qemu=1`, and API 36; identity/SDK/qemu are checked again
after the snapshots. It only uses `adb devices`, `get-serialno`, `getprop` and
`dumpsys deviceidle/alarm`. No app/fixture/Auth access, credentials, Android
setting writes, `root`, alarm scheduling, input, force-idle, network changes or
clock changes. It fails on command errors/stderr, missing/duplicate/unknown
policy formats, disabled deep idle, invalid durations/fuzz order or a budget
that cannot fit. Only a fixed redacted JSON plan is printed: effective numbers,
idle flags, source/normalized-text hashes, proposed duration and explicit **false** Doze and
alarm-delivery proof fields. Raw dumpsys may include unrelated packages/IDs:
never put raw output in the public evidence artifact or echo command failures.

For **private** previously captured inputs:

```sh
python3 -B android/live-qa/doze-policy-preflight.py \
  --policy-files "$PRIVATE/deviceidle.txt" "$PRIVATE/alarm.txt" \
  --budget-seconds 3600
```

Offline output is labelled `offline-unattested-input`; it does not assert device
identity/API/emulator status. It cannot consume credentials and does not infer a
pending alarm or app generation. Even if the input says IDLE, output keeps
`actualDozeProven=false`: no independent PowerManager agreement, observation
interval, receiver, notification or cleanup has been checked.

Proposed rest is `ceil((max(H, Fmax) + 180000)/1000)` seconds, where H is the
actual idle horizon and Fmax the actual maximum fuzz. The 3-minute margin is a
planning allowance, **not an admission waiver**; setup must later verify enough
futurity at force time. A 10-minute setup/cleanup reserve must fit within a
manual-only job budget of at most 100 minutes. The standalone planner keeps
its conservative default of 60 minutes; the long manual job explicitly supplies
its actual remaining budget. Oversized effective policy fails closed: do not
lower system constants to make it fit. H=30 minutes proposes a 33-minute rest,
roughly 43 minutes with the reserve. Actual API36 venue observation on exact
b3c8d75b measured H=60 minutes, Fmin=2 minutes, Fmax=15 minutes. The unchanged
formula therefore proposes a 63-minute rest. A 100-minute manual job retains
600 seconds setup/cleanup and another 60 seconds terminal reserve, so at most
26 minutes may have elapsed before initial planning. This is a true measured
policy, not actual deep-idle or alarm-delivery acceptance.

The separate Stage B manual opt-in workflow job uses the exact same strict
read-only inspection and emulator identity checks before any mutation, but it
does not propose an alarm duration or admit an alarm budget. Stage C still
requires the unchanged strict Stage A planner. Neither adds an automatic per-PR
job nor permits release signing.

## Stage B: disposable venue proof (first run rejected before mutation)

Run Browser Gates on the exact candidate branch with only
`local_doze_venue=true` and every other local/live QA flag explicitly false.
The same-commit venue callee installs no APK and uses no Firebase or account.
The disposable emulator script is also independently runnable as
`GYM_LOCAL_DOZE_VENUE=disposable-api36-only python3 -B android/live-qa/run-doze-venue.py --serial emulator-5554`
after exact source review. It rejects foreign pending wake-from-idle alarms,
requires initial charging/screen-on/unforced state, checks actual independent
DeviceIdle and PowerManager state over two samples >=500ms apart, and restores
tracked battery, screen and idle state even after an uncertain command. A
fixed schema-v2 JSON report includes the actual observed numeric policy
(H, Fmin, Fmax), source/text hashes, read-only emulator/API36 attestation,
`alarmBudgetEvaluated=false`, `alarmBudgetAdmitted=false`, independent state samples and restore result.
Inspection is not an alarm plan, does not propose a timer duration and proves
neither actual deep IDLE nor delivery by itself. Retain the validated inspection
even when later venue admission or restoration fails. A standalone replay
requires this exact closed inspection and the original deep-idle state proof;
the Stage C nested state replay is unchanged. The prior 60-minute budget rejection
implied max(H,Fmax)>47 minutes, not an actual measured H or Fmax.
The later b3c8d75b read-only receipt provides the actual numerical policy above.
A longer alarm job remains separate from venue acceptance.
`python3 -B android/live-qa/test-doze-venue.py` tests deterministic reject and
restore behavior.

A small separate venue check, using no app or account, can establish that this
API36 emulator supports deep idle at all. First collect actual policy and current
state, ensure no upcoming wake-from-idle alarm will prevent admission, and
snapshot battery/screen/force/whitelist settings. On the disposable emulator only,
turn screen off, unplug synthetic battery power, attempt deep idle once, and
require all of:

1. force-idle command exits 0;
2. `cmd deviceidle get deep` reports IDLE;
3. DeviceIdleController dump independently reports actual IDLE;
4. PowerManager reports actual device-idle true.

Record bracketed monotonic times and original command result. Unknown/error or
INACTIVE is a failure, not a reason to loop or use another path. A fixture-free
venue pass proves only venue support, not receiver behavior. Restore the exact
prior synthetic device settings even after failure and record restoration.
Do not whitelist the app, change idle/fuzz constants, use `step`, or present a
forced transition as the natural prewake later required below.

## Stage C: same-generation actual persisted alarm (source harness, not yet executed)

Run separately from compact keyboard QA, on a fresh isolated local variant
`.timerqa` and demo Auth/Firestore transport, with cloud credentials unset and
strict local routes. Standard public GitHub-hosted runner only (no paid runner,
new billing or real cloud signup). The independently reviewed 100-minute
manual-only standard public runner cap is sized for the measured 63-minute rest,
not a new default or ordinary gate. Actual venue PASS remains prerequisite to
launching the long alarm. Exact free runner/quota and review remain prerequisites. Do not copy the
existing live short-alarm run and rename it Doze, and do not reschedule an alarm
after entering IDLE to create a shorter artificial test.

The supplied source harness adds a separate standard-runner reusable workflow
`android-local-doze-alarm.yml` (workflow_call explicit true, 100min, no scheduled
or PR trigger). The existing main-dispatchable Browser Gates now wires the
exclusive `local_doze_alarm=true` selector; all other local/live flags must be
explicitly false. The shell scenario
`long-doze` uses existing strict local demo setup. The seeded duration is a
synthetic-only fixture default; the actual rendered normal-device routine and
rest control receive a real physical UiDevice touch via the dedicated
`LongLocalDozeJourneyTest` owned native accessibility tree and actual Activity
geometry checks. It does not instantiate a Compose test rule or ActivityScenario,
replace a recomposer, start/finish an Activity, or use a virtual clock. Bind the
already normally launched same-PID MainActivity using the public
WindowInspector global decor and ViewTreeLifecycleOwner installed by
ComponentActivity1.10.1 (lifecycle-runtime2.9.0 findViewTreeLifecycleOwner).
Android 16's UiAutomation default flags do not include interactive-window
retrieval; the dedicated long-only test saves all prior flags after its local
venue/PID guard, sets and verifies the exact prior OR
FLAG_RETRIEVE_INTERACTIVE_WINDOWS, and restores/verifies the exact full prior
flags in its enclosing finally even on failure. The original strict unique
owned active-and-focused application window/5s readiness and full geometry
are unchanged. Fixed bounded diagnostic-only flag states and same-snapshot
categorical window facts reveal no raw window IDs, packages, bounds or flags.
Reprove the same window/decor/token/owner/application/resumed/focused geometry
and exact native AccessibilityNodeInfo source/window equality to the actual
platform root. The source-defined unique literal Rutinas, Entrenar and row0
buttons require two fresh stable snapshots, direct action or exact immediate
action parent, no separate nested action and one actual click. If visible
full-fit LazyColumn has no scrollable flag, only an exact unique
collectionInfo(-1,1) ancestor can establish the contained viewport, never a
generic root or swipe. Actual scroll requires a scrollable list and measured
safe lane, bounded at 3 gestures in 5s. Read actual unique visible pinned
counter/measurement/status above that list. Preserve all original persisted
timer, owner/draft, permissions, PNI/AlarmClock, offline/original/private dump
checks and real Home. The actual single Home input is followed by the same
absolute 5s predicate. The pinned UiAutomator2.3.0 currentPackageName nested
idle/root backoff was removed, but exact #256 actual direct active-root
observations still differed from its instrumentation-context launcher
resolution; an accessibility active root alone is not the top-resumed and
focused HOME. Resolve current user0's actual HOME with fixed shell
resolve-activity --components/MATCH_DEFAULT_ONLY and require membership in
query-activities's actual HOME handlers, never a resolver/chooser/fallback or
the app. Within the original 5s, require actual native same PID/decor/no-focus
and non-RESUMED checks before and after the OS proof: exact API36 ATM global
ResumedActivity plus WMS visible-apps default-display focused ActivityRecord,
same resolved HOME component and record identity/task, exact current-focus
WindowState identity linked to its unique visible actual WindowState block
with matching display/task/owner UID and package/ActivityRecord. Its title
alone never establishes ownership. All shell reads are fixed read-only,
bounded in-memory and exit-checked. Android16 UiAutomationConnection
Runtime.exec(String) does not interpret shell operators; public
executeShellCommandRw("sh") supplies stdout/stdin, so only a constant read
script plus explicit exit/RC sentinel is fed to stdin. Both descriptors
close on every result. Public Os.poll bounds pipe readiness by the same
absolute deadline and byte cap; no assertion that a binder call cannot block.
The pre-Home resolution reads have their own bounded 5s read-only allowance;
post-Home all reads/native checks share the original one 5s gate, and late
results fail. Unknown/duplicate/foreign formats fail
closed; no raw dumps, packages or IDs are published. Fixed OS/native
categories and latency buckets remain diagnostic only. No global setting,
extra Home/input, timeout extension, new Activity or host proof change.
The historical Compose start is not a dispatch route.
`run-doze-alarm.py` observes cold real time outside instrumentation; the final
headless inspection and separate owned cleanup attach only to the already
receiver-created process. Android 16 AOSP standard am instrument force-stops
the target at both boundaries. This cut instead launches normal MainActivity
before any timer exists, uses explicit --no-restart, brackets each phase with
the actual same PID, and rejects any mismatch or unsupported runner behavior.
The registration dump is retained privately immediately after UI START,
before HOME/instrumentation exit; host must match both Alarm summary identity
and exact PendingIntent and binder-record identities at every pre-due read.
No Activity launch or app restore is accepted after registration. The direct
binding does not need the ActivityScenario close path that launches its
test EmptyActivity; the host checks the same PID and same registration after
successful ordinary JUnit exit, then normal kill, actual IDLE, prewake, delivery
and cleanup. Existing body/physical/compact gates remain separate.

The long-start diagnostic alone now reports fixed allowlisted checkpoint enums
through API36 `am instrument -w` pretty stream
(`Instrumentation.REPORT_KEY_STREAMRESULT`, AOSP Instrument.java blob
e0d949e04a921457ff8ae05286ce9a85144743ab, status 7781). Best-effort side-channel
failure does not change the actual test. The additional outer diagnostic JUnit wrapper only
wraps the exact long-start method and never manages Activity lifetime;
constructor, direct binder, Before, body and cleanup markers have no values,
messages, credentials, IDs or raw dumps. Fixed
chronological prefix and optional cleanup/rule-exit tail are diagnostic only;
malformed, incomplete or absent markers are not acceptance. Framework frames
are limited to exact owner/source-file pairs and method categories from official
Google Maven runner1.6.2, monitor1.7.2, core1.6.1, junit extension1.2.1 and
Compose ui-test/UI-test-junit4 Android1.8.0 source (BOM2025.04.01). No arbitrary
stack text, exception message, or dynamically named class/method is exported.
This does not change the original physical touch, PID, no-restart lifecycle,
alarm registration, budget, state or final proof gate.
Source-shaped fixture parser tests: `python3 -B android/live-qa/test-doze-alarm.py`.
Before remote execution, both independent reviewers must validate exact source,
fixed evidence, negativity and actual command shapes. The Android SDK is absent
locally, so Kotlin compilation and actual device results are **unverified**.

1. Verify local-only app/build/transport isolation and no prior synthetic
   package. Freeze the fixture owner/capture/generation and settings. Record
   actual `canScheduleExactAlarms` and notification permission; fail if unavailable,
   do not silently test the fallback API as the AlarmClock path.
2. Read H/fuzz/deep-enabled and choose the proposed real duration. Start one real
   rest through normal UI, capture exact elapsed/epoch due, boot, generation,
   duration/running state, and actual pending AlarmClock record with the owned
   component/UID and exact due. Bind an actual PendingIntent identity to that
   generation, not merely a matching package name. Parse AlarmManager's own
   `nowELAPSED` and record time brackets so delta formatting cannot drift into
   another timeline.
3. Immediately before forcing idle, re-read policy and the exact still-pending
   alarm. Require its next-wake-from-idle due to be the owned alarm and later
   than now+H by the bounded setup margin. No earlier unknown/foreign wake alarm,
   policy mutation, clock/boot change, or generation replacement may count.
4. Home/screen off, offline readiness by existing unchanged strict observations,
   synthetic battery unplug, then **normal** `am kill` and proof of process
   absence. Do not force-stop (which can cancel the alarm). Require actual IDLE
   with the Stage-B state agreement, one force attempt and matching
   AlarmManager `Idling until` record. Record actual idle-until target and
   effective fuzz, not a command-success boolean alone.
5. Keep screen off; low-frequency read-only monotonic observation. Stream
   filtered Android events continuously from before normal kill, with a known
   prior exact MainActivity process-start marker using only the source-defined
   activity/top-activity/next-activity/next-top-activity hosting labels,
   bounded private output and no assumed
   33-minute ring retention. All owned events must match the pinned API36
   fields. Preserve
   evidence of actual IDLE followed by **natural alarm-related prewake** before
   the same due. A final non-IDLE snapshot alone cannot distinguish maintenance,
   motion or earlier alarms. Actual source-defined transition reason and owned
   AlarmManager records must agree. Maintenance or an unknown transition does
   not prove prewake: preserve evidence and fail/label inconclusive unless a
   later exact alarm-driven transition is positively proved. Do not call
   `unforce`, `step`, wake screen, change time or reschedule during this interval.
6. Require same-generation exact receiver/notification42 once, actual post-time
   no earlier than due and at most 5 seconds late, process absent until the
   allowed delivery window and observed after alarm. API36 am_proc_start must
   be exactly one user-0 broadcast for the full RestAlarmReceiver component,
   with the new observed PID and owned UID; notification_enqueue must be the
   same UID/PID, new app-provided id42 with null tag and user 0, after the exact
   owned wake. The host then brackets a no-restart read-only inspection before
   the separate scoped discard; no alert loss or duplicate qualifies. Persisted owner/capture/
   generation/boot/duration unchanged, and no repeated alert. Pair wall-time
   delivery with monotonic brackets and detect clock changes.
7. Clean only the owned local synthetic fixture, restore network/display/battery/
   idle flags and local reverse ports and remove only those disposable APKs.
   Verify cleanup even when a phase fails. Private raw records stay private;
   publish only accepted fixed-schema redacted receipts plus source/artifact
   provenance. Stage B records fixed before/idle/restored DIC, command, power
   and battery snapshots, with replayed stable interval. Stage C records
   the effective H/fuzz, relative monotonic/RTC timeline, last observed idle
   target, natural alarm-reason event and relative wake, receiver and enqueue
   deltas. Replay rejects changed policy/boot/clock, foreign/replaced alarm,
   early process, missing/duplicate event, wrong cause, IDLE reentry after the
   proved natural prewake or failed restoration. Exact API36 cmd notification
   list validates absence after discard even when the OS has zero active
   records; a dump without its conditional list header is not mistaken for
   an empty/failed command.
   Absolute timestamps, UID, PID, generation, private hashes and dump text
   remain private. Actual app activeNetwork=null is bracketed at start and
   final inspection; shell airplane/WiFi setting checks between are not a
   claim of uninterrupted physical radio isolation. The private original job
   window records actual job-start epoch, paired plan wall and monotonic
   readings, initial remaining budget (rounded down), fixed 100-minute cap
   and 60-second terminal reserve. The exact immutable budget is used in each
   repeated policy plan for the one already-admitted alarm. The same original
   window, not a renewed allowance, bounds start, host, post-inspection and
   cleanup; actual remaining is conservatively bounded by both clocks. Reject
   clock drift, future/expired windows, plan/window mismatch or insufficient
   actual remaining due plus four-minute post/restore allowance. Only the
   long instrumentation phases get host timeouts derived from the same
   remaining window; ordinary and physical flows are unchanged. Public host
   replay includes the numeric original budget, planned duration and relative
   remaining allowances, never absolute host clock anchors. Report unsupported formats separately; never dump raw data to
   public logs as a fallback.

Separate event-format preflight, not a long-alarm substitute: after the
existing fixture-free actual venue force/IDLE/restore passes and its receipt
replays, the same restored API36 disposable emulator may run a bounded
read-only comparison of the exact old logcat epoch dump/continuous capture
and explicit threadtime+epoch dump/continuous capture. AOSP16 logprint
formats decimal epoch seconds with width19, three-digit milliseconds,
minimum width5 PID/TID and threadtime priority/tag. Pinned AOSP16 r1
logcat.cpp SHA256 9b2ae4d65e2fe6e690ceb1574f128ca0ea4b9c74e4d72f5f35d2d90c2239316c
confirms the exact initial events divider and epoch-only's possible inherited
base format; explicit threadtime avoids that base default. One exact initial
events buffer divider is allowed; complete unknown/foreign/invalid rows, time
regression, overflow, interrupted streams, missing ordered prefix or ring
rotation fail closed. Exact ordered multiplicities, including identical
records, must survive the round of captures; only new appended suffix is
permitted. Only an explicitly counted incomplete final stream fragment is
not evidence. Raw rows stay in bounded memory, are discarded, and the
separate fixed structural receipt reports canonical versus legacy parser
compatibility without identities/timestamps/bodies. No new mutation,
APK/account, log clear, event injection, app kill, owned event/body,
Doze/alarm delivery or real-account proof; the long parser is untouched
until actual format evidence is separately reviewed.

Short actual start-marker admission after actual event-format #261:
all four modes were canonical (63/64/64/65 records, one exact initial header
each, ordered prefixes, zero legacy accepted, zero unknown/partial; no app).
Use exact canonical AOSP16 epoch width19/3ms/PID,TID min-width5, selected
priority/tag and single-line arrays for the long parser, explicit threadtime
plus epoch in both dump and continuous stream, never guess legacy padding
or skip unknown complete rows. Keep historical legacy regex frozen in the
format preflight as the old comparator. Preserve exact existing owned wake,
process/UID/PID/component, notification and timing/continuity predicates.
Before a new long delivery run, separately select only
local_doze_start_probe, using the same guarded local workflow, actual
63-minute-policy alarm duration/budget, installed real native start/Home
and owned persisted registration. Observe exact normal Activity launch
marker in live stream, compare exact ordered complete stream→dump→stream
prefixes including multiplicity under existing 15s marker budget, reprove
same alarm/PID/boot/clean device/offline/progress note and no later owned
process/wake/alert. Stop before any sleep/unplug/kill/force. Probe-only
private full draft/routine/auth snapshot supports separately guarded
same-initial-PID no-restart cancellation while the exact owned rest is
running/scheduled/unnotified/unexpired and ample future, exact untagged41
progress channel/no42, original fixture/routine/queue preserved. Discard only
that owned capture, exact defaults restored, independent host exact
generation/notification absence and same PID/boot/offline and original peer
hash. Failed admission still attempts only this safe scoped cleanup; failure
remains red, standard EXIT uninstall never substitutes for cancellation.
Dedicated receipt, no actual delivery/Doze claim and no long run until
actual probe success with two judges.

With H>=30 minutes there is **no shorter equivalent** proof of that same alarm's
actual IDLE-to-prewake-to-delivery without changing the environment or schedule.
Run it once alongside other work if needed. No test clock, system policy edit,
forced early transition, synthetic pass booleans or current short-alarm result
can substitute. If the long test cannot be run, retain the legitimate cold
notification pass and explicitly mark Doze unproven; do not infer an app defect.

## Actual ordinary cold alarm baseline after long aggregate rejection

Run #267 reached independently observed deep IDLE, natural prewake and same
generation notification, but its original aggregate event-order/identity gate
rejected before persisted postdelivery inspection. The exact failed clause was
not present in that red receipt. Preserve that rejection, never infer a cause.

AOSP Android 16 r1 `AlarmManagerService.java` blob
`44e4999ccf44dd1e7a4bcaf72cf43ca44134a29e`, lines 2724–2731 sets
`FLAG_WAKE_FROM_IDLE` for every actual AlarmClock; lines 4204–4206 emit the
same owned wake event even when `mPendingIdleUntil` is null (bit 0).
A separate explicit `local_cold_alarm_qa` route can therefore exercise the
original canonical wake → receiver process → app enqueue → notification
aggregate without spending 63 minutes. It uses a genuine 180-second synthetic
default and the existing actual owned physical rest/regular Home flow,
exact pending identity, continuous canonical events, one ordinary background
kill and observed process absence, immutable boot/clock/policy, and sampled
unchanged ACTIVE/plugged/awake venue. No screen, battery, idle, clock or
stay-awake override; natural venue changes fail closed. Only exactly one
owned wake with bit 0 is admissible. It then uses the original unchanged
aggregate, actual same receiver PID/notification, persisted inspection
without restart and scoped cleanup/original peer proof. The short route has
separate fixed receipts and local-only mode; its observed ordinary cold
delivery is never natural prewake/Doze/long delivery or release evidence.

For a rejected aggregate, the same exact parsed snapshot now emits a fixed
diagnostic: counts capped at two, offsets relative to due (finite range or
explicit out-of-range category), every original clause flag, PID equivalences
and closed hosting/component categories. No raw identifiers, tag, package,
timestamps, arguments or event lines. A passing long receipt retains the old
schema and exact original aggregate and admission. No short result can waive
or certify the long gate. No dispatch of another full long run is implied.

### Strict one-millisecond wall-label compatibility (ordinary cold only)

Actual #275 ordinary cold run rejected the original aggregate solely because
the owned WakeFromIdle event wall label was −1 ms relative to the registered
RTC deadline. Receiver +10 ms, enqueue/notification +407 ms; all other
aggregate clauses were true. Its 45 paired timeline samples had RTC minus
registered-elapsed relative offsets only −1/0, with actual pre/post samples
(−282/−282 and +990/+991 ms). This is compatible with integer clock conversion
and event timestamp reporting, not proof of constant offset. #275 did not
publish the exact registered-versus-app elapsed offset or persisted inspection,
so it remains red.

Pinned AOSP16 r1 `AlarmManagerService.java` blob
`44e4999ccf44dd1e7a4bcaf72cf43ca44134a29e` lines 1331–1335 converts RTC using
sequential integral wall then elapsed reads; `LazyAlarmStore.java` blob
`020b510269f8e5c9af3de756931e836028956cb3` removes only alarms with
getWhenElapsed ≤ nowElapsed before the exact owned wake event
(AlarmManagerService 4184–4206). For a stable continuous wall/elapsed offset,
the sequential floors imply at most a one-ms earlier wall label. The actual
elapsed scheduler admission, not an assumed constant offset, is decisive.

The long route does not compare labels any more. It reads the same owned wake
with the nanoseconds logd stored, moves it to the boot clock with the kernel's
own offset (`/proc/timer_list`, one value on every CPU, unchanged from before
the kill until after the alert) and requires it at or after `whenElapsed`, the
scheduler's own admission, with no tolerance. Its wall label may then read −1;
it is kept signed and has to follow from the two exact numbers.

Of the routes that compare labels, only the ordinary 180-second local cold
route may admit raw exactly −1 after
the original aggregate rejects **solely** its wake-at/after-RTC clause, with
unchanged exact same-generation registration and registered elapsed ≥ actual
app elapsed due (relative 0..100 ms, prior source bound), canonical owned bit0
and every other original identity/order/time condition, including receiver,
enqueue and note wall times nonnegative. Every sampled relative offset is −1
or 0; the nearest actual absent/identity-pre and present-post samples bracket
the event and include a −1 offset. Existing exact boot, monotonic chronology,
ACTIVE and offline evidence remains mandatory. Preserve signed −1, explicit
source-compatible category and closed derived proof; no label normalization,
no tolerance for −2 or another mismatch. Unknown/negative registration offset
or missing bracket stays red. Post-inspection replays the private host proof,
rechecks exact same wake/process/enqueue, PID and exact positive note timestamp,
and requires actual persisted measurement ≥180 seconds; scoped cleanup requires
the closed successful inspection marker and the existing original checks.
The ordinary nonnegative path and full long aggregate/replay remain unchanged.
This is not a Doze/prewake or release substitute and not a retroactive #275 pass.

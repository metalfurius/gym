# Crono workout visual Cut 1: isolated candidate

This is a local, unintegrated presentation change on the exact PR135 base
`5e01cea3515ee6ba09013bf1bffdd98576ed02b9`. It is not an APK, release,
functional timer acceptance, installed screenshot or Pixel claim. Home is a
separate cut and remains untouched here. The original native, local timer,
live account, cross-client, physical-device and two identical-head review gates
remain mandatory. No backend, wire format, permission, notification, account,
version, signing or web/PWA asset changes belong to this cut.

## Implemented boundary

- A neutral Mode/Load summary opens the same two original Choice controls.
  Disclosure never imports previous values or edits data. The summary wraps
  naturally; its target is at least 48dp. The explicit previous-values action
  remains visible and secondary. Its existing overwrite behavior is not fixed
  or silently changed as part of styling.
- The top independent rest slot and original viewport-anchor code remain in
  place. A 3dp rail replaces the 38dp arc, recovering horizontal room for the
  numeric counter. Width measurement reserves the full `1440:00`, including
  native fractional-pixel width; the largest supported fitting style is used.
  Ordinary/compact layouts retain two 48dp controls on the same numeric row;
  large text wraps the control layout rather than truncating the time.
- The existing monotonic `RestReading` still drives both clocks. The status
  text, measured caption, explicit row action, operation fences and menu
  semantics are unchanged. Completion uses a restrained border, icon and
  label, not a panel inversion. The existing measured time continues beyond
  zero remaining, accurately preserving overrun. An additional explicit
  overrun string is deferred: introducing one only at expiry would change
  the compact row height and could shift the anchored viewport. No measured
  time is concealed or replaced by a new timer.
- Active series receives a quiet divider/label/border accent; entered kg/reps
  use up to 28sp monospaced type, retaining the original 24sp where actual
  measured width of a normal decimal plus field padding does not fit.
  Selection is responsive to layout, never to typed digits. No set completion,
  auto-fill or undo was added.
- Keyboard/inset handling is deliberately unchanged. A proposed extra IME
  padding was removed after independent review because the Scaffold already
  reserves inner insets; without installed bounds it could duplicate bottom
  reservation. The corrected functional base must first prove real keyboard
  reachability, and this cut must revalidate it. No fixed-height cap,
  focus/keyboard policy, or maximum-line truncation was added.
- Palette B is unchanged in light and dark. No new animation, haptic,
  dependency or notification is added; unsafe event feedback was omitted
  rather than introducing a reduced-motion exception or a second clock.

## Baseline inspected before editing

The exact source above was compared with the actual synthetic installed
PR135 artifact `18126739128`, run `52480040717`, not with a mockup:

- `native-live-qa-timer-normal-probe-running.png`, 1080x1920,
  SHA-256 `faed02b0241c1e30f9d98c814f2b2f0f3d8b25c689d109591dbe2f35bf183d7d`.
- `native-live-qa-timer-running.png`, 320x640,
  SHA-256 `bee5a31abdcbd87fecb314265e43f4669831824d4c0ad977d293e8f998d83ae0`.

They show the original large outlined variant buttons, repeated accented row,
small arc+time pin, and scrolling form. They predate this source delta. No new
render is presented as installed evidence. Measurements of recovered space in
component tests are source-equivalent baselines, not a physical-device result.

## Tests added, not waived

`CronoCut1VisualTest` uses the actual Compose components, native Robolectric
rendering and immutable synthetic readings. It adds:

1. At 411dp/100%, at least 40dp recovered from the two original Choice rows;
   disclosure alone invokes no data callbacks, and the original two explicit
   selections dispatch only their corresponding callbacks.
2. At 320dp/150%, ES/EN and dark/light: real summary text and targets, original
   choices, unchanged whole persisted synthetic capture when opening/closing
   disclosure or menus, and only the two exact original mode/load mutations
   when selected. Existing entered kg/reps and all unrelated draft values
   are preserved. No explicit previous-values action is invoked by disclosure.
3. All digits of `1440:00`, no overflow/ellipsis, visible 48dp action targets,
   ES/EN and light/dark at 411/100%, 320/150%, 320/200%; honest control wrapping
   at 200% rather than font-scale clamping.
4. Actual production pin and row in the same component layout at 320dp/150%
   in both languages/themes: equal visible remaining values, true measured
   captions, stable complete pin/row/action bounds and 48dp controls through
   comparable countdown/pause/fulfilled/overrun samples. Unclipped bounds
   must equal actual visible bounds, not merely a stable clipped rectangle.
   At zero remaining,
   measured time still increases. Changing a reading invokes no actions.
   Each unchanged explicit row/top/menu action dispatches only its corresponding
   operation. These injected readings are not actual runtime clock evidence.

Existing `CronoTrainingTest`, `CronoNormalTrainingTest`, timer/owner/anchor
unit tests and `NativeRealTimerJourneyTest` are not edited, replaced, skipped
or weakened. Component cases do not establish an actual IME, running clock,
alarm, Activity/lock restoration, durable draft or web synchronization.

## Required before integration

First prove the corrected functional timer base with installed 320dp/150%
keyboard: focused field and active time both fully visible/editable, last
field and Save reachable with a normal gesture. Rebase this isolated cut onto
that accepted base, repeat the exact same normal/compact flow and compare
screenshots/bounds. Include common decimal and long field values (visible
normal entry and fully editable long input), long titles, 24h target,
ES/EN, dark/light, 200%
wrapping, five distinct timer samples, pause/restart/expiry/overrun, lock/resume,
invalid-save refusal, valid offline save, reconnect and web readback. Keep
owner isolation, next-only default and prior measured values intact. Two
independent reviews must bind the same final source/runtime artifacts before
any publication or signing.

Local tool availability and executed checks are reported by the executor,
not invented here. The cloud checkout has no configured Android SDK/ADB or
cached Gradle distribution; the wrapper download failed. Until a real SDK
build runs, the new Compose cases are authored but unexecuted. The resulting
source therefore remains a frozen local candidate, not integration-ready.

### Failed early diagnostic follow-up

The first ordinary preview compiled both Kotlin tasks but failed 3/4 Cut1
cases. The measured caption overflow at 411dp/100% ES light is addressed
with full width, retaining the exact caption, style and timer. Two other
failures were fixture readiness before geometry. All four cases remain in
four concrete classes, each with its own physical DB and worker, main-thread
raw/VM readiness, same five-second deadline and due-only Main drain. See
TESTING-PLAN.md for the failed run. No successful rerun is claimed.

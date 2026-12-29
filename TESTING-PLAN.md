# Testing policy and executed checks

Updated November 27, 2026. This is the continuing policy after the expired March–May stabilization cycle.
The executable contract is [package.json](package.json), [jest.config.js](jest.config.js),
[eslint.config.mjs](eslint.config.mjs) and the linked workflows. Use Node 22.13 or newer on the Node 22 line
(CI installs the latest 22 patch) and `npm ci` from the lockfile. Node 24 is also supported by the toolchain.

## Command to CI mapping

| Local command/check | Executed CI location | Enforcement |
| --- | --- | --- |
| `npm run lint:ratchet` | [Lint / ESLint](.github/workflows/lint.yml) | Zero errors and zero warnings across authored JS/CJS/MJS |
| `npm run test:app` | [Tests / Run Tests](.github/workflows/test.yml) | Errors-only lint, then the app journeys in jsdom/Firebase mocks |
| `npm run test:app:offline` | Tests / Run Tests | Dedicated recovery/retry subset must pass |
| `npm run test:no-skips` | Tests / Run Tests | Rejects `.skip`, `xit` and `xdescribe` |
| `npm run test:coverage:gate` | Tests / Run Tests | Full Jest suite, then permanent statement floor of 70% |
| `npm run release:check` (`build:check`) | Tests / Run Tests; [Version Metadata](.github/workflows/version-bump.yml) for matching PR paths; [Create Release](.github/workflows/release.yml) | Coherent revision, cached-asset hashes and two deterministic builds |
| `npm run test:e2e:upgrade` | Tests / Run Tests, normal and 1,000 ms delayed bootstrap | Real isolated Chromium two-release fixture with update, exact workout, offline/reconnect and hashes |
| `npm run test:e2e:canonical-transport` | Tests / Run Tests | Canonical network body despite an active worker; bounded owned-browser cleanup |
| Firefox upgrade, numeric in both browsers, Chromium counting | [Browser Gates](.github/workflows/browser-gates.yml), eight Linux/Windows jobs on every PR/push and ordinary/manual browser run | Real assertions, pinned browser archives, negative runner and evidence artifacts; only the exact native-only opt-in dispatch omits the duplicate matrix as not applicable |
| `node scripts/live-sync-qa.mjs --validate-run ...` / `--live ...` | Browser Gates, separate explicit manual/branch/boolean opt-in Ubuntu B job; paired Windows A run by root | [47-phase real Firebase protocol](docs/live-sync-qa.md); clean identical SHA/calendar and both complete artifacts required; separate from eight fixture jobs |
| CodeQL | [CodeQL](.github/workflows/codeql.yml) | Hosted security analysis; there is no equivalent npm script |
| Native Kotlin contracts, Robolectric, Firestore interoperability, Android lint and APK builds | [Android native](.github/workflows/android.yml); commands in [android/README.md](android/README.md) | Real local rules engine and existing JS editor; no production/device acceptance inferred |
| Explicit native real-service and installed-release QA | Manual tier in [android/README.md](android/README.md); opt-in `android_native_qa` in Browser Gates calls [installed Android QA](.github/workflows/android-live-qa.yml) | Dedicated synthetic accounts only; normal PR/push does not run production writes. Installed API 36, real Firebase, 0.1→0.1.4 candidate update, compact and normal light/dark ES/EN chrome, Crono editable inputs, actual rest gauge and offline alarms; Pixel Android 17 remains a separate gate |
| `tests/unit/browser-gates-workflow.test.js` | Tests / Run Tests | Evaluates the actual native-only expression over all 160 boolean/event/ref combinations; exact matrix/steps, native callable, permissions, other manual gates and false defaults remain pinned |
| `npm run format:check` | [Format Check](.github/workflows/format-check.yml) | Advisory: workflow reports warnings without failing for formatting differences |

Browser environment variables, installation, timeouts and artifact commands are in
[browser-quality-gates.md](docs/browser-quality-gates.md). Repository rules must require the intended contexts;
listing a workflow here does not configure branch protection. Codecov retains `fail_ci_if_error: false`.
JUnit annotations retain `fail-on-error: false` and the fork guard; a missing report still uses the upstream
`fail-on-empty: true` default. Neither reporting step replaces the blocking test/coverage exit codes.

## Permanent coverage floor

Jest requires **at least 70% global statements and lines**. `npm run test:coverage` runs that full suite and
writes `coverage/coverage-summary.json`, LCOV, HTML and JUnit. It does not run the separate no-skips, lint or
browser gates. `npm run coverage:gate` only validates an existing summary's statement percentage: it does not
prove the tests passed or that a report is fresh. Use `npm run test:coverage:gate` to run tests first and check
their freshly generated summary only on success. Expired dates and `COVERAGE_GATE_DATE` cannot lower the floor.
Branch and function coverage are reported; no extra branch/function threshold is claimed.

`npm run test:all` combines the zero-warning ratchet, no-skips and full gated coverage suite. That suite
includes unit and integration/app/offline tests. It does not install dependencies, regenerate a release,
run real browsers or replace hosted CodeQL. Run the dedicated app/offline commands too when reproducing CI.

## Review and release candidates

Keep meaningful regressions for changed behavior, including account ownership, offline replay and date
boundaries where relevant. A failed gate blocks a merge candidate; resolve it before resuming feature merges.
Do not add skipped tests, lower thresholds or disable a rule to hide failures. Formatting is advisory, so avoid
unrelated repository-wide rewrites.

Follow the [release contract](docs/commit-versioning.md) for cached-asset changes. A metadata mismatch is a
failure until the final generated contract is committed and rechecked, even for behavior-neutral JS changes.
Preserve dated evidence as historical evidence and pin fresh CI/manual results to the exact reviewed SHA.
Roadmap implementations require the [two-judge protocol](docs/roadmap/README.md); older-head approvals do not
approve a changed candidate.

Jest uses Firebase mocks and local DOM/synthetic protocol fixtures; browser smokes use loopback fixtures.
Neither proves live cross-account/device sync, production delivery or physical iOS behavior. The separately
opted-in paired Firebase runner requires actual Windows/Ubuntu accounts/SDK/UI evidence on the final reviewed
SHA; authoring checks are not LIVE results. It preserves the last-page Quick Log sentinel and adds four distinct
capture/details/suggestion checks, latest-strength deletion/fallback, and measured online HTTP overlap with
one applied/one conflict receipt. Its measurement limits are explicit in the linked protocol.
QA-05 and objective 4 remain open until the actual Safari
and installed Home Screen PWA scenarios in the [objective plan](docs/roadmap/04-maintenance-quality.md) pass.


## Taskify delivery-request regression (2026-12-25)

The fixed Tasks delivery path is tooling-only; no Gym runtime/version change is required. Alongside
all existing gates, the hosted full Jest suite runs `tests/unit/taskify-delivery-request.test.js`.
Its focused command is:

```sh
npm test -- tests/unit/taskify-delivery-request.test.js tests/unit/taskify-release-delivery.test.js tests/unit/production-cache-delivery.test.js tests/unit/github-pages-deployment.test.js --runInBand
```

The new cases validate the fixed request schema, exact current-main binding, independent cron
resolution, explicit manual revision, failure propagation, and the actual workflow's main/path filters,
job/checkout/target/delivery-mode expressions. Explicit push is purge-and-verify even if its sampled
edge is fresh; cron alone is read-first. The release-delivery fixture asserts fixed-target mutation
before the first sweep, two post-purge sweeps, expected-revision/Pages/deployment guards, and no policy
write on a superseded release. Existing regressions retain full asset/query verification, two coherent
sweeps, scheduled skipped mutation when its sample is current, and fail-closed transport/superseded
behavior. These are synthetic tests, not evidence that GitHub emitted a production event or that a
Cloudflare token worked. Publication acceptance still needs the main-only run artifact bound to its
control/target SHAs, confirmed fixed rule/purge for reviewed release handoff, and independent canonical
readback; a single runner's fresh edge sample cannot establish cross-edge freshness. Installed Android
and already-open-client updating remain separate, unverified gates.


### Native Crono acceptance

- Keep the previous 57 native tests and all five installed release phases; the
  compact Home Resume action must remain exposed while the ordinary offline
  notice is active, without hiding it or scrolling to reach Resume.
- `CronoStyleTest` checks the real two-scheme text/control contrast and bounded
  remaining-time fraction. `CronoTrainingTest` and `CronoNormalTrainingTest`
  exercise the same real numeric fields, durable typed values, one real rest-dialog confirmation and pause/resume/cancel through physical Compose touches
  at 320 dp / 150% in ES/dark and normal width in EN/light, respectively; finite manual frames only in the synthetic modal/timer tests, with real UI state, touch bounds, dialog closure, full single-line native counter layout and disk/VM checks.
  The Android unit-test gate runs one JVM per class, sequentially, retaining all prior 61
  cases still required; it isolates classes against the observed previous-Application leakage
  without dropping any assertion or filtering either rendering configuration.
  For the observed shown EN dialog pending layout, use Compose's public
  test-only pending measure/placement method once per real modal mutation
  (open, physical focus, edit, IME close), only if pending on the same attached
  actual measured root; require cleared layout before each unchanged semantic gate.
- Installed QA checks the preserved 70 kg bodyweight *separately* from 12,5 kg
  and 8 reps, actual label/field bounds, physical input focus, actual temporary local edits and exact restoration, and
  a true remaining-time indicator in the existing second rest. Collect both
  compact/default field screenshots and one real running-rest screenshot.
  All pre-existing upgrade, alarm, launcher, sync, web edit and cleanup gates
  remain required, with their original timing limits. The additional real
  EN/light phase follows the original saved offline/online session, before
  the unchanged web readback/edit/cleanup. It must exercise real Train, numeric
  inputs, 45-second dialog, timer/gauge with fully displayed active-row counter
  layout, pause/resume/cancel and discard on a
  distinct, unsaved synthetic capture; restore local settings/network, verify
  exact prior session, pending queue and frozen fields, and emit four actual
  screenshots plus the successful receipt. The compact workout and EN numeric
  fields screenshots must follow real Android accessibility/window visibility,
  a committed actual hardware frame, and rechecked same captured workout;
  for fields, the input-method window must be absent as well as insets hidden.
  Both screenshots require visual review of the full actual PNG, not inference
  from a semantic tree. The ordinary EN/light test remains
  required; the diagnostic does not bypass that failing gate. No inferred
  physical Pixel acceptance or stable personal signing.

### Native normal-flow rest acceptance (candidate code 5)

A real alarm receipt alone is not a visible ticking counter test. The same
installed, isolated API 36 account must exercise the ordinary **three distinct
sets** from real typed fields and row taps, with no scroll-to-countdown, direct
default start, a fixed screen slot and same-generation visible active row.
At 320 dp / 150% verify the longest supported counter (1440:00 layout) in
both pinned and actually visible active row, with measured full one-line text,
no native width overflow, stable reserved row width when digits shorten,
accessible controls and actual workout frames. The Compose-test layout
invocation cancels its preparatory timer and leaves the same exact unsent
synthetic capture. A new instrumentation process uses a normal Activity
without a Compose testing recomposer/virtual clock; the same capture is
resumed with physical controls. Sample one actual platform accessibility
tree for both real texts every
~250 ms versus independently observed Android elapsedRealtime bounds: at least
five distinct remaining seconds, no upward jump, no unexplained >1.5 s plateau,
and row + pinned readings agree within 1 s. Pause with the same row, observe
stable remaining/measurement for at least 2.2 real seconds, resume that rest,
observe zero remaining while actual measurement advances, and one observed
notification within the existing ≤5 s target. Change the default without
altering the active generation; next set uses it automatically. Verify previous
measured rows, unrelated removal, explicit override, real keyboard/lock/
ordinary launcher return, and a refused invalid save leaving active timer and
unsubmitted draft intact. A successful actual save includes exact three
measured rows. The existing same-account web peer reads its frozen hash; only
the new synthetic capture is then removed through the existing native durable
queue, after a proven new process checks the default survived. Independent web
absence and original saved intent are required. The original six installed
logical phases still run; the new multi-set gate has three invocations:
layout/capture preparation, normal real-clock workout/save and exact cleanup
after web readback (seven logical phases, nine invocations). Restore display/preferences and preserve original
120/60 s alarm gates and web edit/readback. Failure does not qualify as v1.0.

Unit regressions cover one monotonic reading and no display writes, exact
generation/owner/capture actions, legacy-duration seed and A→B→A local default,
unrelated/refused removal, refused input/outbox/clear rollback, fresh one-second start expiring before registration, same-boot timely overdue
reopen recovery with lost OS alarm, stale late/boot/update suppression, and
valid start replacing a dangling foreign/capture without measuring it. The existing cold/warm
alarm checks are still required. API 36 synthetic evidence does not substitute
for physical Pixel normal training, longer lock/Doze, permissions or personal
signed update verification.

### Diagnóstico Android del cronómetro en servicios locales

La variante opt-in `timerLocalQa` del paquete independiente `.timerqa`
permite iterar el flujo con los emuladores oficiales demo Auth y Firestore,
reglas intactas, usuario realmente emitido por Auth local y reloj Android real.
No toca los endpoints ni los datos de cuentas de producción. Sus tres pruebas
visuales y temporales (layout compacto, ventana normal y compacta), guardas de
URI y transporte local, guardado/lectura/borrado de la sesión adicional y
restauración no sustituyen las fases release históricas/servicio real. El
transporte local rechaza conexiones cuando Android no tiene activeNetwork;
no se presenta como demostración física de radio. Los APK ordinarios carecen
de clases/configuración/rutas locales. El gate release real íntegro, ambas
revisiones independientes, CI ordinario y verificación de dispositivo final
siguen siendo requisitos. Véase `android/VALIDATION.md` para evidencia exacta
por etapa y límites (no se trata de una APK de entrega).

### Mantener a la vista la serie que inició el descanso

En el diagnóstico real normal/compacto, una sola pulsación física de
START debe insertar el pin y conservar visible el mismo botón activo sin
arrastre del arnés. Compacto320/150 prueba desplazamiento positivo que
habría recortado la fila al insertar el nuevo panel; la corrección es el
mínimo overflow+4dp, medida contra la posición real y el viewport
sin cambios de ancho/borde inferior. Normal/interior no debe desplazarse
si ya cabe. Pruebas puras rechazan movimiento previo del usuario,
layout/viewport ambiguo, fila inicialmente recortada, acción fallida,
otro owner/captura/generación o descanso no elegible; ningún anclaje
persiste, ni se arma por restauración o ticks. Después de la geometría se
mantienen las mismas muestras reales, pausa/expiración/series/guardado,
lectura posterior y limpieza del fixture. El ajuste visual no es prueba
de sincronización ni aceptación Pixel.

El anclaje no depende como clave de recomposición de una altura mutable:
la solicitud de generación exacta espera su propia medición real y no
sobrevive invalidación/cambio de instancia. La regresión local exige
traza no omitida de consumo único, frame reanudado y movimiento real
mínimo medido (o ningún movimiento si ya cabe), además de la misma
geometría sin arrastre posterior a la pulsación. El test puro distingue
medición ausente/obsoleta, positiva exacta, invalidación y nuevo callback
del mismo tamaño; no sustituye el recorrido real.

### Additive focused local default diagnostic (2026-12-28)

The separate additive `android-focused-default-qa.yml` is scoped to the same-repository draft PR135,
exact approved branch and base. It checks actual merge parents and exact reviewed-head tree provenance.
Its own job/artifact name cannot satisfy the integrated timer gate. The existing PR local workflow
remains unchanged. Each future PR135 head update triggers both diagnostics until a separately reviewed
lifecycle change removes the focused workflow; it does not replace or cancel integrated acceptance. `GYM_LOCAL_TIMER_SCENARIO=default-focused` prepares a distinct
unsent synthetic capture, then real Activity/UIAutomator physical taps/input start 12/12/10 rests with
exact monotonic measured handoffs. Only this focused default-confirm control waits for an exact own
modal label/action/window and fresh matching snapshots stable at least 200ms, within the original
five-second deadline including the one physical tap. Default must still be12 before confirmation;
setting10 must preserve the active timeline and apply next only. Natural due delivery is not frozen.
A force-stopped new process reads exact default/draft before guarded synthetic snapshot restoration.
This is NOT a normal-kill, integrated compact, live-service, upgrade or physical-device result. Original
integrated methods, runner default, validators, automatic workflow and release gates remain mandatory.
One focused run is evidence only for this named scenario; failure stops, with no blind retries.

The local accessibility-navigation **default-save only** diagnostic binds the actual Compose modal's
accessibility window to its unique own-process, attached, shown, focused non-Activity global root.
Its own nonnull root IME insets and the actual IME window must agree within the original five-second
keyboard phase. Already-clear means zero Back keys; otherwise exactly one successful genuine
`KEYCODE_BACK` injection, with no retry/fallback. Before and after, exact title/input, owner/capture/auth
generation and persisted/VM timer timeline remain guarded. Missing dialog mapping/insets is unknown,
not clear. Focused confirm uses this dialog root rather than Activity insets; its original stable-control
predicate/deadline/tap stays intact. The original integrated physical Confirm path is unchanged.
Passive post-confirm observations independently distinguish modal absence from owned/focused state,
DB/VM default10, busy/error presence, lifecycle, exact app roots and timer continuity. Bounded changed
samples always retain the last sample, with null for unavailable readings and no raw account/tree/error
content. They do not replace the original success predicates or extend their deadlines. Override45,
original live/normal paths, workflows, validators and release/physical-device gates remain unchanged.
No new successful run, product-fault cause, signed APK or release is established by these diagnostics.


The local-only offline diagnostic additionally retains a safe, closed-schema observation
of the existing sequential `AUTH_FORCE_TOKEN` and `REPOSITORY_REFRESH` attempts before
the original compound assertion. The latter names a repository operation, not a proven
Firestore wire request. Its fixed result category, allowlisted status/RPC or null, elapsed
time, connection-open deltas, network absence and scope continuity are diagnostic only.
The runner stages and schema-validates this observation privately before publishing
it in evidence and checking instrumentation success, including a red result. A pass
requires the validated receipt; the original success model and restore path remain
unchanged. The schema self-test rejects duplicate keys, raw-text/unknown fields and unsafe values.
Focused default-button readiness carries passive per-clause facts with their exact
owned accessibility snapshot: ancestor/occlusion/focus/containment/density/minimum size.
Timing is recorded separately from bounded first/changed/last deduplication. Five-second budgets, exact assertions,
stable fresh identity and one actual tap are preserved. No extra accessibility query,
retry, fallback, product change or acceptance of pending live/physical gates is implied.

The isolated offline setup waits for 500 ms of matching **sampled** airplane-on,
exact shell-reported WiFi-disabled and active-network-absent state. Any failed
clause restarts only that stability window, never the original absolute 30-second
deadline. Sample reads and sleep are charged to that deadline, including a slow
read crossing it; no successful sample at/after it is accepted. WiFi pipe polling
uses only the remaining deadline, closes on every path, and rejects errors or
output above 16 KiB before parsing. Airplane/network are sampled after that read;
no raw shell output is persisted. A single fixed script runs in `sh` via the API 31+
UiAutomation stdin/stdout API (not implicit shell metacharacters), and adds a
success-only final marker. The parser accepts exactly the two disabled-state lines
from [AOSP printStatus](https://android.googlesource.com/platform/packages/modules/Wifi/+/e95e363187359ce94906ceb88218bf5eaf802293/service/java/com/android/server/wifi/WifiShellCommand.java)
and that complete unique terminal marker; unknown/OEM/error/partial output fails
closed. Both descriptors close on all paths. No app permissions are added.
This readiness correction adds no network toggles, operation retries or timeout
extensions. The same two calls, exception checks, zero-open/current-owner
postconditions, online restoration and later UI gates remain unchanged.
`bash android/live-qa/verify-local-offline-readiness.sh` exercises the exact
instrumentation helper's parser, 499/500 ms boundary, all three reset clauses,
late/slow samples, deadline and capped sleep without an emulator. The shared local
runner requires it before any device mutation. Neither sampled setup nor this
self-test demonstrates product acceptance or a physical-device fix.

A separate actual Compose dialog does not have to expose an accessibility
`ACTION_DISMISS` ancestor. For the local-only focused default and integrated
override confirmation diagnostics, that formerly impossible ancestor assertion
is replaced by a mandatory actual separate process-native dialog binding, not
an omitted check or fallback: the unique attached, shown, focused, non-Activity
global View and its unchanged window token are tied to the same active and
focused accessibility application window through the public Compose
`DialogWindowProvider.window.decorView` identity. Exactly one provider, one
mode-specific title, editable value, exact confirm and Cancel controls must
belong to the same contained root. Higher windows and dismissible siblings
cannot intercept, and the confirm control remains at least 48 dp. The old
ancestor fact is passive only. Bound View/token, bounds, paths, owner, generation,
capture, routine, default and raw/VM timeline are checked on each pre/fresh/final
snapshot; after 200 ms of stable matching geometry, at most one actual tap
occurs within the original absolute five-second budget. No raw title, path,
token or hierarchy enters the diagnostic receipt. The bound modal IME path
requires the two actual IME signals on that same root before/after any single
Back key; the already-successful integrated default and all original physical
and live paths retain their previous control path. The integrated override
still verifies actual timer replacement (set 3, 45 s, new generation), default
10 unchanged, lock/launcher, invalid save, valid save and web/cleanup. The
focused default still verifies actual next-only 10 s, preserved prior measured
rests and process persistence. The local runner requires deterministic exact
admission negative cases and strict mode-specific actual tap/IME receipts,
without relaxing the remaining original gates or claiming physical acceptance.

The local focused-default input phase keeps its original single physical field
tap and strict title, numeric field=12, confirm, Cancel, path, full target
geometry (including 48 dp), unique native Compose provider/root/token/window
and fresh pre-tap checks with both actual IME signals clear in the original
five-second tap budget. No generic active-window editable fallback is used.
After the tap only the **non-coordinate** shown-IME phase is different.
The same already-proven provider/window/root/token and exact unique focused,
visible, enabled editable path/value must positively intersect its owned
native/accessibility/window geometry with no higher foreign window or unrelated
dismissible sibling. The accessibility root itself MUST still be entirely
contained in the owned native decor and application window: only the field's
non-coordinate geometry is phase-relaxed. The positively identified active IME window is separately
bound; its window rectangle is diagnostic, not assumed equal to the keyboard's
painted viewport. Its current rectangle may
differ from the pre-IME rectangle and need not be wholly contained or 48 dp.
The pre-proven non-action title, confirm and Cancel need not be visible or
exported while the IME clips them; if exported, exact unique semantic paths,
all nonempty payload channels and roles must agree with the pre-tap proof.
Only the same known literal may move between text and description; changed
hints, newly contradictory or duplicated channels, duplicate marker nodes,
new passive-label actions or changed editable/scrollable/dismissible roles
(including a distinct action container) fail closed. Hidden controls need not
retain visible/clickable geometry. No absent marker can supply a locator or input target. The exact
current field, geometry, provider and both actual shown IME signals/identity
must satisfy the existing 200 ms stable path/rect observation within the
original absolute five-second focus budget. Scope remains mandatory before
and after observation. After fresh scope/context re-observation the actual
same live editable is refreshed and all final node clauses are checked before
one ACTION_SET_TEXT enters 10, without another tap or input retry. The original
five-second readback requires the same freshly rebound actual field/path,
exact 10, same native provider/root/token/window, actual same IME ID, semantic
context and scope, not an unrelated editable or stale rectangle. The strict
original clear-IME confirmation geometry, dismissal, next set and process
persistence gates remain unchanged.

After the local integrated 45-second override and actual lock/launcher timer
continuity assertion, the ordinary restored keyboard is checked before the
unchanged invalid-input reveal. The current resumed Activity decor/token/window
is bound (not a token captured before lock), along with the exact third-row
reps=10 and load=14 in raw and VM state, owner/capture/default=10, same timeline
and actual input receipts previously validated by the original field actions.
The read-only post-return field resolver accepts only an exact literal on the
editable parent or its unique immediate passive child: no guessed field,
coordinate, scroll or text action. Reps must be actually visible/enabled in a
positive intersection with the owned root/window/list, and uniquely focused
when IME is shown. The actual accessibility root remains fully contained in
the current native Activity decor and application window; any dismissible
workout overlay intersecting the reps field disqualifies it, even an ancestor. A clipped passive reps child needs actual same-parent
identity and intersecting label geometry or the previously verified exact
physical field path. Load must be uniquely present semantically with exact
14 and matching raw/VM values, but may itself be clipped/non-visible. Neither
full 48dp containment nor equal parent/label geometry is required for this
non-coordinate keyboard observation. Fresh read-only actual package/window
node and parent/label identities are checked, then root/token and exact paths
must remain consistent through the armed observation and post-collapse;
no raw paths or old rectangles are reused as targets. Two actual signals
must agree: a unique visible IME window and non-null owned decor IME insets.
After final database/VM scope reads, fresh field/root and both IME signals
(including the same IME window identity) are observed immediately before a
single genuine Back if both are shown; both clear admits no Back. Unknown,
discordance, foreign interception or ambiguous semantic field fails closed.
The same five-second budget includes natural read-only post-key settling:
no second key, and the same semantic fields/current root and both signals
clear must be proven. The original reveal clock and actual physical 48dp
target geometry for 501, real reopening of IME, invalid refusal, valid
offline save, synchronization, web readback and cleanup remain unchanged.
The local runner requires deterministic phase-specific admission negatives
and strict success receipts. Failure receipts distinguish raw field and
semantic marker counts, visibility, geometry, actual node identity, owner,
raw/VM timeline and IME predicates. Only fixed booleans/counts/timing and
bounded known labels enter reports, never raw text, paths or tokens. This
is local-only user-input QA, not production focus policy or physical-device
acceptance.


**One scoped follow-up after actual IME evidence (local fixture only).**
In focused DEFAULT_SAVE while the bound real IME is shown, a higher
non-bound-IME window whose bounding rectangle intersects the field is
never exempted by its type, package, focus or relation. Android API 30+
public actual `AccessibilityWindowInfo.getRegionInScreen(Region)` may
prove the bounding box was conservative: the freshly observed own window,
bound IME and complete bounding-overlap window set must match the actual
tree snapshot by ID/type/layer/bounds; every such higher actual window
must have a nonempty region with the same bounding rect and be positively
disjoint from the field intersection. Unknown, empty, changed or
intersecting regions fail closed. The same proof is freshly obtained
before the sole SET_TEXT and exact readback, not reused from an earlier
poll. Failure/success receipts are closed and bounded (at most eight
blocker classifications), recording type/layer-above, active/focused,
root-present and own-package booleans, actual direct parent/child relation
booleans when available, identity/bounds and region facts without raw IDs,
package names, arbitrary strings, foreign trees or raw regions. Strict
pre-tap, post-IME-clear confirmation and all other higher-window guards
remain unchanged.

The integrated local alternate alone replaces the one invalid-501
third-load reveal immediately after the positively verified post-return
IME dismissal. The former page overshot a known top-clipped field. Reuse
the current actual resumed Activity root/window/token and exact third-load
semantic path from that proof, same owner/capture/routine/generation, raw
AND VM row 14/10, default 10, continuous 45-second timer, both IME signals
clear and actual unique field/list with nominal >=48dp, full horizontal
and root geometry. Natural full field fits with zero reveal actions and
fresh stable geometry. Otherwise only a positive, top-only vertical clip
may be corrected, within the original absolute five-second/seven-slot
reveal. After two fresh observations stable >=200ms, choose one real
interior finger-down drag of measured 48–64dp, strictly exceeding the
runtime top deficit including 4dp margin plus actual scaled touch slop,
and no greater than opposite slack. Use actual current system gesture
insets, list/root/decor bounds, padded non-action endpoints and entire
path free of higher windows/dismissible overlays. Before action rebind
same native root and measured current field/list/lane/scope and both IME
signals; no page, SHOW_ON_SCREEN, second drag, fallback or extra clock.
After the one slow actual drag, read-only fresh same-field/list/root
observations must prove correct signed progression without disappearance,
regression or opposite crossing, then full >=48dp containment and the
same geometry stable >=200ms with current scope. The dedicated closed
receipt requires exactly one localPhysicalRevealCount only if this
specific real drag was injected, otherwise zero; ordinary physical tap,
real SET_TEXT501/IME reopening, invalid refusal, valid save, sync, web
readback/cleanup and every other local page, normal, compact and physical
live gate are unchanged.

### Isolated Crono workout visual Cut 1

The [local Cut 1 boundary and baseline](docs/crono-workout-cut1-local.md)
adds actual Compose component regressions in `CronoCut1VisualTest`: compact
editable Mode/Load disclosure without implicit mutations (exact persisted
synthetic capture preserved on toggle, only the selected variant changed),
full maximum-time digits, 48dp targets, ES/EN dark/light 411/100%, 320/150%
and honest 320/200% wrapping, equal actual component pin/row readouts, stable
comparable pin/row/action geometry through expiry, increasing measured time
and explicit unchanged rest actions. No keyboard/inset policy is changed;
extra overrun text is deferred rather than introduce an expiry-only reflow.
Those synthetic component cases supplement rather than replace the existing
normal/compact training, viewport anchor, timer, owner, IME and saved-workout
gates. Integration waits for the corrected base's real installed keyboard
precondition, then rebase, screenshot/bounds comparison, normal last-field/Save
reachability, exact-source CI and two independent final-head reviews. A source
modifier or component test is not evidence of real keyboard, clock continuity,
physical Pixel, live-account or cross-client acceptance. No visual release or
new APK is claimed by a local candidate.


### Native Home clarity: second visual cut (local candidate)

The Home-only cut extracts its read-only presentation into `ui/HomeScreen.kt`;
`GymApp` still supplies the same Start/Resume, Quick Log and History actions.
The same hero contains the action, persistent sync context and actual draft
routine name. Action/status precede the unbounded name, so a long user name
cannot move them down. Names and messages are not capped or ellipsized. The
current global snackbar policy remains unchanged: automatic versus manual
failure provenance is not available in `state.message`, so text matching must
not silently suppress a manual sync failure. Conflict/dependency/blocked queues
retain an explicit review-in-Settings notice, icon and border, without changing
queue state. Ordinary pending counts and local-only data context remain. An
incomplete history receives its own label even alongside pending changes; a
complete cached observation is not represented as proof of current freshness.

`CronoHomePresentationTest` covers zero/partial/full and invalid-target progress,
localized counts, incomplete/complete cached observations and every existing
attention status. The weekly track has no stock end stop-dot and draws no fill
at exactly zero; confirmed sessions remain the only source of the existing
metrics. Singular saved-workout copy and a truthful empty-week line use ES/EN.
The latter refers to available confirmed records for both completeness states,
not the absence of workouts on the current server. Month/streak are
quiet secondary readouts, stacked for compact/large text. There is no new
animation, timer, data source or sync behavior.

`CronoHomeTest` is authored for the actual MainActivity with the existing
isolated loopback-only fixture, at 320 dp/150%, 411 dp/100% and 320 dp/200%,
in ES/EN and both themes. It compares unchanged action/status geometry after
replacing a short routine name with a long real draft name; uses **unclipped**
layout bounds for first-viewport action/status at the normal/150% targets;
checks complete text layout, no zero-progress fill, complete/incomplete data
with the same outstanding conflict and an unsuppressed synthetic manual failure
message through the actual global snackbar. Re-evaluates full action and
persistent status layout bounds with the nonempty dismissible overlay present
and rejects intersections in the normal/150% targets. The fixture awaits the
actual known routine in the asynchronous model before starting, and a real
Resume touch preserves the exact draft and queue.
At 200% text wraps honestly and the notice remains reachable by ordinary
vertical scrolling rather than font reduction. Existing five-destination,
48 dp chrome, offline notice + exposed Resume and timer journeys stay required.

Focused authoring command (does not replace the complete native gate):

```sh
cd android
./gradlew testDebugUnitTest --tests es.codeoverdose.gym.CronoHomePresentationTest \
  --tests es.codeoverdose.gym.CronoHomeTest --console=plain
```

Local implementation checks are not installed or physical evidence. Compilation,
Robolectric/rendered geometry, actual screenshots, integrated installed flow and
two exact-head reviews are still required before accepting this visual cut.
It must be rebased/revalidated after the accepted functional APK and first
workout visual cut, not merged into their stale source or reported as delivered.

### Early isolated visual preview follow-up (not acceptance)

Diagnostic-only source `6036677f3132b437576437c35dadc7a7e6f5c5bc`, tree
`80dca173f5f8c0e1425532b0329690f8ba63d278`, run `52510941995`, artifact
`18140786345`, compiled production/debug unit Kotlin. Its 89 tests had six
failures: Cut1 maximum-time measured caption overflowed in the first
411dp/100% ES light case; two Cut1 cases timed out in fixture readiness, and
three Home cases timed out in fixture preparation before geometry. Original
77 tests, the first Cut1 disclosure case and Home presentation 5/5 passed.
No lint or APK was reached; no undiscovered geometry failure is inferred.

Cut1 gives the measured caption full native panel width with unchanged text,
typography, honest wrapping and timer. The no-overflow assertion includes
actual matrix/line metrics. Each cut owns its physically unique synthetic
DB and verifies exact application, owner/generation, routine, raw/VM draft,
queue, confirmed history and completeness on main. Home separately asserts
the exact original conflict and draft after the fixture writes. The already-due
Main drain from the passing training journey is reused in the original
five-second Compose wait; no future Android Looper time, longer timeout or
fallback success. Each case has one concrete class under existing
one-JVM-per-class policy. Only the fixture's own helper closes at Application
termination; the CloseGuard warning alone did not prove a production issue.

All twelve new and original native/installed/live/physical gates remain.
Focused filters: `--tests 'es.codeoverdose.gym.CronoCut1*Test'` and
`--tests 'es.codeoverdose.gym.CronoHome*Test'`; neither substitutes the full
ordinary native gate. The correction is unexecuted, local-only, no publication.

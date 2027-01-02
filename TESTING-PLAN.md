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
Exact focused artifact 18156587151 at 78dfcf2f, SHA256
d5f5545be4898e472d243539adc9d872327954b49919695efa1357ae7b5ee5ee:
the actual default field/confirm and three direct starts passed, then
the original Cancel and raw/VM timer-null wait returned. The following
combined owner/original/routines/queue/unsent predicate failed at the
unseparated check; no per-clause cause is established. Only this
focused local Cancel now folds that exact compound into the SAME
already-existing five-second real wait. Before the unchanged two
physical Options/Cancel actions bind the actual native Activity
decor/token/window; at the original final Cancel tap bind the actual
owned dropdown popup identity, not an assumed modal. Pinned Compose
UI Android 1.8.0 AndroidPopup.android.kt 824–827 uses application
subpanel and parent applicationWindowToken, 770–772 removes its actual
view on dismiss, 955 provides public isPopupLayout. After the native
binding callback re-prove the same actual settled Cancel label/action/
window geometry and owner, including the final same native popup,
before the exact original dropdown readiness deadline. Capture the
measurement lower timestamp only after that final strict physical
admission, immediately before the sole real Cancel press. Only the same
owned native popup/Activity focus closure may settle read-only; require
actual window/root existence, no competing foreign focus, known
ownership and actual clear IME. Same owner/generation/capture/session,
original session and routine hashes, empty queue, default10, exact
known rows and unsent draft are hard every sample. RestTimer.kt
204–206 CANCEL saves only its own measured row and clears the timer
atomically; 136–140 preserves the rest of the draft, and GymViewModel
publishRestMutation publishes raw draft/rest/default. Require the
actual unchanged pre-cancel draft or exact third timed measurement
only, bounded by the actual original Cancel tap/current same-boot
third timeline. Raw and VM timer may only be that exact third or null,
never revert after null; freeze the actual raw saved draft after the
transition. Separate actual timer and raw persisted rest.active-null
observations must bracket the fresh raw draft before it can freeze;
a malformed non-null persisted value never passes as a null timer.
An expected third-to-null change between independent reads can settle,
but neither raw nor VM may revert after observed null. A complete
raw null bracket must contain the canonical actual final measurement,
never a stale pre-cancel value unless that value is itself the exact
measured result. RestTimer.kt 287–303 can separately save an expiry
measurement without clearing the third timer. Only the positively
observed same exact due timer, actual persisted notified/unscheduled
state and bound id42 due alert with exact measured draft establish one
prior expiry draft; otherwise a changed draft with the third timer
still present fails. Once a DISTINCT expiry draft is proved, raw
cannot return to the pre-cancel draft; any surviving actual/persisted
third timer must remain notified and unscheduled or become null (the
first proof may straddle earlier flags). Later actual final
measurement and VM final candidate/frozen measurement must be at
least the proved expiry seconds on the same boot. Equality to the
original creates no distinct expiry restriction. Freeze exactly when both raw null brackets and
actual third measurement are positive, monotonically thereafter. VM
publication must progress from original through an optional exact
known prior expiry or one exact final candidate to the same frozen
raw draft, never regress or change the candidate. After raw freeze the
VM may expose only original or that prior positively proven expiry
while publication is pending, or the exact frozen draft; once the
latter is observed, no regression. A pre-freeze final candidate must
equal the frozen result. The closed receipt preserves every bounded
sample and publication/expiry proof flag. Final original owned() and both raw/VM null,
same exact saved measurement/draft and actual same focused native
Activity with known popup gone must hold simultaneously. Immediately
before persistence preparation re-prove the raw state/local-null
bracket, exact same frozen raw and VM draft/rest/default and hard
owner/generation/original/routines/queue; encode that exact frozen
snapshot, never another looser draft read. Closed redacted per-clause
samples and final receipt establish this within the existing clock;
no additional Cancel, input, force-stop, restore or delay added.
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
`ACTION_DISMISS` ancestor. For the local-only focused default, integrated
default and integrated override confirmation diagnostics, that formerly impossible ancestor assertion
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
Back key. Exact integrated artifact 18161965552 at 38254d72, SHA256
ffb5bb3d935b018e4531d4e9f95b8107ce8d18c439286b2e03ed65838792eade,
verified the original default IME Back and exact value 10; the generic
confirm click returned, but the same owned modal stayed open through
the original closure wait, with default not10 in raw/VM and no validation
error. The failed generic target geometry alone cannot establish actual
touch delivery. Reuse the already verified strict native DEFAULT_SAVE
confirmation only for the integrated local accessibility scenario:
same real keyboard-root binding, second timer/default12, exact title,
input10, Cancel and confirm, stable current full native geometry for
200 ms, one physical confirm within the SAME five-second tap budget.
The separately required integratedDefaultModal receipt uses the same
exact modal validator; original closure wait now uses the existing
raw+VM default10 predicate as well as actual modal absence and owned
workout. Original later raw default/timeline/third-start/measurement
checks, focused confirmation and all original physical and live paths
remain unchanged. Natural due measurement behavior is unchanged.

Exact integrated artifact 18186221709 at bb1bbda4 (SHA256
69fd421ed9192ce97313d5ac2c35175f05d9cb59e7b4a8a2a68d0ea603e617c7)
ended before DEFAULT_SAVE confirm: the generic modal input had no
actual positive before/after IME-shown proof, the subsequent existing
hide reported already-clear at70ms with no Back, and the original
confirm guard reported only DIALOG_IME_INSETS_NOT_CLEAR at1/5076ms.
That combined guard does not identify whether native root readiness,
same View/token or the actual insets signal failed; it is not evidence
that the IME later appeared. The independent focused path on this same
candidate demonstrated its native/provider-bound actual input, dual
IME-shown proof, single Back and exact confirmation.

Reuse that same focused physical input helper only for the integrated
local accessibility DEFAULT_SAVE, in a distinct integrated mode. The
existing exact pre-tap dialog/provider and full 48dp target, one actual
field tap, focus/marker/geometry/higher-window proof, 200ms stability,
one actual SET_TEXT from 12 to 10 and dual IME-shown before and after the
actual readback all remain within the original respective five-second
tap, action, and readback limits. In integrated mode only, freeze and
re-prove the entire raw/VM unsent owned draft, exact third 14/10, empty
queue, owner/generation/default12, continuous timer and unchanged
navigation through the same reads. The exact already-shown actual
dialog View/token from that successful input is the bound identity in
the original hide gate: one physical Back maximum if both IME signals
are shown, or natural clear only after the actual earlier shown proof;
both signals must then be absent on that same root. No extra tap,
Back, fallback, action, sleep or extended deadline. The original
confirm native readiness/geometry/one tap and post-confirm predicates
are unchanged. Focused, override, normal and physical/live paths retain
their existing input and receipt behavior. Integrated acceptance requires
the separate integratedDefaultInput (same exact focused core validator
plus integrated scope and dual shown) and integratedDefaultImeHandoff
(tied to the existing one Back or natural clear receipt). Neither can
borrow a focused or override receipt.

If integrated confirm still fails, buffer only the original actual
native root sample's count/owner/non-Activity/attached/shown/focused,
insets-known and tri-state shown, root/token present, bound view/token
equality, readiness and original guard outcome, with a bounded first
seven changed shapes plus final and actual observation count. No
additional tree, window, input or IME polling, geometry waiver, retry
or acceptance; the fixed diagnostic schema is validated separately and
may remain unknown. The source controls and negative receipt fixtures
run in the existing local preflight, and do not establish installed
acceptance.

Exact d5de326e integrated artifact 18186313405 (300640 bytes) verified
the preceding strict actual DEFAULT_SAVE input, same-root IME Back,
confirm and publication of default10. It then failed the previously
generic OVERRIDE input-to-hide transition: both actual IME signals were
false at arm, no Back was attempted, then both actual signals became
true on the same bound dialog View/token; the original shared IME
budget ended at5003ms with otherwise positive native-root readiness.
This is direct late-IME evidence, not a reason to synthesize an extra
Back or accept a previously unproven keyboard state.

Reuse the same provider-bound physical input helper also for the
separately sealed integrated-only local OVERRIDE, with actual active
third set (index2), owner/capture/exercise0, running 10-second timer
and default10. The actual dialog initializes from active.duration;
the only audited pair is initial10, requested45 (title Reiniciar este
descanso, exact Reiniciar and Cancel). The old DEFAULT_SAVE exact
12/10 value predicates remain unchanged, with separate OVERRIDE-only
initial10 and explicit shown phase 10-before-action / 45-readback
predicates. The readback handle must be the same actual pre-action
selection handle or naturally absent; this is determined by the actual
OVERRIDE phase, never by the literal 10 (which is the initial value
here). Freeze the same whole raw/VM unsent draft, third14/10, queue,
owner/generation/default10, current third timeline and unchanged
navigation through the original exact provider/marker/IME/higher/focus
reads. The existing original five-second pre-tap/action/readback
budgets, minimum 200ms stability, one actual tap, one SET_TEXT, same
genuinely shown bound root/token, and original hide/confirm Back
maximum one are unchanged. No new input, extra Back, fallback or
future arbitrary mode is admitted. Separate integratedOverrideInput
and integratedOverrideImeHandoff receipts require exact45 readback
(not the DEFAULT_SAVE value10) and the original core focused
validator with the single reviewed value-proof field projection;
wrong-mode, phase, handle and competing receipt negatives are mandatory.
The source checks reconstruct the entire old d5de helper/hide/restDialog
by only exact reviewed substitutions and retain all previous SHA
goldens; default/focused/hybrid and nonlocal/physical behavior and
receipts stay unchanged.

Exact c72bd514 integrated artifact 18194805274 (339017 bytes)
verified the real initial INVALID501 SetText/Back and actual invalid-save
refusal, then stopped at the distinct 501-to-14 correction discovery
before its tap. After one real accepted BACKWARD accessibility page the
target's unique exact displayed description appeared as an immediate
passive child, with an editable clickable parent at the same rect
[34,290,155,360] and list [0,208,320,616]. The old generic action selector
could not resolve that attached literal. The artifact does not expose
the current role/action proof or establish correction acceptance.

Only the isolated local integrated CORRECTION of this exact third LOAD
501-to-14 after actual refusal may use the explicit correction selector.
Generic Tree.action and the ordinary direct exact field pre-predicate
remain unchanged. Use the same role-aware observed snapshots through
typed discovery, original reveal (including partial/actual post-page
observations), click readiness and first/last, and the original fresh,
armed and final physical scope proofs. A unique visible exact literal
can still identify its old direct action. Alternatively, only its actual
immediate same-rect visible/enabled passive description child with the
existing source-audited passive action proof (exact description-only,
fake leaf class, unique bounded allowed actions, no input focus/action)
can nominate its real visible/enabled editable clickable parent with
text501 and ACTION_CLICK/SET_TEXT. No scroll/dismiss, nested action or
other input focus, foreign/ambiguous window, covering higher window,
IME, unresolved parent or bad full/partial list/root/48dp geometry may
be accepted. The original shared seven slots, settled actual directional
page movement, owner/native scope, real raw/VM draft/timer/default/queue
fence and five-second physical deadline apply; no additional page,
tree/poll, tap, action or timeout is added.

At the actual physical correction checkpoint retain freshly proved root,
list and editable parent and, only in the passive representation, the
separate actual immediate description source. Do not retain that child
in the required root/list/editable handoff map (it may naturally merge
when the real tap focuses the field). The existing current passive
reciprocal-child, actual root/input-focus and retained actual parent
role/payload/geometry checks must identify the exact same pre-tap label
and parent through the existing fresh/armed/final scoped source reads.
One real parent-center tap only; never invoke the description's actions.
Seed the existing post-tap bound label/passive continuity from a private
copy of that actual source, so a same-mode replacement fails and only
the existing actual same-parent representation transition can be admitted.
Always recycle private retained/copied sources. The old one SetText,
readback, Back and scope proof remain unchanged, including direct mode.

Optional paired passiveCorrectionPreTap and correctionPassiveLabelContinuity
receipts are required together when the physical correction used the
passive representation. They identify only the exact 501-to-14 mode,
same parent/label full rect, existing actual passive description action
proof, true pre-tap/after-scope identity and no other focus, one parent
tap/no label action and the existing actual post-tap label continuity.
No new receipt shape when that proof was not used. All original action
validators, initial INVALID, other fields, normal/general/physical and
direct correction checks remain. Closed exact whole c72 source/validator
inverse and strict source, role/rect/count/identity, cross-mode and
continuity controls are not installed evidence.

Exact 439ef098 integrated artifact 18189494756 (335624 bytes) proved
the strict DEFAULT_SAVE and OVERRIDE input/IME/confirm flows, then failed
the initial INVALID 501 input at the original FINAL pre-SET_TEXT stage.
FOCUS_READY at337ms reported list [0,208,320,483]; FINAL_NOT_READY at712ms
reported enumerated list [0,208,320,616], exact direct list key false,
while the retained root/field, focus, exact value14, label, higher/native
dual IME and original scope clauses held. The artifact does not contain
the direct FINAL list rect/count and does not establish a specific
viewport cause. No SET_TEXT was attempted. This is not a passed input.

Exact 5b0b51dd integrated artifact 18192696973 (340669 bytes) again
proved strict DEFAULT_SAVE and OVERRIDE. This time initial INVALID had
FOCUS_READY at574ms and FINAL_READY at995ms with list [0,208,320,483],
then ARMED_NOT_READY at1163ms with enumerated list [0,208,320,616], exact
direct list key false, and the original source/focus/value14, field rect
[34,228,155,298], IME, role and scope clauses positive. There were no
recoveries and no SET_TEXT. It still does not identify the actual direct
list rect/count or prove the cause.

The same single positive viewport lock is now factored across **only**
the two paired checkpoints: discard at FINAL with the immediately
preceding coherent complete FOCUS inventory, or discard at ARMED with
the immediately preceding coherent complete FINAL inventory. Record
lastReadyStage only on a complete ordinary ready inventory, never on a
mismatched or incomplete observation; an unknown stage cannot act as
the predecessor. The accepted exact prior key, zero previous recoveries,
all existing strict old-direct-list/bottom/count/six-chain/native/window/
IME-disjoint and original scope gates remain mandatory. The same typed
discard, single lock/reset and original five-second deadline send the
arm loop back through the entire ordinary FOCUS, FINAL, ARMED and
compound sequence. No new action, observation loop, fallback, second
recovery or extra wait is available. The optional receipt and failure-only
diagnostic identify the actual discardAt and priorReadyStage (never
rename ARMED as FINAL), with strict validation of both legal pairs,
chronology and wrong-stage/cross-pair/readback/post-action negatives.
The previous strict positive proof is otherwise unchanged, and the old
no-proof receipt shape and original action gate stay exact. No further
arbitrary checkpoint extension is implied.

Only the paired initial INVALID pre-action checkpoints described above,
after an accepted exact prior complete ready key and no earlier/pending
rearm or recovery, use the existing FOCUS
viewport proof facts plus a stricter, read-only condition. Direct retained
list Node must equal the accepted prior Node including count, path and
geometry. Independently complete reciprocal prior/current inventories
must both exist (at most256 sources). The exact current same-source
list can differ only at its positive bottom edge and a current child
count positively proved by both actual independent traversal and its
inventory; prior count must also match its actual complete inventory.
Root/native bounds, direct/current field and label (actual source,
payload/role/path/geometry), all six actual endpoint sources and
every reciprocal parent chain must stay exact except that one list
Node. Both viewports and root fully contain the same at least48dp
field/label, and the actual positive bound IME rect must be disjoint
from that field (not necessarily the viewport). Actual window metadata,
IME, known selection handle including geometry, original higher/sibling,
focus, current scope and native reproof must all agree. Any unknown,
partial or other changed state is a failure, not a viewport recovery.

Discard the entire mismatched observation; it cannot grant stable
time or input. Lock only `priorKey.copy(viewport=currentRect,
listNode=currentList)` and the privately retained complete proof
inventory inside the original five-second shared stability clock.
No alternative current key is accepted. The typed read-only discard
counts once in the existing recovery budget; a second recovery is
not permitted while this lock is active. The next complete actual
independent direct+enumerated key and all later complete pre-action
scans must equal that lock with all six chain identities/roles/geometry,
window metadata and IME disjointness. Only the original fresh200ms
stability, FINAL, ARMED and final compound reproof may then reach the
unchanged single SET_TEXT. The lock copies are always recycled; no
additional polling, time, tap, Back, accessibility/navigation action
or fallback is introduced. Existing FOCUS/ARMED, correction, normal
and physical/general paths, old input receipt and old validator remain
unchanged when this exact proof was not used.

Optional positive finalViewportDiscardCount=1 and finalViewportDiscard
require the already established shared viewport facts, exact bottom-only
delta, complete actual six-chain and same metadata/handle/IME proof,
no mixed recovery and complete lock reproofs; the old FOCUS validator
is applied unchanged to only the shared proof. The separate failure-only
diagnostic exposes bounded known old/direct/current list rect/count
and fixed mismatch and lock clauses, never arbitrary tree text or source
identifiers. The exact source inverse projections and negative schema,
geometry/count, parent/source/role/path, missing/duplicate, mixed
recovery and stale-key controls do not establish installed acceptance.

Exact edca0820 integrated artifact 18188159762 (291107 bytes) proved
the actual DEFAULT_SAVE SET_TEXT, dual shown IME and literal 10 readback,
then rejected the final whole frozen draft comparison although raw/VM
matched and the original third row, owner, default, timer and queue
checks held. The artifact does not identify which field changed. The
production timer has one legitimate concurrent draft writer:
`RestTimer.deliverDue` under its synchronized timer monitor changes the
same running generation from scheduled/unnotified to
unscheduled/notified, posts actual notification id42, and saves only
`Capture.editSet(draft, exercise, set, "rest",
elapsedText(reading(...).measuredSeconds))`. The current evidence is not
proof that this caused the observed failure.

In just the two integrated local DEFAULT_SAVE/OVERRIDE input phases,
keep the original whole-draft equality except for **one positively
proven autonomous expiry** of the exact bound active timer (exercise0,
set index1 / 12s or index2 / 10s respectively). The previous last
complete actual scope must still have the frozen whole raw/DB/VM draft,
exact scheduled/unnotified raw timer bracket and same VM timer,
current boot, owner/default/third14+10, empty raw+VM queue, unchanged
navigation and zero actual own notification id42. On a changed draft
the same existing hard-scope observation must bracket all raw,
independent DB, single immutable VM and notification reads between
two exact synchronized RestTimer.state() readings. Both raw timers
and VM must equal the original entire timer with only
notified=true/scheduled=false. Every integrated scope, including an
unchanged draft, also requires the already-read second raw timer
to satisfy the original exact timeline guard. No partial publication,
foreign owner, changed boot/generation/timeline or stale/multiple/
wrong-channel/tagged alert can qualify. The actual unique untagged
package/id42/channel-rest-done post must be 0..5000ms after its due
epoch. Capture monotonic time immediately after the first raw draft
read, before the VM/DB/alert/bracket work. It and the later second
raw-bracket sample must both be in 0..5000ms after the exact due
elapsed time, in that order. The source permits delivery up to
100ms early and floors measured seconds. Independently verify the
source elapsed formula; enumerate only its finite 2..7 canonical
seconds from due-100ms to the **first raw draft** upper sample. A
later bracket crossing an integer second (e.g. first +900ms, later
+1100ms) cannot admit that later measured second. The prior active rest must be exactly 00:00 and the
whole independent raw/DB/VM draft must equal exactly one actual
production Capture.editSet candidate with just the changed active
rest leaf. Extra fields, different row, missing/duplicate candidates,
noncanonical values or other changes remain failures. Lock the new
whole draft, exact notified timer and actual alert postTime for every
subsequent original scope, with no second rebase.

The optional, mode-specific integratedDefaultExpiryDraftTransition or
integratedOverrideExpiryDraftTransition records only fixed redacted
clauses, relative timing/candidate/count fields and final lock proof;
it never replaces required exact input, IME, confirm or downstream
receipts. Without this exact event the original receipt shapes are
unchanged. Failure-only redacted diagnostics classify the changed
active-rest/other-field count capped at 8, raw/DB/VM equality, prior
witness, state brackets, boot/owner/queue, actual alert and bounded
timing/candidate counts. No arbitrary draft strings/IDs, unbounded
trace, extra UI read/poll, gesture, action, sleep, reset or extended
deadline. The original pre-tap, input and readback waits, focused and
physical/general paths, SET_TEXT/Back maximum and confirm are
unchanged. Source inverse projection pins the exact edca helper and
all earlier SHA goldens; the pure time/admission, whole-equality
model and strict receipt controls cover negative cases. These are
not proof of a real installed expiry or a successful APK.

The integrated override still verifies actual timer replacement
(set 3, 45 s, new generation), default10 unchanged, lock/launcher,
invalid save, valid save and web/cleanup. The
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
never exempted by type, package, focus or relation alone. Android API 30+
public actual `AccessibilityWindowInfo.getRegionInScreen(Region)` may
prove the bounding box was conservative: fresh own/bound IME/complete
overlap set must match actual ID/type/layer/bounds; the same nonempty
platform region must be positively disjoint. Unknown, empty, inconsistent
or intersecting ordinary windows fail closed.

The exact later fixture proved one coherent overlapping inactive,
unfocused own application child of this dialog. This is NOT a proof of
nonintercepting touch. The only additional **non-coordinate SET_TEXT
and exact readback** admission is one positively identified actual
selection/cursor-handle popup. The pinned Gradle BOM 2025.04.01 resolves
ui/foundation Android 1.8.0 and Material3 1.3.2. Public Google Maven source
JARs show `AndroidCursorHandle` and `AndroidSelectionHandles.HandlePopup`
use the exact `SelectionHandleInfo` semantics key and a non-focusable
NO_LIMITS popup; `AndroidPopup.createLayoutParams` sets
APPLICATION_SUB_PANEL and the parent compose view's application window
token; the handle is touchable for dragging. Native floating toolbar
uses a different platform ActionMode path. The Compose accessibility
delegate addresses the actual virtual node for SET_TEXT, not a screen
coordinate. The app's actual RestDurationDialog has a single numeric
OutlinedTextField and no custom child popup.

For an overlapping handle only, require a single actual child, fresh
reciprocal actual accessibility parent/child proof, inactive/unfocused
and own-package root, an actual unique attached/shown process-native
`WindowInspector` root with public `isPopupLayout` positive, no native
focus, exact subpanel parent token, pinned NOT_FOCUSABLE/WATCH_OUTSIDE_TOUCH/
LAYOUT_NO_LIMITS flags (only known platform inheritance allowed), and
positive actual native anchor intersection. In a bounded owned
ViewRootForTest subtree, the public unmerged SemanticsOwner/config
iterator must show exactly one `SelectionHandleInfo` key with the exact
pinned value type name, no competing focus/edit/action semantics, and
the bounded same-window owned accessibility nodes must have no
competing focused/editable/clickable/dismiss/scroll controls. No marker
contents, actions, private values, raw IDs, paths, package names or
foreign tree are exported. Unknown/replaced/contradictory/duplicate
marker, real toolbar, foreign or competing child remain blocked.
The same actual native handle identity is part of the 200ms stability
key and is freshly reverified immediately before one SET_TEXT; fresh
exact readback requires a naturally absent handle or the same pre-action
actual View, token and window identity (geometry may naturally change).
A newly appearing child cannot inherit absence or another child's proof;
a disappearing handle is not synthesized. Closed receipts record the precise actual
source-bound proof separately from disjoint Region proof. Strict
pre-tap, post-IME-clear confirmation and all other coordinate/window
guards remain unchanged.

The integrated local alternate alone replaces the one invalid-501
third-load reveal immediately after the positively verified post-return
IME dismissal. The former page overshot a known top-clipped field,
then an attempt to find two padded passive endpoints correctly found
none. The pinned Compose delegate contains a SHOW_ON_SCREEN resource-ID
handler but no explicit action-list advertisement to this virtual field;
no unadvertised action is requested in this fixture. Reuse the current
actual resumed Activity root/window/token and exact third-load semantic
path from the post-return proof, same owner/capture/routine/generation,
continuous 45-second timer, default 10, BOTH raw/VM exact entire draft
with row 14/10 and frozen queue. Neither an alternative input focus nor
a changed draft/queue may pass: a focused candidate, if any, must be the
unique actual same bound third-reps editable enabled field with exact
10 and unique exact same-node description or established immediate passive
child path from post-return. Current positive owned intersection and
fresh actual parent/label nodes are reverified; no-focus is allowed and
a reused path with a different role or value is not. Natural full field fits with zero reveal
actions and fresh stable geometry. Otherwise only a positive top-only
clipped full-size field may be corrected within the original absolute
five-second/seven-slot reveal. After two fresh observations stable
>=200ms, choose one actual interior finger-down motion, measured
48–64dp, strictly exceeding actual top deficit including 4dp margin
plus scaled touch slop, <= opposing slack. DOWN must be positively
inside the unique actual non-action Medido Text below the exact third
row control, clear of every padded action. The one pre-proven UP
endpoint may be inside only an exact fully contained source-audited
owned + Serie or Quitar última control: no new down or click. Both
endpoints and the whole path stay inside actual system gesture/list/
root/decor clearance, with no higher window or dismissible overlay.
Fresh checks rebind exact current field/list/lane/root/token/scope/
IME immediately before the sole gesture. A passive Window.Callback
observer forwards every event exactly once unchanged and is restored
in finally on the same original window; a closed actual event receipt
requires exactly one DOWN, real monotonic MOVE beyond actual touch
slop, one UP, the same single pointer ID and downTime, no cancel or
other action. All original events must be handled, with one tightly
bounded source-audited stationary MOVE exception described below.
Every batched MOVE historical
sample and current sample is captured and converted by the event's
actual local-to-raw offset. All samples have monotonic actual time and
travel, exact measured x and exact DOWN/UP coordinates within the proven
lane/endpoints (zero tolerance); history counts and bounded total sample
count must agree, with no overflow or omission.
The exact integrated b52be958 artifact 18150572261 recorded 33 actual
callbacks and 49 samples: one history-free false MOVE at x90/y415/t241
followed its handled current predecessor x90/y415/t225 (which contained
handled history), then a handled forward x90/y417/t263. The original
callback was restored. No later target admission or input was attempted.
Pinned [Compose UI Android 1.8.0 source](https://dl.google.com/dl/android/maven2/androidx/compose/ui/ui-android/1.8.0/ui-android-1.8.0-sources.jar),
SHA256 c3ffb875f30d0536daac2081e7f10d0fd39f87eae26b090ab4e35577c8c7b83c,
AndroidComposeView.android.kt 2165–2170 and 2638–2646 explicitly skip
zero-raw-position-change single-pointer MOVE; 2354–2361 terminates an
unhandled DOWN stream, not this MOVE. This explains a source-consistent
false return without establishing any internal runtime branch.
Admit at most one such isolated history-free false MOVE only if its
immediately prior actual handled MOVE current has exactly identical
raw coordinates (no tolerance), strictly earlier time, and already
exceeded actual touch slop. That predecessor packet must itself have
positively advanced from the preceding handled packet's actual current
(either DOWN or MOVE), not just inherited earlier travel; its history
does not replace that earlier current. The immediately subsequent
handled MOVE current must have strictly later time and positively
forward travel.
Prior and subsequent packets may carry complete handled MOVE history.
All other callback events and historical samples must be handled; the
duplicate credits no movement/slop. Retain the entire unchanged event
stream and independently validate stationaryUnhandledMoveCount exactly
0 or 1. No cancellation, second duplicate, nonzero false movement,
unhandled history, other false action, or altered identity is allowed.
No page, SHOW_ON_SCREEN, second gesture, fallback or extra clock may occur. Post-action only
fresh same-field/list/root observations must prove correct signed
progression without disappearance/regression/opposite crossing, full
>=48dp contained target stable >=200ms, and same complete raw+VM draft/
queue/timeline/scope. Dedicated receipt requires exactly one total
localPhysicalRevealCount iff this specific physical gesture, otherwise
zero. Original physical tap, real SET_TEXT501/IME reopening, invalid
refusal, valid save, sync, web readback/cleanup and all other local
page, normal, compact and physical/live gates remain unchanged.

The next exact integrated run (02791829) proved the single passive
gesture and its complete callback (33 events, 48 actual samples), with
scope/draft/queue/timer unchanged. The first post-delivery sampled tree
still described the old top-clipped target; the actual fresh-node compound
checks were false. The screenshot showed the field interior but cannot
establish which individual live-node clause failed or count as movement.
Only after the verified single gesture and callback restoration, a separate
read-only fresh-node proof now reports actual positive path ownership,
refresh, exact bound payload/role, current text/description/hint/class/
state, full actual action IDs against the snapshot, current real input
focus, and actual bounds independently. The native Activity/root/token,
application window, list geometry, IME clear, unique exact reps10/load14,
no foreign/dismissible overlay, complete raw/VM draft/queue/owner/default/
45-second timeline must all hold. An unequal field/reps/label bounds
pair may only consume one existing read-only 300ms poll slot when both
positive actual/tree geometries are same-width/height vertical movements
within the same owned list, without reverse/regression versus pre-drag
and last coherent sample or opposite-edge crossing. A different or
unknown non-geometry clause (including a missing/failed refresh),
list/root change, or direction violation fails closed. The transient
clears candidate stability and does not enter movement history; no
action, additional drag, page, fallback, clock or larger deadline.
The original remaining 5s/7-slot budget and same physical tap/typed501
gate still require coherent signed positive full >=48dp plus margin and
>=200ms stable actual geometry with a final fresh coherent readback.
The closed receipt records the original gesture slot, each ordered
read-only sample/final observation with clause booleans and synthetic
fixture bounds (no raw strings or identities); the validator rejects
missing slots, non-geometry failures, inconsistent bounds/geometry-only
classification, wrong direction, or stability credited through a
transient. Focused default and all ordinary/physical/live gates are
unchanged.

The next exact integrated run (428ddfc8, artifact 18144120318)
proved the sole gesture again (33 callbacks, 47 actual samples) and
preserved the entire owner/draft/queue/default/timeline. Its separate
readback ruled out a simple rectangle-only mismatch: the old load
child index resolved a clipped label, the old reps index resolved load,
and the old label index did not resolve. The actual current list was
still exact. The old tree path is not a durable accessibility source.

For this single local post-return 501 reveal only, retain separate
actual node copies of the owned root/list/load14/reps10 and any separate
exact reps label, after fresh pre-gesture ownership, semantic, reciprocal
parent and real focus proof. API 36 AOSP AccessibilityNodeInfo.java
(android-16.0.0_r1, SHA256 bdb091fabec21a4daf202fd8cfec775b2153d11f1f02ad2ca0e602e7335f2a36)
lines 1339–1361 shows public refresh() queries the same source/window
with bypassCache=true; 1452–1468 shows getChild uses its current child
ID array; 5651–5668 shows equals checks exact source+window. No hidden
IDs, hashes alone, object-instance coincidence, cache clearing or
label-only selection. Recycle every retained/temporary object on all
paths. Since binding is read-only but costs real time, reprove the
original lane and exact source before the sole real gesture.

After verified actual delivery/restoration, positively refresh each
retained source and ascend actual refreshed parents; every child
relationship has one exact reciprocal index and exact owned root/list
ancestry. Separately re-enumerate the actual owned root, refreshing
every node before reading its child count, verifying child-parent
reciprocity and unique source equality (bounded by the original time,
depth 40 and 2048 nodes). Both routes must locate all retained sources
with exact current paths; a path can change only by positive equality
to the retained source. A missing/duplicate/wrong source, failed
refresh, foreign node, contradictory payload/role/action/focus or
mismatching topology fails closed; no title/coordinate-only replacement
or retry. A current real focus must be the retained reps source or
concordantly absent. A retained separate label may truthfully expand
from its clipped intersection (old 50px vs parent 70px), still inside
the exact current parent/list; it cannot count as movement. A label
representation change may be accepted only on that same retained
editable source: direct exact description or a uniquely exact passive
immediate child whose actual source agrees across two fresh reads. A
previously separately retained label may not be replaced by another
matching source. No missing old retained source is excused.

Only coherent topology with independently positive same-source geometry
disagreement may consume an existing 300ms read-only slot, with stability
reset and no movement credit. Current path and geometry (not old index)
must stay exact, signed positive, full >=48dp plus margin and stable
>=200ms across final readback. Final ordinary strict target resolution
must agree with the same source/path/rect before the untouched physical
501 tap/input and downstream invalid refusal/save/sync/web/cleanup.
Complete owner/raw/VM/queue/default/timeline, exact current native
Activity/root/token/window/IME/foreign guards and original 5s/7 slots,
single drag and all focused/ordinary/physical/live gates remain. The
receipt reports only fixed per-clause booleans and synthetic bounds/
counts, not source IDs, raw paths or arbitrary payload. The current
label source itself is independently retained throughout the >=200ms
window, including a newly exported positive same-parent passive child.
An equal path/rect/label is not sufficient if the current label source
changes in the same mode. A positively re-proved exact direct/passive
transition resets the actual stable candidate; no final action may
inherit the previous source interval. Stable key includes exact source,
representation, full current Node payload/role/action/visibility/focus,
paths and geometry internally, without exporting them. For every
retained role, actual ACTION_SET_TEXT membership equals editability;
passive labels cannot expose edit/click/dismiss/scroll actions. The
newly passive label must be contained in the actual list. Before arming
and immediately before the ordinary strict final target, re-refresh
and agree the COMPLETE retained root/list/load/reps/old-label key and
current exact label identity/parent/uniqueness and actual input focus;
no-drag receipts report these additional source checks as not applicable. The validators
cover wrong/colliding source identity, missing/duplicate/foreign/
failed refresh, reused indices, exact same-source path rebind, separate
label expansion/contradiction, geometry-only reset and final slot/time.

The next exact integrated run (a3738450, artifact 18145098142,
SHA256 c81792e19406e5452c3050176542c67a8a42f2e645875164f695a99f8eb9f5a9)
failed before gesture arming, slot 2 at 524ms, at the newly tightened
passive-label clause in verifiedDragStableKey. Scope, actual exact
load/reps, native/IME/list/lane and draft/queue remained true; the
callback restored with zero touch events. That artifact did not expose
the exact action IDs, so it does not prove which passive predicate
failed. Pinned Compose ui-android 1.8.0 SHA256
c3ffb875f30d0536daac2081e7f10d0fd39f87eae26b090ab4e35577c8c7b83c
does establish the relevant provider behavior: Gym CronoSetField
643–649 assigns the exact accessibleLabel description on the editable
OutlinedTextField modifier; its separate visible Text is the simple
label. SemanticsNode.kt 421–466 creates a fake immediate nonmerging
description-only child under the actual parent, with no editable Text
or Role semantics. The Android accessibility delegate 570–579
uses the default View class in that case, 794–810 advertises the
standard ACTION_SET_SELECTION plus next/previous movement-granularity
actions for nonempty iterable accessibility text even without
SemanticsActions.SetSelection, 2818–2832 prefers ContentDescription,
and 2688–2726 implements a virtual accessibility cursor/event when
the custom semantic selection action is absent. This is accessibility
traversal, not evidence that the child can edit the app value.

Only in the binding-checked exact local passive description predicate,
advertised SET_SELECTION is now acceptable when the actual node has
the exact reps description alone, empty text/hint, default android.view.View
class, no children, no input focus/editability/clickability/long-click/
scroll/dismiss role, and both advertised next/previous traversal
actions. The exception is the exact four unique platform action IDs:
SET_SELECTION, NEXT/PREVIOUS_AT_MOVEMENT_GRANULARITY and precisely one
ACCESSIBILITY_FOCUS or CLEAR_ACCESSIBILITY_FOCUS (delegate 630–637).
The latter must agree with actual isAccessibilityFocused: clear iff
true, focus iff false. This is not input focus; the fake node must not
be input-focusable or advertise input FOCUS/CLEAR_FOCUS. Unknown/custom
or surplus action IDs reject. No invocation of SET_SELECTION or other
capability. The
no-selection case keeps the strict prior passive role. SET_TEXT,
click/long-click, paste/cut, dismiss and directional scroll actions
remain forbidden; actual action-ID sets, current source, reciprocal
parent, uniqueness, role, current child count and actual accessibility
focus/focusability, payload, bounds and stable key still agree
on both independent reads and final arming/readback. Unknown
source-model facts fail closed. The pre-arm and current passive
receipt now records only fixed actual action counts, category/role
booleans and reason (no raw IDs or strings), and validators reject a
selection exception without all exact source-shape predicates or
any forbidden capability. No production change, extra gesture,
page/retry, clock extension, or relaxation of any original physical
501/refusal/save/sync/web/cleanup/focused/ordinary/live gate.

The exact d5a310a8 integrated run (artifact 18147820908,
SHA256 b33b0364f6bb8e2ba209cb618cd6e6bff2f5c6800f97ec8d80b00e3f0720feef)
passed the original single physical reveal: actual exact four-action
passive description receipt, one real drag, same retained sources
despite new child indices, 48 owned nodes, 359ms stable, full target
[34,227,155,297] and ordinary strict same-source resolution. The next
original input path failed at fieldValue's second fresh focused
resolver (line 2574), after its initial ready wait and physical tap,
before any ACTION_SET_TEXT. The failure screenshot shows load14 focused
with caret and green selection handle, reps10, and no rendered keyboard.
It does not establish actual IME/window metadata or which old resolver
clause changed between the ready and fresh lookups; no cause is claimed.

Only for this verified local invalid-501 phase, hand the already bound
actual native Activity/window and retained actual root/list/load sources
from the successful reveal to the unchanged single strict physical tap
(or bind the same source after the existing naturally interior proof).
A fresh actual pre-tap path/rect/source and exact scope/draft/timeline
must match the physical target; no touch exception for a popup. At the
last callback, reprove the full actual field (not its center alone),
retained root/list/load, clear IME and all intersecting higher windows,
then check the physical deadline immediately before the original click. Only a
successful actual click that returns within that same deadline permits
the semantic phase; record bounded actual tap-return elapsed time.
Immediately following that actual tap, use the ORIGINAL existing
five-second/50ms read-only readiness budget (not a second click/clock).
Pending IME may only be observed; no action on unknown or disagreeing
signals. Both actual IME window and Activity insets must be shown
and bound before admission. The exact same retained editable source,
fresh reciprocal root/list/current path, full owned current >=48dp
target, exact role/actions/value14, unique actual input focus and
exact direct or audited immediate passive child label are necessary.
Positive current source/index rebind may be accepted; a stale index,
unknown role/focus/source or competing action cannot nominate input.
Two independently refreshed current source reads must fully agree to
count stability; positive same-source path/rect transition resets
the candidate. Native Activity decor/window/token is verified
separately from the unchanged native DialogWindowProvider caller.
The same actual higher Region/owned SelectionHandleInfo marker proof
can only clear an addressed non-coordinate input in this new scope;
the exact native parent Activity token, popup flags, reciprocal
window relation and no competing semantics/inputs are required.
No physical higher-window exception; other unknown or intersecting
windows reject. Raw/VM exact whole draft14/10, empty pending queue,
owner/capture/default10/45 timeline and navigation remain frozen.

Wait for >=200ms stable current actual key, then reverify all retained
root/list/load sources/current key, actual focus, exact label source/role,
native/IME and fresh higher-window proof. After the expensive higher
proof re-refresh and compare the entire armed key, current label and
focus, exact scope and native/IME/window metadata. Recheck hard scope
AFTER the final native/focus/window proof and immediately refresh the
same actual node before exactly one real
AccessibilityNodeInfo ACTION_SET_TEXT501 on the retained editable.
Exact integrated artifact 18152904696 for 14f32b12 (SHA256
ff2a085daea0f8bbf3ec9b44b763697b0b06270ecc0c2ad089f21368c1b59a1a)
proved the ordinary load/reps 14/10 with real Back and stable 551/510ms
clear; the local501 reveal, actual physical tap, real bound IME and
positive owned selection-handle higher proof then passed. FOCUS_READY
(400ms), FINAL_READY (716ms), ARMED_READY (761ms), FINAL_NODE (835ms)
all passed. The later exact final compound rejected at 865ms with
setTextAttempted=false, before any 501 action. The raw receipt did not
isolate the failed clause; a screenshot with a visible keyboard and
same-looking handle is not proof of popup disappearance or another
specific cause.
Only the final local501 pre-action compound now emits separate fixed
source/root/list/field keys, exact label, actual focus, native token/
window/bounds, actual IME signal/count/identity and actual higher
metadata booleans/counts. A mismatch may consume a bounded read-only
re-arm ONLY after a fresh full positive exact current observation
matches the actual direct sources/geometry and entire actual window
metadata that differed. Retained root/list/editable and exact label
source, roles/payload, focus, native identity, IME identity/signals and
whole raw/VM edit-only scope (unchanged14, default10, 45 timeline, queue)
must remain positively bound. Only a source-identical geometry/path
change or the same positively proven native popup's geometry change/
true absence can explain the mismatch. The absent prior popup must
have no actual window ID in the current windows and no longer occur as
an attached/shown native root; no new/replacement/unknown/foreign
window may explain a change. All other window metadata must remain
identical except positively verified owned geometry of the bound
Activity/IME and exact prior popup geometry or actual absence.
Unknown/contradictory source, role, label, focus, native or IME fact
fails closed, never a broad transient waiver. In particular the
original final exact label/source/role check must already be true:
a later positive same-source label geometry cannot explain its prior
false multi-cause predicate. This remains a hard failure with its
separate clause evidence. At most three bounded
positive read-only re-arms share the ORIGINAL absolute five-second
clock. Reset the original >=200ms stability; only the exact newly
proven key may accumulate it, never another unproved replacement.
Final original whole-key/higher/source/scope checks must still pass,
with one actual SET_TEXT total. Closed success/failure evidence holds
the final per-clause proof, prior mismatched proof for each positive
re-arm, bounded count/time, explicit current-source/geometry/handle
classification and stability reset. The closed validator requires at
least 200ms before the first and between consecutive re-arms, and the
final claimed stable interval must actually fit between the last
re-arm and the sole action. Every prior receipt retains the final exact
label representation and a positively proven prior popup implies
exactly one old higher overlap. This is not a claim about the
prior failure cause. No additional tap, gesture, keyboard open, or
other semantic action.
Exact integrated artifact 18155429210 at 78dfcf2f, SHA256
9f3df6d914e703b7188493d8fd1c4b69c9cc86f3093449814a0b064de8669187:
the earlier real LOAD14/REPS10 and stable 536/528ms clear passed, and
the one physical invalid-load reveal, physical tap, FOCUS_READY380ms
and FINAL_READY726ms passed. ARMED's recursive actual owned
enumeration failed refresh/identity at 851ms; the precise failed
node/refresh/identity/ownership clause is not established by the
artifact. Do not infer a disappeared peripheral source. Public
AccessibilityNodeInfo.refresh returns false when a current provider
source cannot be obtained; source/window equality alone does not
establish a live refreshed node.
Only a FINAL/ARMED local501 pre-action enumeration after the already
accepted stable key may discard an entire incomplete scan for a
positively classified peripheral miss. Keep a bounded private identity
inventory from the preceding COMPLETE independently refreshed actual
owned tree, including reciprocal parent identities and all critical
sources/ancestor identity chains. On explicit refresh=false require
same prior/current actual source and same owned window/package before
and after, positively known same passive leaf role/actions (no edit,
focus, action/control, or critical labels), outside prior actual
critical ancestor chains, and a fresh actual same parent and reciprocal
child still identifying that source. The reacquired child itself must
independently refresh true with the exact same actual owned source/
window and current role; a freshly refreshed current nonaction parent
and unique reciprocal child index must also pass. A cached reread
without that successful provider refresh is not recovery. A thrown exception, unknown,
foreign, role/source contradiction, missing prior proof or critical
node cannot be recovered. Record bounded classification booleans/depth
without raw IDs or tree payload. Discard the ENTIRE incomplete tree,
never skip a node or use its cached role for action. Directly re-refresh
current retained root/list/load14 plus actual reps10 and both exact label
sources through actual reciprocal ancestor source identities excluding
the missed source; same exact key, role/values/focus, owner/raw/VM whole
scope, native Activity and actual bound IME/higher proof must all be
positive before restarting read-only enumeration. Shared original
maximum three read-only re-arms/recoveries, same absolute five-second
clock, reset >=200ms and lock the exact previously proven key. Only a
fresh COMPLETE positively verified enumeration may earn stability.
No additional action, cache reset, or broad catch; all original final
source/role/geometry/higher checks and sole actual SET_TEXT remain.
The existing separate post-SET_TEXT five-second readback requires
that same actual source now equals 501, exact expected raw/VM edit
only (pure expected-state computation, no direct write), same actual
IME identity and same previously verified selection handle or
naturally absent. Exact source/label/path and scopes stay proven.
The original real IME shown gate still follows. For this one scoped
invalid501 input, keep the same retained root/list/load source and
current exact label/handle source from the addressed readback through
the original existing keyboard-dismissal five-second budget. A shown
keyboard requires both actual signals, the same IME identity, current
unique actual input focus on 501, full current target and exact direct
or positively bound passive label. Only the same accepted readback
handle or naturally absent/disjoint proof may coexist with this
non-coordinate Back decision. There is no physical target exception.
One real Back maximum iff both IME signals shown; if both already clear,
no key. No action on disagreement. Before the sole key or already-clear
no-key decision and final clear gate, re-read the ENTIRE retained current
root/list/load key, exact actual label and input focus after the expensive
higher proof; reprove scope and final native/IME/windows in the same
original deadline. After both clear, the same actual
retained 501 source, raw/VM exact edit-only draft/queue/default/timeline,
exact current reciprocal path/role/label and full >=48dp strictly
higher/dismissible-clear geometry must be proved, with input focus
optionally the same load source or concordantly absent, never alternate.
Original physical path/rect stays in the evidence; a current changed
path/rect is admitted only via positive actual same-source rebind.
This avoids applying the old pre-tap fixed geometry to a different
post-IME viewport, without waiving the original clear target check.
The separately scoped ordinary local typed third LOAD14, REPS10 and
later correction LOAD14 keyboard-dismissal receipt now observes the
late keyboard request without extending its original five-second clock.
The exact deffc36e integrated artifact 18150804460, SHA256
982890c4e3b4773957347c9b66b95e5e2d3733645605e065f0cb683787c1ced9,
proved one physical tap, one actual SET_TEXT14, visible value and raw
draft, but recorded already-clear in 24ms. The following reps reveal
exhausted its existing slots with no action; screenshot showed the
late real numeric IME. It did not reach the new 501 or stationary MOVE
stages. This establishes premature clear evidence, not an internal
platform branch observation.
Source: the existing CronoSetField uses enabled OutlinedTextField and
numeric KeyboardOptions. Pinned [Compose foundation Android 1.8.0](https://dl.google.com/dl/android/maven2/androidx/compose/foundation/foundation-android/1.8.0/foundation-android-1.8.0-sources.jar),
SHA256 d9e7045107f495cf5748b518aabaa6fd2e4ab4340ad435ddda73831b477d89e4,
CoreTextField.kt 314–318 and 369–373/932–941 starts input on focus or
requests keyboard display on tap. Pinned Compose UI Android 1.8.0
TextInputServiceAndroid.android.kt 199–217 and 260–272 queues StartInput
and processes input commands on a scheduled frame; 303–331 and 468–475
lead to platform input restart/show. Thus visible text and focus do
not by themselves settle the asynchronous keyboard request.
Only these ordinary local fields carry cloned exact actual root and
editable source identities from the original successful SET_TEXT,
bound to the actual native Activity decor/token/window. Before the
unchanged single SET_TEXT, after the original finalOwned check, verify
the full raw and VM identical unedited origin (not raw only), owner/
generation, native Activity and session/window scope, empty queue,
default/timeline, same actual addressed root/editable source, fresh
strict path/rect/role/actions/value and actual unique input focus,
positive direct or passive immediate label and strict full target
higher-window geometry. Reprove full scope and refresh the same
reciprocal actual source chain and exact node immediately before the
unchanged action; clone the acted source only after verified success.
No waits or extra action prior to the original SET_TEXT; this
pre-action proof is linked to the ordinary typed receipt. No other
input is added. Each read-only dismissal observation retains the
original strict pre-tap field path/rect, full >=48dp owned geometry,
exact direct or positively checked passive immediate label, exact value
and role, actual root/source and input focus, raw/VM exact expected
whole edit-only draft/default/owner/capture/timeline and empty queue.
Both actual IME signals must be known and agree; shown means one real
owned bound input-method window and actual Activity insets true.
No Back or no-key exit from unknown, discordant, unsafely focused,
incoherent or changed owned geometry. Even false/false with the exact
just-tapped editable still focused remains pending, not already-clear.
If actual bound IME is shown with exact current focus/value/ownership
in two fresh agreeing snapshots, send the original sole physical Back.
No repeat if the IME reappears. Before a no-key exit, both actual
signals must be absent (zero visible IME windows, no ID, actual
nullable insets false) with positively absent actual input focus,
same current owned proof continuously observed for >=500ms, and final
fresh exact clear reproof. After the one Back, use the same 500ms
stable clear proof, now permitting only the exact acted field to stay
focused or no actual input focus; never alternate focus. Any unknown
or unstable observation resets clear stability. Final reproof includes
fresh actual native/IME/windows after full field/focus and raw/VM
scope. Closed evidence links the real signal counts and presence,
actual before/after focus, stable duration/observations and original
key outcome, with no raw identities or extra time.
The 501-specific retained-source input/Back, focused default, normal,
live and all other keyboard routes are unchanged.
All other keyboard-dismissal callers, invalid-save refusal, valid save,
sync, web/cleanup, earlier inputs, focused, ordinary and physical/live
gates remain unchanged.
Emit a closed phase-only receipt with fixed per-clause booleans,
source/role counts, synthetic bounds, exact higher-window proofs and
elapsed/stability; rejected unknown/foreign/competing/source/IME
predicates cannot count as action. No raw identity/path or arbitrary
text exported.

The exact integrated local artifact 18163591783 at 20a3a9fd (SHA256
9f079c8c98f35029f1bdd4cd3d23850050a0cb39ee480c559c0791251df9c087)
proved native default confirmation, all three timer starts, the real
post-return reveal and one actual 501 SET_TEXT, exact readback, one Back
and actual invalid-save refusal. The following ordinary correction's
single physical field tap returned, but the prior focused-field readiness
failed before any correction text action; the failure screenshot showed
the numeric IME and a cursor handle. Only the local integrated correction
after the actual error appears, refusal gate and error-dismissal wait has a
separate scoped retained-source path: capture the current whole unsent
raw/VM draft with 501/10, same owned third 45-second timer, default10 and
empty queue. Keep its original ordinary reveal and sole physical tap;
bind a NEW independently refreshed current real Activity root/list/load
source, strict full geometry >=48dp, both actual IME clear and no higher
window or dismissible interference. Never assume the pre-refusal source
survived. Use the existing scoped semantic load input and existing
five-second pre-action clock with exact current 501 and the one actual
SET_TEXT14, exact same-source readback14 and pure whole draft edit in
the existing separate readback clock. Same source, actual unique focus,
native root/token/window, actual IME, exact label and positive higher
ownership proofs remain mandatory; the audited own cursor-handle
exception is non-coordinate only. Existing bounded read-only re-arm
and peripheral rules are unchanged. For correction only, the existing
five-second Back clock also requires the established ordinary 500ms
stable actual clear interval: a no-key completion requires actual no
input focus as well as both IME signals clear, one Back is admitted only
when the exact owned field and actual bound keyboard remain shown;
never send a second key. After keyboard disappearance no higher-window
exception is allowed. Require distinct actual refusal, physical tap,
input14 and Back receipts, original field receipt and unchanged
subsequent valid save, synchronization, web and cleanup. The original
501 path and earlier ordinary inputs are unchanged; no physical/live
or product gate is replaced.

The exact local integrated artifact 18165272035 at c700a979
(SHA256 c0da35111150357946a31c51d643d477ef3a740fa3320b06fd333a1b766736cb)
showed an actual fully positive FOCUS sample at 411 ms (list bottom483)
followed by a FOCUS_NOT_READY at 618 ms (same field, list bottom616),
with only the compound direct/retained context and current-tree checks
false. This does not establish which underlying constituent failed.
Only initial local INVALID/501 FOCUS, before any SET_TEXT or existing
locked rearm, can discard a complete incoherent observation after a
prior complete positive ready key. Explicitly prove the same actual
root, list, editable and current label sources; both independent
current source reads, full reciprocal refreshed owned enumeration,
same nongeometry roles/payload/actions/focus and exact whole raw/VM
scope, native Activity, actual bound IME and same known native handle.
The only admissible mismatch is positively explained actual changed
list viewport geometry/current path/rect; field and label stay fully
contained >=48dp in prior, direct and enumerated current root/list.
A list childCount mismatch is admissible only when the old direct
list exactly matches the prior coherent list and the new actual
enumeration's count matches its actual traversed direct children.
Root/load counts and all other nongeometry clauses remain strict.
Discard the entire mismatched observation, reset stability, require
the next fully coherent actual key and lock it for a new >=200ms
stable interval, within the original shared 5s and max3 budget of
existing read-only re-arms/peripheral discard. No action, omission,
fallback, new tap, retry, extra deadline or correction-path change.
The artifact's integrated default post-confirm trace also had a
last incomplete modal/window sample at 165ms despite an authoritative
closure predicate true at195ms. Within the existing integrated-only
post-confirm wait, require the same complete positive actual final
sample AND original predicate: old modal absent, one actual active
owned native Activity application window/tree, action and modal
content absent, raw/VM default10 and exact current same unsent
owned draft/third14/10, owner/capture/generation, continuous exact
second timeline, queue empty, VM resumed/focused without error/busy.
The separately closed final sample equals the last diagnostic sample;
each earlier diagnostic retains the exact typed schema, explicitly
nullable unavailable observations, and a bounded nondecreasing clock.
No incomplete old sample may count. The FOCUS viewport discard and
next locked coherent key also require the refreshed actual owned root
rectangle to equal the enumerated root bounds, never a mixed root
geometry. Focused, normal and live routes
retain their original predicates.

The exact local integrated artifact 18166588154 at 7625bf53 (SHA256
a153ae0caac24055ed0ce5ba844a013ff12079d9a5b74da797c0e9a6dbaa6be8)
proved the new complete actual integrated default closure sample at
276ms and exact initial local501 FOCUS at396/531ms. It then recorded
an explicit provider refresh=false at722ms for a known same owned
actual source, depth7; the former broad actionable/ancestor set
classified it critical and the passive-leaf predicate false. The
actual failed role is unknown. Only initial INVALID/501 FOCUS after a
prior complete actual ready key can discard this separate incomplete
scan. Defer classification until that explicit refresh=false, known
prior source, same actual window/ownership on both sides. The
previously positively refreshed actual parent must be the same prior
parent, with exact full role/payload/actions/geometry; independently
enumerate its actual children by equality, not cached path, require
one uniquely reciprocal actual child at the exact index, a separate
successful provider refresh and exact prior/current role/payload,
actions/focus/geometry of the same actual source, then final refresh
of the parent/child and unique reciprocal relation. No action occurs
on this source. A generic actionable node/ancestor is neither blanket
allowed nor the same as an actual protected endpoint. Construct the
six exact prior actual parent chains from retained root/list/load and
actual load-label/reps/reps-label identities in the complete previous
inventory; re-prove every current actual chain and exact actual same
source membership, including when the failed node itself is a
protected endpoint or ancestor. Reprove all exact critical current
root/list/load/label/reps geometry, actual app root/input focus, native
Activity/token/IME/known higher marker and whole raw/VM scope/queue;
re-read the recovered source and parent by actual identity. No
geometry/path waiver: an independently refreshed changed source is
not pollable under this exception. Discard the ENTIRE incomplete
enumeration, no omitted node, reset >=200ms and require a fresh
complete actual tree with the same exact positively re-proved locked
key, positively finding the recovered actual source/parent and six
endpoint sources/ancestries again in that complete refreshed inventory,
before the original one SET_TEXT. No second initial recovery after
this lock and no separate budget: shared existing max3 and 5s with
the other old re-arm/peripheral/viewport paths. Correction, other
phases, actual refusal/save/sync/web/cleanup and physical/live gates
are unchanged.

The exact local integrated candidate 10bc2808 artifact 18183896268
(SHA256 a93f30695e67ed16fdb2d8089c686c9e70f6b558c1d42f0f848959cf498b69a6)
proved initial INVALID/501 FOCUS ready at365/509ms; at670ms one known
owned depth7 source returned refresh=false, prior dismissable true
and outside all six actual endpoint chains. Its actual same parent
refreshed, but exact prior parent equality failed, so no child search
or SET_TEXT occurred. The previous report does not establish why the
parent changed or that a dismissible subtree disappeared.

Only in this same initial local INVALID FOCUS scope, after a positively
complete prior ready key and before any action, a separate source-specific
**structural absence** discard can be considered. It requires the exact
prior enabled visible dismiss-only View (ACTION_DISMISS and one explicit
accessibility-focus action, no input/edit/click/scroll/long/accessibility
focus), exactly one prior known passive leaf child and neither source
in any of the six actual protected chains. The actual same refreshed
parent's *only* allowed change is childCount minus one; independently
refresh and re-prove its actual reciprocal ordered surviving children by
source equality and exact role/payload/geometry, with only the deleted
sibling's positively derived path offset. A different parent, unchanged
count, a different payload/geometry/role/action, reordered/replacement
child, unknown scope or incomplete proof still fails closed, with
bounded fixed-field comparison diagnostics. No product attribution
(e.g. a Snackbar) is implied.

This proof grants only an entire incomplete scan discard and the same
shared stability reset, never acceptance or input. The next COMPLETE
independently refreshed reciprocal owned tree must have exactly the
previous inventory minus the two positively absent sources: every
other actual source identity, actual parent link, ordered reciprocal
path (with only the proved sibling shift), payload, role and geometry
unchanged except that exact parent's count. Re-prove the parent again
and its surviving actual children, all six exact source/ancestor
chains, exact previous ready key, all original geometry/label/focus,
current native IME/higher/sibling gates and exact whole raw/VM scope.
The two removed identities must not reappear in any subsequent complete
pre-action observation. Only then can the old >=200ms stability,
FINAL/ARMED and original single SET_TEXT prove success within the same
five-second deadline and combined max3 re-arm budget; no additional
sleep, input, retry, correction, action on the dismissed source, or
separate recovery budget. The existing exact rebound and viewport
proofs and their receipt schemas are unchanged. The new separate
sealed disappearance receipt requires every positive proof flag and
exact count/time relations; malformed/partial/mixed receipts fail.
Pure identity/order/path/role/budget negatives and old source invariants
run before the local device test and do not establish installed acceptance.

Pinned references: Google Maven compose-bom/2025.04.01 POM and official
foundation-android/1.8.0 and ui-android/1.8.0 sources JARs. The source-audited
files are AndroidCursorHandle.android.kt, AndroidSelectionHandles.android.kt,
SelectionHandles.kt, AndroidPopup.android.kt, ViewRootForTest.android.kt,
RootForTest.kt, SemanticsOwner.kt, SemanticsConfiguration.kt,
SemanticsProperties.kt, AndroidTextToolbar.android.kt and
AndroidComposeViewAccessibilityDelegateCompat.android.kt. Local pure
admission and closed receipt validators include negative marker, role,
token, alternate-focus, physical-count and real-event-shape controls
before installed-device work; they do not claim installed acceptance.


### Physical third-load focus diagnostic (read-only)

The installed real-service run at `1e5f0a21` reached the first re-added
third-series load field after actual removal/addition and two twelve-second
starts. The original generic same-node focus predicate timed out before
SET_TEXT; the failure image shows the numeric IME and the outlined field,
not proof of an accepted accessibility identity. Normal and compact countdown,
pause, expiry and alert evidence do not waive this later input gate.

Only that first non-alternate third LOAD14 call buffers its actual pre-tap
window/path/bounds and scope. Its original five-second wait reads exactly
one app tree per poll and runs the unchanged `visible && editable && focused
&& exact literal` predicate. From that same snapshot, diagnostics retain
at most seven changed redacted shapes and a final shape: fixed root/window
exception categories, exact-literal and editable/focus counts, known
candidate/ancestor flags, same-path/bounds and immediate-child relations,
and IME/list geometry. No arbitrary tree text, identities, native token
values or exception messages are exported. Raw/VM owner-generation, draft,
second twelve-second rest, default12, queue and native-view/token equality
are booleans captured before the tap and after the wait, outside its clock.
Unknown scope is null, not an accepted fallback.

There is no second tap, input, tree per poll, retry, extra wait, deadline
extension or changed resolver. Observations never determine admission.
The observation flag is restored and one diagnostic receipt is flushed
after the wait succeeds or its original exception propagates. The existing
strict focused-field read, SET_TEXT, readback, keyboard dismissal, save and
all later gates remain unchanged, as do alternate local routes.

`python3 android/live-qa/check-physical-focus-diagnostic.py --self-test`
checks the closed redacted schema, negative controls and exact source
placement; the local runner executes it before device work. It validates
only diagnostic shape, not input correctness. The original standalone
**Local Android timer diagnostic** manual selector (`local_timer_qa=true`)
is available only if GitHub can dispatch that workflow from its default
branch registration. While the workflow exists only on the candidate branch,
use the already registered **Browser Gates** dispatcher on the exact
`codex/android-native-rest-flow` branch in `metalfurius/gym`, with
`local_physical_timer_qa=true` and **all three** live flags explicitly false:
`android_native_qa`, `real_firebase_qa`, `real_editor_qa`. Inspect the actual
branch form and a single newly created run; never substitute a live run or
an API retry if the new field is unavailable. The same-commit reusable
workflow receives only its explicit boolean opt-in, no inherited secrets.
It independently checks the original caller workflow ref, event, repository,
branch and raw dispatch strings. Any invalid or combined local request
rejects and cannot run any live gate. The original browser matrix is skipped
only for a valid local-only dispatch (or its existing live-only condition).
When the new optional flag is false/unselected the previous job conditions
remain unchanged. Both manual local routes select the original physical path
against `demo-gym-sync` Auth/Firestore emulators and the isolated `.timerqa`
build; no real-service signup is needed for diagnosis. Automatic PR135 runs
retain their separately labeled accessibility-page route. Neither local mode
replaces the full installed real-service, shipped-upgrade or physical-user-
device release gates.

The actual compact physical run at candidate 1fba99bcf lost the Activity
foreground immediately after a derived-gap reveal for the exact non-row
REMOVE_LAST control. The prior 320×640 receipt showed system gesture
bottom inset 32px, old safe bottom 584px and one 184px drag from y582 to
y398. That temporal observation does **not** establish OS interception.
Only the compact physical non-row REMOVE_LAST/ADD_SET **derived** fallback
(after the unchanged fixed-lane search is exhausted) now intersects the
original safe region with the actual same Activity Window/decor/token's
per-side maximum of system gesture, mandatory system gesture, tappable
element and navigation bar insets plus a 48dp margin. This rejects the
old y582 endpoint (new exclusive bottom 560 at that actual geometry)
while preserving a safe y553 endpoint if every other original predicate
also holds. The bounded candidate search prefers greatest minimum
system clearance, then the original travel and upper-endpoint tie break;
unknown or changed inset/owner/window geometry and incomplete search fail
closed. The old 96dp minimum, 240dp maximum, seven slots, five-second
shared deadline, exact control/list/root identity, padded passive endpoint,
higher-window/dismissible-overlay and original physical gesture gates
still apply. Fixed, row-correction, normal and accessibility-page paths
are unchanged. No alternate navigation, relaunch or retry after reported
scope or foreground loss is permitted.

Only the actual admitted derived gesture arms the existing passive
Window.Callback observer. It delegates each MotionEvent exactly once and
returns the original result, restores the exact former callback, and
records fixed-category DOWN/MOVE/UP/CANCEL/OTHER counts, at most the first
31 plus final events, scope/focus before/after/settled and bounded observer
failure/overflow flags. Missing or cancelled delivery is diagnostic
unknown, not proof of OS interception, movement, or a passed workout.
No arbitrary window text, owner ID, foreign content or extra physical
gesture is collected. `bash android/live-qa/verify-physical-gap-admission.sh`
runs exact pure geometry/scope/identity and closed receipt/source negative
controls before device work; these do not replace the real installed gate.

`python3 android/live-qa/check-local-physical-route.py` exercises the actual
caller/callee condition expressions over the typed and original raw string
flags, exact ref and caller, legacy default/direct routes, forks, missing or
malformed raw flags, and combined forbidden live selections. It checks the
closed caller permission/argument shape and the existing demo-only emulator
invocation. These source-level controls run before the local build; they are
not evidence of an actual GitHub dispatch or installed acceptance. GitHub's
[reusable context reference](https://docs.github.com/en/actions/reference/workflows-and-actions/reusing-workflow-configurations#github-context),
[contexts](https://docs.github.com/en/actions/reference/workflows-and-actions/contexts)
and [event reference](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#workflow_call)
explain caller context and dispatch string inputs. The [same-repository
reusable workflow reference](https://docs.github.com/en/actions/how-tos/reuse-automations/reuse-workflows#calling-a-reusable-workflow)
selects the same commit, not a moving default branch.

### Initial invalid-load post-action incomplete readback

The installed initial 501 flow may encounter a null child slot while independently
reacquiring an actual retained list/load ancestry after its one `SET_TEXT`.
Treat only this exact local post-action observation as not ready once: the whole
partial direct map is recycled; the prior complete ARMED inventory must identify
both the refreshed owned child and its actual parent, with the old reciprocal
relationship, valid equal child count and actual current slot/depth. The same
bound native root, both actual IME signals and exact edited raw/VM scope must
already hold. A missing slot does not identify a source; it is never skipped.
The original five-second readback and existing equal complete READBACK and
FRESH_READBACK pair still prove the retained editable, full geometry, role,
label, higher-window, native IME and final whole edited scope. A second null,
unknown/foreign relation, other mode or other exception fails the original gate.
No extra action, navigation, input, retry budget or delay is introduced. An
optional strict receipt records the one discarded observation and only the later
complete equal pair; it cannot substitute for any previous receipt. When unused,
the prior exact receipt is unchanged.

The focused default-input failure envelope additionally keeps at most seven
changed numeric geometry shapes and a final sample, from its existing failed
observations. Root/native/app-window/field/intersection/IME rectangles and the
two root containment clauses separate the actual required root gate from the
old diagnostic-only IME/intersection relation. No extra UI read or readiness
predicate is added; successful receipts and prior state sampling stay unchanged.

### Exact local physical first third-set weight input

After the two real 12-second starts and real third-row re-addition, the explicit
local physical first `14` load entry can expose the same exact label on a passive
immediate child of its focused editable. The first and final existing click
snapshots continue to require the original direct editable before the sole tap.
The final snapshot retains actual reciprocal root/list/editable identities,
physical owner generation, the whole raw/VM draft, three rows, empty queue,
actual second 12-second timeline, default 12, native root/token and both real IME
signals clear. No extra tap, navigation, label action or fallback is admitted.

Only this exact local mode uses the existing focused workout field resolver on
the original post-tap observation. An early focused field cannot stop the
original five-second wait until both actual IME signals are shown and match the
unique nonintersecting keyboard in the same owned tree/native sample. The
original same-node generic predicate is still independently recorded in its
passive diagnostic and may legitimately be false when the strict actual
immediate-child proof succeeds; its separate strict stage is truthful. Before the single
existing SET_TEXT, independently refresh the actual root/list/editable, its
reciprocal ancestry and actual focus/label, whole unchanged scope, actual dual
shown IME, and same current owned windows/geometry within the original five
seconds. The original five-second readback must prove exact visible 14 and whole
expected Capture.editSet raw/VM, actual same retained root/list/editable, full
same tapped geometry, actual unique focus, reciprocal label, dual shown IME and
fresh current window metadata. The existing ordinary bound keyboard dismissal
then proves the same actual source/list and exact whole edited scope through at
most one physical Back or a positively clear/no-focus state, using the existing
500ms clear stability and original five seconds. All previous alternate
accessibility and generic physical/nonlocal paths retain their existing gates.

Only the local compact physical validator requires the separate
`physicalFirstLoadInput` and `physicalFirstLoadBack`; neither can fill the
alternate `localWorkoutFieldProofs`, and the old original predicate diagnostic
is not an acceptance receipt. A receipt must bind mode, field, exact pre-tap and
readback geometry, readback label role, actual same owned identities,
raw/VM/queue/timeline scope and the unchanged complete ordinary IME proof.
Both focus-ready and actual armed dual-shown geometry and elapsed stamps use
the same original five-second input clock, with actual armed passive-label
action proof when applicable. A late keyboard cannot consume a second wait.

### Local Doze policy preflight is not installed alarm acceptance

`python3 -B android/live-qa/test-doze-policy-preflight.py` verifies only the pinned
Android16 policy parser and fail-closed read-only collector. The runnable
`doze-policy-preflight.py --collect emulator-N` checks API36 disposable identity,
reads effective idle/alarm policy, and proposes a real-time test duration within
a bounded job budget. It does not touch any app, account or device settings and
always labels actual Doze/delivery proof false. Synthetic fixtures are not a
captured emulator transcript. See [the staged Doze protocol](android/live-qa/DOZE-PLAN.md).
`setAlarmClock` normally prevents/exits deep idle near the alarm: force-idle
INACTIVE is not a Doze pass, even when a cold notification arrives correctly.
An eventual same-generation actual IDLE-to-natural-prewake-to-delivery test must
first observe effective policy, exact pending alarm and actual independent idle
state, then wait real time without clock/policy changes or rescheduling. It
requires separately reviewed local-only fixture/instrumentation, may take >30
minutes, and is not implemented or dispatched by this preflight cut. Existing
physical/keyboard/live/release gates remain unchanged.

The explicit Browser Gates `local_doze_venue=true` manual-only flag runs the
separate no-APK/no-account venue workflow. It verifies one genuine force-idle
attempt with actual DeviceIdleController and PowerManager state agreement over
>=500ms, rejects foreign wake alarms, and verifies restoration. Fixed venue
receipts cannot certify app alarm delivery. The host-only tests
`python3 -B android/live-qa/test-doze-venue.py` cover false acknowledgement,
INACTIVE/false state, uncertain mutation cleanup and restoration failure.

A separate `long-doze` local demo scenario and reusable manual-only
[workflow](.github/workflows/android-local-doze-alarm.yml) provide the actual
long AlarmClock harness source. Browser Gates now has an exclusive explicit
`local_doze_alarm=true` selector; source admission is not a runtime pass.
Physical normal-device start is via existing actual-touch guard (Compose rule
only for start, not real elapsed proof), then cold process/IDLE/event-log/
notification host observation and headless same-generation persisted readback.
Synthetic fixture IDs/credentials and raw shell logs stay private, fixed receipts
only; fail closed at unknown format, no alternate idle clock or policy overrides.
`python3 -B android/live-qa/test-doze-alarm.py` tests the source-defined parser
contracts. Kotlin compile, actual device/notification and clean emulator
restoration still require exact reviewed execution.

### Exclusive local Doze dispatcher

Use the already registered Browser Gates workflow on exact branch
`codex/android-native-rest-flow` in `metalfurius/gym`. Select exactly one
of `local_physical_timer_qa`, `local_doze_venue`, or `local_doze_alarm`;
set the two other local flags and all three existing live flags explicitly
false. A malformed or combined local request fails a lightweight reject
job and cannot open any live gate. Only a valid local selection skips the
ordinary browser matrix; with local flags false/omitted, the original
manual/live and PR/push behavior is unchanged. The actual workflow_dispatch
typed Boolean / raw true-false string contexts are platform-normalized;
the source matrix models Actions coercion and forbids missing/inconsistent
selected or required raw strings. Each local reusable callee is selected
from the same commit, independently checks exact caller/ref/raw opt-in,
and does not inherit secrets. Venue remains no-account/no-app; the long
alarm route is a separate manually triggered local-only standard public
runner at most 60 minutes, not an ordinary CI or release gate. New source
contracts reconstruct the exact previously reviewed physical workflow
blob before checking the earlier immutable legacy hashes, and exercise
caller/callee routes and negative selections. Source checks are not proof
of a real dispatch, Kotlin compile, AndroidX no-restart compatibility,
Doze, alarm delivery or release.

### Local physical second-row shallow bottom correction

The exact local physical second-series reveal observed a fully root-contained
start parent extending 14px below the viewport, plus the already required 4px
row margin. That 18px clearance deficit is not an 18px actual clip. Only this
explicit local physical row-one target can use the existing shallow correction
when its actual bottom clip is at most 16dp and required clearance equals that
clip plus the original row margin, with the original 16dp-deficit rule retained
for every previously admitted case and all other routes. The existing actual
48–64dp/16-step candidate, padded endpoints, same fresh geometry/deficit,
required 300ms settle, seven slots and five-second absolute deadline are
unchanged. No additional tap, gesture, retry, deadline or alternate acceptance
is introduced. Numeric controls preserve every legacy threshold and reject
wrong-mode/row, overlimit clip and inconsistent clearance. Installed motion and
fresh fully visible target proof remain mandatory.

### Initial invalid-load post-action passive refresh readback

The installed initial 501 edit may succeed while a subsequent provider refresh
fails inside the complete owned readback tree. A prior failed run did not
identify the source subtype, so there is no generic retry or presumed harmless
node. Only an observed false refresh of the same actually owned known prior
passive nonaction leaf, outside every prior critical or actual endpoint ancestor
chain, can nominate a single discarded readback. The existing independent
child refresh, same parent identity and reciprocal unique path/index must prove
the same prior/current parent child count and nonaction role. Missing, foreign,
critical, unknown-role, replaced, mismatched-success or second failures remain
failures with bounded categories.

This shares the one already existing initial post-action discard limit with the
known direct null-slot readback. Both cannot occur in a successful receipt.
The partial enumeration and retained direct map are released entirely; exactly
the original wait and deadline remain. Every later complete scan must contain
the actual same passive source and reciprocal same parent/path/count without
silent disappearance. Both original equal READBACK and FRESH_READBACK ready
snapshots additionally re-prove that source outside all six current endpoint
chains, and the original final exact edited raw/VM scope still holds.
The optional separate receipt requires both successful current source proofs,
exact provider category, chronology and final scope, never diagnostic-only
or incomplete evidence. No extra tap, SET_TEXT, rearm, wait or deadline.

### Local Doze venue observation does not admit an alarm budget

The first Stage B attempt on exact 3406ad57 (manual run 52663370720) failed
`policy-exceeds-job-budget` before any mutation, with no numerical policy receipt.
A fixture-free venue now uses the same canonical read-only policy parser and
single API36 emulator identity checks without planning a timer. Its closed
schema-v2 receipt retains actual H/Fmin/Fmax and source/dump hashes even if a
later state check fails, with explicit false alarm-budget evaluation/admission, delivery
and app/fixture flags. Venue-only success still requires the original no pending
foreign wake checks, one actual force-idle, independent stable DIC/cmd/power and
battery observations, exact restoration, and closed replay. Stage C's separate
alarm planner, budget cap, duration/reserve and remaining-job checks are unchanged.
Read the real numeric policy before proposing an independently reviewed longer
manual standard-runner alarm job; never change Android constants to fit.

### Local Doze authoritative PowerManager state scope

The second actual venue run on exact b3c8d75b observed effective H=3600000ms,
Fmin=120000ms and Fmax=900000ms, but failed state-field-not-unique before any
mutation. The exact raw duplicate subtype was not retained. Android 16 AOSP
`PowerManagerService` (blob bef505867a14a761791aab7a04a7849766bd794f) prints the
canonical state before Settings and Configuration; `BatterySaverStateMachine`
(blob 4d63fdf4570458fc9fbd416407fa2f4d66b3b194) separately prints mIsPowered.
Validate the exact unique headers, authoritative state fields and known
subordinate scope, rejecting unexpected or malformed duplicates with fixed
bounded failure categories/counts. No selection by global first/last occurrence.
All independent DeviceIdle/cmd/power/battery, no-wake, one force, stable-state
and restoration requirements remain. This is a source-backed parser correction,
not proof that the next actual venue run passes or that an alarm was delivered.

### Local Doze manual long alarm uses one bounded actual job window

The exact b3c8d75b venue inspection measured H=3600000ms, min fuzz120000ms and
max fuzz900000ms. The unchanged max(H,Fmax)+180000ms rounded-up planner therefore
requires 3780 seconds (63 minutes); the separate manual-only public standard
runner ceiling is 100 minutes, with the original 600-second setup/cleanup and
60-second terminal reserve. Initial actual setup may use at most 1560 seconds.
The standalone default remains 3600 seconds. A private paired monotonic/epoch
job window derives the remaining initial budget rounded down, is reused
unchanged through all repeated plan/host/post/cleanup phases, and rejects drift,
expired or forged windows, and insufficient actual remaining before due plus
240-second post/restore allowance. Only long-mode instrumentation is bounded by
that original window. Fixed redacted replay requires the exact computed duration,
admitted budget and remaining allowances, unchanged alarm and cleanup proof.
No device policy override, no renewed job reservation, no ordinary gate change,
no paid runner. Actual venue PASS is prerequisite to the separate alarm run.

The exact d46716d1 venue run separately passed actual independent IDLE/cmd/power
samples at 0/326/586ms with exact restoration (artifact 18205403450, both judges).
It remains no app/fixture and no alarm-delivery proof.

### Exact local physical second-row absent cadence and margin-only correction

An installed second-row reveal had two genuinely absent-row 159px interior
swipes, then an exact fully contained action and label ending at y613 in a list
ending at y616. The original 4px final margin still requires one pixel of
clearance. Only the exact local physical second-row route may use the existing
short shallow correction for this fully contained margin-only deficit of
1..rowMargin. All original row/label/root/list geometry, padded endpoints,
fresh target equality, final four-dp clearance and stable settle gates remain.

For this same exact local route, only when both the existing original and final
snapshots show no target row, no resolved action, no exact predicate literal at
all (not ambiguous or clipped), and the unchanged selected fixed forward/down
lane has padded-clear endpoints in both snapshots, use 24 steps on that same
lane instead of 32. The conservative reserve is 24*60ms plus the unchanged
300ms settle, based on the observed worst 1848ms/32-step gesture. A margin-only
correction continues to use the old shallow 48–64dp/16-step candidate and
16*60ms plus 300ms reserve. No extra gesture, time, slot, tap or earlier reached
condition is granted. Both modes have a closed optional diagnostic candidate
receipt; a candidate/gesture alone never proves the row was reached. The actual
old fresh full target and actual second-row tap/start proof remain mandatory.

### Exact correction-only post-action stale-text readback

Two installed correction readbacks after the one actual 501→14 SET_TEXT
reported an unequal direct nongeometry key while the complete current tree
and exact edited raw/VM scope reported 14. The historical aggregate cannot
identify the differing direct field or explain the cause. It remains red.

Only in this exact local alternate correction's existing post-action pair
wait may a complete current observation be discarded once when its actual
direct retained editable Node is exactly the accepted ARMED pre-action
Node (501), the complete independently enumerated current Node is exactly
that same Node with only text changed to 14, and all other original current
source, focus, reciprocal label, geometry, higher window, bound native/dual
IME, handle and exact edited scope predicates are positive. Exact configured
scope, stage, prior coherent ARMED key and absolute old five-second readback
budget remain. Unknown/multiple/different mismatches fail closed with one
fixed redacted diagnostic, with no inferred historical subtype.

The discarded observation never advances acceptance, label binding, current
tree or ready key; its actual sources are recycled. The one shared post-action
discard budget remains mutually exclusive with the initial501 null-slot
and passive-refresh modes. No extra action, navigation, sleep, time, or
observation loop is granted. Only the original two complete equal strict
READBACK/FRESH_READBACK samples and final exact edited raw/VM scope can close
the separate optional correction receipt, whose absence preserves the old
schema. A discarded sample alone is not success.

### Local Doze long-start fixed diagnostic, not lifecycle correction

Exact long alarm 373daaf4 run 52668026813 failed the single startLocalDozeAlarm
instrumentation test with IllegalStateException after local guard, fixture,
offline and build isolation passed. Only runner1.6.2 generic TestExecutor
frame onStart:463 was recognized; raw messages were not retained or exported.
No host/registration/kill/force/prewake/delivery proof, exact local teardown.
The original no-restart process, normal Activity launch, physical touch,
assertions, scope, timer, alarm identity and actual job budget are unchanged.
The exact long-start method alone has best-effort fixed constructor/outer-rule/
Before/body/cleanup/rule-exit checkpoints via AOSP pretty stream status; closed
redaction emits only valid ordered enum prefix and exact source-known framework
class/file/method categories/lines. Missing, malformed, contradictory or
truncated trace is unknown, never success. Other installed fixture receipts
retain their existing schema. Use the resulting diagnostic to establish the
concrete cause before modifying Activity/lifecycle behavior.

### Session-only IME viewport and actual physical numeric regression

Installed compact320/150 physical evidence from ed8f showed the first two
real 12-second starts succeeded, but the third-set focused LOAD field occupied
[34,330,155,400] while the actual numeric IME began at y395. The bottom
outline was genuinely obscured in the owned screenshot and the same retained
focus persisted to the original five-second timeout. This is a product layout
issue, not merely an old selector failure.

The edge-to-edge Activity already uses adjustResize. Consume the existing
Scaffold content padding only for Session, then apply one remaining IME inset
to the weighted scrolling slot, not the pinned banner. Four dp of extra
bottom clearance exists only with a positive actual bottom IME inset. The
actual LazyColumn inside the slot fills its available viewport, retains the
same list state, coordinates and content padding. Before IME the layout and
anchor behavior remain unchanged; no app-specific animation, focus action,
timer code, data operation or additional scrolling loop is introduced.
Compose Foundation's ordinary focus relocation on viewport shrink is used.

The exact local physical third-set LOAD14 and immediately subsequent REPS10
now use one same retained root/list/editable source proof from each original
sole physical tap. The latter is eligible only after the actual load14 input
and Back receipt, with exact current raw/VM draft weight14, same owner/capture,
second set's twelve-second timeline, frozen queue/default and one precise
Capture.editSet operation. The original tap path and full rectangle are kept;
actual current vertical relocation of the same width/height and horizontal
bounds is validated against the real retained source, reciprocal path/label,
actual focus and exact role. No generic or alternate selector is widened.

The existing same-clock focus, final pre-action and readback samples must
show a fully contained current field/label (at least48dp), real bound dual
IME, actual shortened list at least4dp above the IME, and the actual pinned
second timer visible above the list and not obscured. Current source, scope,
IME and higher-window checks remain mandatory before the sole SET_TEXT and
on exact whole raw/VM edit readback. The existing at-most-one Back and stable
clear proof observes the same actual source/current geometry before/after,
not an obsolete screen rect. Separate mandatory LOAD14/REPS10 receipts and
negative schema controls prohibit cross-mode, stale/partial/foreign, size,
overlap, missing pin, false margin, unfinished Back, or unproved states.
The original five-second budgets and one tap/SET_TEXT/Back maximum remain;
no extra test swipe, semantic input, focus action or wait loop is added to
an existing field flow. Earlier diagnostic and source gates retain their
exact prior hashes through a pinned, closed source projection.

Existing installed normal411/100 timer/pin and normal synthetic load/reps
layout coverage remains mandatory; actual numeric IME interaction is measured
in the compact worst-case route, not claimed for normal installed mode.
No APK or release acceptance follows from source checks alone.

### Local Doze direct actual normal Activity start without Compose test teardown

The exact ac86 long run artifact 18208666429 observed all 33 body checkpoints
including real timer/visible counter, exact alarm registration, private fixture
and Home, then failed the single JUnit test in the official Compose1.8.0
AndroidComposeUiTestEnvironment finally (ComposeUiTest.android.kt:430
`testCoroutineScope.runTest {}`). No accepted host/cold/Doze/delivery proof.
The exact IllegalStateException subtype and specific Home causality are not
proved. Use only a dedicated LongLocalDozeJourneyTest for the actual long START.
It directly binds the already normal-launched MainActivity in the same
--no-restart PID using public WindowInspector and ComponentActivity1.10.1
ViewTreeLifecycleOwner (lifecycle-runtime2.9.0 public extension), re-proving
same native window/decor/token and exact native/platform accessibility source
and current owner/Activity before actual UiDevice taps. No ActivityScenario
close/dummy Activity, Compose test coroutine or semantic input. Exact unique
literal/parent, full root/list/owned active-and-focused window min48dp,
whole-target clear of higher/nonancestor dismissible overlays, no dismissible
action/label/nested action, two fresh stable target and own-window snapshots,
one physical click each. Current owner/VM/DB exact draft and empty queue
are re-proved, and no active rest is permitted before the three taps.
A source-known fully fit collectionInfo(-1,1) LazyColumn may prove a fully
contained tap only; scroll requires an actual scrollable viewport, measured
clear interior lane wholly inside the owned window, and at most three gestures
within the original 5s including a conservative 24*60ms and 300ms settle
reserve and post-input deadline verification. Preserve all original real timer/pin, owner,
fixture, PNI/AlarmClock, permissions, offline, Home and private registration
checks; same actual PID and registration after successful JUnit exit before
normal kill, force-idle, natural prewake and delivery remain mandatory.
No clock/policy override or failed-test waiver. The historical Compose start
is not an admitted dispatch path. This cut has no actual runtime claim.

### Independent bounded local physical second-row navigation clock

Installed manual physical f765 evidence again stopped before reaching the
second control, before any first numeric field input. Two old 159px/32-step
interior fixed-lane swipes completed in 1442ms and 2310ms (about 72.2ms/step
worst). A fresh shallow bottom correction was positively resolved, but
only 172ms remained in the original five-second reveal budget. The actual
candidate was not injected. The first rest/pause/expiry/alert proofs were
not the cause and no additional IME result is inferred from this run.

For exactly the existing local demo physical expected second row (ROW1
zero-based; not alternate/normal/focused/live), give navigation its own
absolute 10,000ms clock, seven original slots and explicit at-most-three
actual swipes. The physical steps, fixed safe lane selection, conservative
padding/target/owner/window/geometry predicates, original 4dp final row
margin, 200ms stable row and 300ms real settle are unchanged. Only this
route uses 80ms per-step admission reserve plus that same 300ms settle.
A completed gesture must still leave the original absolute clock valid;
no retry, additional slot, fourth swipe, action, renewed clock or product
change. Other reveals still use the original 5000ms budget. The direct
start, raw/VM/timeline, pinned-clock SLA, actual rest/notification/measurement
and all subsequent input/save/sync gates begin as before after actual reveal.

A separate mandatory localSecondRowNavigation success receipt is emitted
only after the actual stable interior ROW_REACHED proof, regardless of
whether zero swipes were needed or the bounded old diagnostic list is full.
It records actual monotonic start/finish/deadline and scoped exact limits,
actual swipe count and original redacted attempt chronology. Its validator
requires the final current full 4dp row/label and prior identical settled
geometry, actual source-owned scope, original stable evidence, accepted
safe swipe candidate delivery and real 300ms settle chronology; missing,
wrong-mode, excess, expired, clipped or partial records fail. A failure
keeps a separate diagnostic and never asserts success. Historical 60ms
optional shallow/cadence receipts remain exact absent the new explicit
local budget marker. Source projections retain all prior exact goldens.

### Bounded Gradle heap for disposable four-APK local QA

The integrated local run 52674850453 at exact head
`2a6a56a98ca2ce7c958d8245ceb6b6aa91c2dc3f` failed during
`:app:packageRelease`, before its emulator. Redacted build diagnostic
artifact 18209742475 (SHA-256
`97dbc65641f76ce77e6e5012afe9a1dd8d564b150a0eae7e5f54fdbaaea9ae53`)
records the actual failed Gradle exit, nested outOfMemory alias and heap flag.
Available runner memory before the build was about 14.9M KiB. AGP 8.9.2
packages through a no-isolation worker in the Gradle process; the project
currently requests a 1536 MiB Gradle heap and two workers.

Only the existing disposable local four-APK build invocation now requests
the single argument `-Dorg.gradle.jvmargs=-Xmx3072m -Dfile.encoding=UTF-8`.
The actual string, including its embedded space, is one subprocess argv.
The bounded receipt records the requested argument, not an observed effective
heap value or a guarantee against OOM. The task list/order, local variant
properties, worker limit, compiler strategy, stacktrace parsing, real exit,
APK CRC/hash checks and raw-private/redacted evidence remain unchanged.
Ordinary Android CI, project Gradle properties and the already launched
long alarm run are not modified. No paid runner, cache, additional Gradle
invocation, retry or bypass is introduced.

The existing self-test now checks the exact command and exercises a synthetic
failed child-process boundary: one invocation, real nonzero status preserved,
missing APKs not accepted, bounded heap alias/flag and no raw private marker
or leftover raw trace. That control is not a real Gradle build or APK pass.
The next natural hosted build must still complete every original gate.

### Local Doze direct start opt-in interactive window retrieval

Exact long #250 (head2a6a, artifact18210122062) passed local prep/guard/offline
and teardown but failed in the dedicated test's first own-window gate, with
prefix ending BEFORE_VENUE_CHECKED and RULE_EXIT; no accepted Activity bound,
timer/host/Doze/delivery proof. The actual failed window clause is unknown.
Android16 r1 UiAutomationConnection default flags omit interactive-window
retrieval; AccessibilityServiceInfo and UiAutomation.getWindows explicitly
require FLAG_RETRIEVE_INTERACTIVE_WINDOWS, otherwise an empty list. The old
actual normal-device test already establishes/restores that opt-in. The new
long-only direct start now saves the full original flags after its exact local
venue/PID guard and before mutation, sets and verifies their exact OR with the
required flag, and restores/verifies the complete original flags in outer
finally on either test outcome. Original errors are preserved on restore
failure; a previously green test becomes red if restoration fails.
No relaxed active/focused/type/uniqueness gate, new input, timeout, product
code or OS policy change. Bounded deduped fixed categorical flag/window facts
are redacted diagnostic only; unknown/invalid/overflow do not imply success.
This source correction has no actual runtime or delivery acceptance.

### Exact local physical +Serie after removal: one proved terminal reverse

Installed manual physical 7ca826 passed independent second-row navigation
(three actual swipes, 6275ms) and both actual twelve-second starts/pins.
After the verified removal, four old same-lane 211px forward swipes retained
actual owned focus, but the screenshot was the terminal footer: exercise and
workout notes, Guardar and Descartar, with the same second timer pinned. The
fifth gesture was never injected. The add target was absent in the recorded
snapshots. This is a direction-selection problem; no new keyboard result or
product timing defect is inferred.

Only the exact local physical +Serie immediately following the original
actual Quitar última tap and verified two-row owner/capture/timer scope can
use a terminal reverse. Its two existing before/final snapshots use a
complete bounded actual refreshed owned reciprocal tree (no null/duplicate/
foreign node omitted), with retained actual root/list identities and same
native window/owner generation, current raw and VM exact same two-row draft,
unchanged default/empty queue/second twelve-second generation and actual IME
clear. Both actual snapshots must positively show the same exact full terminal
Guardar/Descartar markers, no +Serie literal and backward/up advertised with
no forward/down on the same actual list. Unknown/ambiguous evidence cannot
trigger a reverse. The original safe lane selection, 24 steps, reserve,
300ms actual settle, five-second absolute clock and seven original slots
remain. No accessibility action is dispatched in this physical path.

Only one actual reverse gesture is allowed, and all remaining slots are
read-only. Require the exact retained root/list/native scope, positive known
terminal marker movement down or actual target appearance from proven absence,
no opposite/passed target, two coherent full exact current target/label
snapshots within the original clearance and at least200ms stability. Then the
original fresh actual add tap and existing three-row/raw timer/VM checks apply.
No blind second reverse/forward, no additional input or clock. A separate
optional closed success receipt when used binds exact actual gesture, post
movement, same counters, target geometry/stability, and the original actual
subsequent add tap; missing/false/partial candidates or incomplete proof never
certify the reverse. All nonterminal, alternate, normal and live paths retain
their original source contracts. No product changes or APK acceptance from
source tests alone.

### Local Doze direct single launcher-root Home readiness read

Exact long #254 (headfea176, artifact18210372654) proved the interactive-window
flag was initially off, its exact opt-in/readback/restore, unique actual app
window and real start, persisted timer, visible pin, exact PNI/AlarmClock,
offline owner/fixture and private registration dump. The one actual Home
injection returned true but the original 5s combined launcher/background
predicate timed out; the exact failed clause is unknown. Cleanup ran; no
accepted host kill, actual IDLE, prewake or delivery proof.
Official pinned UiAutomator2.3.0 QueryController.getCurrentPackageName
(510–515) waits for idle (Configurator default 10000ms) and calls getRootNode
(177–193) with exponential retries/sleeps totaling up to 7750ms. Both nested
waits are incompatible with the original absolute 5s predicate. Replace only
that package read with one actual visible rootInActiveWindow read and exact
resolved launcher package comparison, recycling the node. It may still block;
the original 5s gate remains strict. The same one Home input, original same
PID/decor/no-focus/non-RESUMED Activity conjunction, exact registered timer,
cleanup and subsequent host proof remain. No global setting, new input,
longer deadline, new Activity, product code or host change. Fixed closed
same-sample Home booleans and elapsed category buckets are diagnostic only;
no raw packages, nodes, IDs or exact window state is exported. No source-only
runtime or delivery claim.

### Local Doze direct genuine default HOME foreground proof

Exact long #256 (head2f4a) again proved all actual START/persisted timer/pin,
PNI/AlarmClock/offline fixture and private registration; the original single
Home returned true. Direct root read was promptly OTHER_PACKAGE in every
recorded category; no native clause was reached, no accepted Home, cold kill,
IDLE/prewake/delivery; exact cleanup ran. The actual foreign/root package
and reason for mismatch are unknown. Pinned UiAutomator2.3.0
getLauncherPackageName uses instrumentation-context PM.resolveActivity with
MATCH_DEFAULT_ONLY; pressHome success is a window-content event, not target
proof. Do not equate any non-app or active accessibility root with HOME.
Use shell current user0 exact default HOME resolution and actual HOME handler
membership via source-pinned PackageManagerShellCommand --components, rejecting
framework resolver/chooser/fallback/own app. Under the original absolute5s
following the same single actual Home injection, bracket exact native same
PID/decor/no-focus/non-RESUMED before/after source-pinned API36 ATM global
ResumedActivity and WMS visible-apps default-display focused app/current window
proof. Match exact HOME component, same ActivityRecord identity/task/user,
and the actual unique visible WindowState block's display/task, owner package
and user0 UID, ActivityRecord and window identity, not merely title. Fixed
read-only exit-checked byte-bounded dumps stay in memory, no raw strings in
receipts. API36 UiAutomationConnection uses Runtime.exec(String), not shell
operator parsing: `executeShellCommandRw("sh")` feeds only a constant read
script and explicit exit/RC sentinel via stdin, closes both descriptors,
polls stdout within the one absolute deadline and caps bytes. Pre-Home
resolution has a separate bounded 5s read-only allowance replacing unbounded
PM resolution; post-Home all actual reads/native checks share the original
5s deadline. Binder may still block; late result is rejected. Source-shaped positive/negative Java parser
controls are not device proof; unsupported fields or deadline overrun fail closed. No extra input,
longer deadline, new Activity, global setting, product or host proof change.
No source-only runtime or delivery acceptance.

### Local API36 fixture-free event log format preflight

Exact long #259 (head38e84e) accepted actual native start, Home and exact
registration; the long host then rejected unsupported-event-log-format
before any screen sleep, battery unplug or normal process kill. The exact
raw offending row is intentionally unavailable, so no claimed cause. Pinned
AOSP16 liblog/logprint.cpp uses decimal epoch width19 left-pad, three-digit
milliseconds and threadtime minimum width5 PID/TID; the old anchored epoch
regex rejects canonical leading padding. Before another 63-minute run, use
only the existing guarded disposable venue workflow: retain its original
actual force/IDLE/exact restore and receipt intact. After venue success and
replay plus fresh restored-device readback, make four bounded read-only
captures (old epoch dump/continuous stream, explicit threadtime+epoch
dump/continuous stream), no APK/account, log clear, event injection, new
force or app kill. One exact optional initial events header, source-canonical
ASCII fields, fixed tags/priority/array structure and nondecreasing timestamps.
Pinned official Android16 r1 logcat.cpp SHA256
9b2ae4d65e2fe6e690ceb1574f128ca0ea4b9c74e4d72f5f35d2d90c2239316c
(322–335) confirms the single exact initial events divider; lines937–952
also show epoch-only can inherit ANDROID_PRINTF_LOG base, while explicit
threadtime avoids that default. Measure actual output; reject alternatives.
Reject every complete unknown row, overflow, missing prefix, interrupted
stream or incomparable order. Exact ordered record multiplicity, not sets;
only appended new records may differ. Count an incomplete final stream fragment
without using it as evidence. Raw values are retained only in bounded private
memory and discarded; separate redacted structural counts/compatibility do not
prove any fixture-owned event, delivery or long Doze. Leave existing long
parser and ordinary/physical paths unchanged pending actual format evidence
and two independent reviews. No source-only runtime acceptance.

### Local Doze canonical event parser and short actual start-marker admission

Exact #261 fixture-free event-format actual PASS: canonical 63/64/64/65
records across old dump/stream and explicit dump/stream, one exact initial
header each, zero legacy accepted, zero unsupported/partial, exact ordered
prefixes; no owned app marker, alarm or delivery evidence. The long host's
previous anchored digits-only format is incompatible with observed actual
AOSP16 width19 epoch. Adopt exact source-canonical ASCII columns/3ms/selected
priority/tag/single-line array and initial header (no generic whitespace or
separator skip), explicit threadtime+epoch in both long stream and dump.
Freeze exact old comparator for historical format preflight, preserve all
owned event body/UID/PID/component and timestamp/continuity predicates.
New mutually exclusive typed/raw local_doze_start_probe in existing guarded
long reusable workflow shares same actual policy/budget/native installed
local start/Home and exact long-rest registration. Live canonical stream
initial normal-launch marker and exact stream→dump→stream ordered prefix
(including duplicates) must pass within original 15s marker admission, with
no later owned process, owned wake or 42 event and same final alarm/PID/boot/
clean active device/offline/progress-note bracket. Stop before first sleep,
unplug, normal kill or force; no real service/account or alarm delivery claim.
Separate guarded same-initial-PID no-restart app cancellation verifies exact
probe-only private draft/routine hash/auth generation/capture/start process,
prior still scheduled/running/unnotified/unexpired with ample future,
settings/owner/routine/original/hash/queue/network and exact untagged41
progress/no42, then discard only prior capture, restore defaults and prove
null rest/draft/queue, original/routine/notifications preserved/restored.
Independent host verifies exact generation alarm and notes absent and same
PID/boot/offline; local peer original exact hash. On failed host admission
attempt only this independently guarded cancellation when START accepted;
original failure remains red, EXIT disposable uninstall does not prove scoped
cancellation. Long delivered cleanup unchanged. Short mode never claims Doze
or delivery, and no new full long run until actual short B and two judges.

### Isolated local fixture-only admission before shadow UI migration

Freeze product APK (no production source, no new real account or service).
The last integrated preparation failed at AuthStore.signIn transport (line97)
before any timer/body; historical exception subtype and causal transport
layer unknown. Do not retry-to-green or characterize this as a product defect.
Arm one synchronized, bounded local-only wire observer exclusively around
the existing fresh guarded account-null signup, before fixture repository
work or any Activity. Exact already-checked signup route, existing decisive
activeNetwork sample (no additional connectivity query), scoped actual
connection-call and signup-wide attempt-count equality, returned connection
object, closed exception family/status/allowlisted RPC. The counter increments
before URL.openConnection; neither count nor returned object proves a TCP
handshake. Http maps underlying IO to ApiFailure(0,UNAVAILABLE); no invented
socket subtype. Wrong/duplicate/overlapping request invalid, no action,
transport, retry, owner or time change. Later fixture stages report only a
fixed ordered prefix and closed top-level outcome (WorkManager may perform
background work after queueing; no per-request attribution). Never export
URLs, account/UID, credentials, bodies, exception messages or raw classes.
Private bounded observation must pass closed host schema before artifact;
missing/invalid passing receipt fails closed; old actual fixture assertions
and original failure remain authoritative. New observer symbol is required
in the isolated variant and prohibited in ordinary APK payloads.

New explicit mutually exclusive local_fixture_qa selector defaults false;
exact Browser Gates repository/ref/caller, all seven other typed and raw
QA flags explicitly false, explicit opposite reusable physical/fixture
call booleans. Any invalid/combined fixture request runs only its rejecting
job, never another live/local/browser route. Original PR/manual selectors
and legacy body contracts unchanged through exact inverse projections. Same
local build, actual installed API36, demo-only Auth/Firestore and existing
guard/prepare/offline/restoration/peer exact original hash checks; fixture-only
stops before any normal/compact/timer/UI journey. A distinct completion
receipt is emitted only after these actual checks and successful existing
disposable display/network/reverse/package teardown. No release, live,
timer, UI or Doze credit. After a successful autonomous fixture check, first
shadow normal installed 411dp/100, then isolate compact physical numeric
IME with active pinned timer and exact save/peer/cleanup; legacy required
journeys retained until independent equivalent actual evidence. No product
or runtime success claimed by this source cut.

### Independent installed normal shadow (migration, not replacement)

Explicit local-only `local_shadow_normal` route uses the existing exact
disposable guard/prepare/offline/peer fixtures and the unchanged actual
`verifyTimerMultiSet` layout producer. Restore actual normal 411dp/100%
display and prove a new process. No new synthetic dataset or real service,
account, APK product source or release claim. A distinct local test APK
class `NativeNormalShadowJourneyTest` uses ordinary MainActivity
ActivityScenario, real platform accessibility/native windows/physical input,
not a Compose test clock or old monolithic verifyRealClock. Exact frozen
producer draft/owner/capture/routine/original hash/queue/settings; two fresh
complete bounded reciprocal owned trees bind the actual literal, same
source, full 48dp target and window/viewport/overlay. Every tap has two
actual stable snapshots ≥200ms apart and final target-specific owned
root/list/literal/action refresh with reciprocal provider paths; actual
slot/deadline and swipe settle ≥300ms chronology are replayed. The row tap
bounds/list are cross-linked to the unchanged anchor evidence. Only before the first
run, at most three measured safe physical swipes within the original 5s/7
slots; no swipe after first actual timer touch. Actual Home Continue and
first-series 12s rest each one physical tap, raw persisted/VM new exact
generation/boot/running/scheduled/unnotified, pin within 1s of actual rawVM
confirmation. Exact old anchor geometry/minimal displacement and real
RestAnchorTraceSink; same-tree pin+active row/status/measured caption,
positive monotonic bracket and at least five distinct consecutive visible
seconds within 8s, cadence/plateau <=1.5s, actual committed frame screenshot
only with same actual owned root/provider/window and visible pin/row/status/
measurement before and after the frame. Only expected target absence can
await the original pin/anchor readiness bounds; other evidence is strict.

Actual owned options then Cancel popup: separate unique native
TYPE_APPLICATION_SUB_PANEL root, same Activity application token, current
source/geometry and 200ms stable, no semantic or retry action. Before real
Cancel the exact timer must still be running/unnotified/scheduled/unexpired.
Prove actual raw+VM+persisted timer absent, exact tapped popup View/token/
window absent, detached and unshown with no replacement, notes absent, and
only the exact active measured-rest leaf allowed by the actual cancel tap
and first raw-null draft bracket. Unknown/late expiry remains red; failure
fallback cleanup only the exact disposable prepared capture/timer, never
accept as real Cancel. Restore exact prepared serialized bytes/hash/settings,
owner/original/routine/queue, flags and network, reprove after online. Peer
reads original exact hash and independently proves prepared capture absent.
Existing `normal` verifier unchanged, distinct closed shadow receipt and
exact producer/head/tree/run/attempt; nonzero actual instrumentation always
red even if failed-clean normal replay passed. Successful final receipt only
after actual disposable teardown. Old normal, integrated, physical,
focused, fixture and Doze gates remain mandatory and byte-projected to
their exact prior workflow contracts. Shadow is diagnostic only pending
separate actual evidence and dual review; no automatic retirement or
substitution of older acceptance.

### Independent normal shadow start-readiness diagnostic

Only on the initial actual ROW confirmation timeout, passively retain the
first/changed/last (at most seven) completed observations of the existing
5s/50ms wait. Each reached old short-circuit clause is a fixed boolean;
unreached is null, including VM draft when the raw draft mismatches. No
additional DB/VM reads, UI tree, input, retry, deadline or action. Compare
only the already-read draft against the canonical exact START rest-leaf
reset and the frozen producer draft; a raw timer null may also mean a
parse failure, and neither a mismatch nor a missing observation establishes
cause. Preserve the existing once-ended bounded anchor trace before failure
cleanup: actual CAPTURE/ADMIT and accepted/newGeneration evidence, visual
hint failure, no observed callback or omitted events remain distinct.
A separate closed failure receipt is staged privately and validated only
alongside actual failed instrumentation and the old cleanup/layout checks
before artifact publication. Old success receipts, mandatory gates and
primary red remain unchanged. No product fault is inferred from #270 and
no speculative gate relaxation is made.

### Ordinary cold alarm diagnostic (independent of deep Doze)
- After #267 actual deep/63-minute prewake+notification observation rejected its original aggregate gate, expose the exact same snapshot's fixed redacted per-clause failure facts; no successful-schema, predicate, long policy or acceptance change.
- Explicit `local_cold_alarm_qa`, every other selector false, genuine 180-second installed local timer; actual original UI/owner/PNI/Home/registration, ordinary kill and process absent, unchanged sampled ACTIVE/plugged/awake, actual API36 WakeFromIdle bit0 per pinned AOSP16 AlarmClock source. No force/clock/battery/screen override or short-long policy admission.
- Original exact wake/receiver/notification aggregate, same PID and one alert, real persisted inspection and scoped cleanup/peer proof; fixed separate ordinary-cold receipts. Any failure remains red; never substitute for actual deep Doze or release proof. Source controls and actual run required; no runtime claim yet.

### Initial local fixture online readiness (read-only admission)

The actual #272 fixture observation ended at the sole signup's local
transport guard: exact route, active network absent, no connection object
or attempt, API_FAILURE(0,UNAVAILABLE), no UI journey. Before the existing
private synthetic credential seed, after the exact local venue and fixture
absence checks, now observe only the actual airplane setting (0 required;
missing/unknown fails) and nonnull ConnectivityManager active Network.
One absolute monotonic 30s budget, 100ms bounded sleeps; require consecutive
same actual Network equality with airplane off, at least 500ms sampled
span and at most 250ms read duration and end-to-end gap. Reset on absence,
airplane change, identity change or sample/gap bound. A late observation
cannot pass. No radio/network command, external VALIDATED requirement,
new route, account, signup retry, or production/guard change. The existing
single actual signup and its independent transport guard remain decisive;
READY then actual ABSENT is still red, not guaranteed connectivity.
A versioned private redacted fixture observation adds the closed readiness
stage, count, last sample and bounded final stable run (≤7) with relative
monotonic times and comparison boolean only, never Network IDs/SSID/IP or
credentials. Timeout or unknown readiness failure cannot reach seed/signup.
Current passing receipt must prove READY and the original exact fixture
and wire contracts; the old verifier/controls are retained via strict
projection of only this added stage and field.

### Independent normal shadow exact START measurement reset

#276 proved the actual first row's handler accepted a new same-owned
generation, with the original 12s running/scheduled/deadline clauses true,
and the sole reached draft failure comparing the actual raw whole draft to
the pre-start prepared draft. The existing diagnostic established that
the canonical START reset would change the prepared row and the actual
raw draft exactly matched that canonical whole draft; VM was not reached
by the prior short circuit. This is a legitimate product transition, not
evidence of a timer defect. Native shadow admission now derives immutable
`Capture.editSet(prepared,0,0,"rest","00:00")` once from the precise producer
draft. All active same-generation native/sample checks require BOTH raw and
VM whole canonical draft, never either version or a general mutation.
Pre-start checks remain pristine prepared; actual Cancel must change only
the exact measured rest leaf from canonical START within the same old
monotonic tap bracket, possibly coincidentally equalling the original
prepared measurement. Cleanup still restores original serialized bytes/hash
and settings. No product, gesture, clock, deadline, geometry or anchor
changes: actual prior trace requested and consumed259px after pin285px,
compatible with the existing minimum-overflow+margin equation; final
current geometry, five actual seconds, real Cancel and cleanup remain
mandatory. V2 success binds the actual final coherent readiness sample's
raw and VM canonical equality, original-equality relation and measured
cancel baseline, projected only for the unchanged previous success
validator. V2 failure declares START_RESET expected baseline with reached
raw/VM reset and original comparators; unknown remains null, and historical
V1 verification/controls are retained but cannot satisfy current V2.

### Ordinary cold one-millisecond boundary qualification
- #275's only aggregate failure was raw wake−1 ms; receiver+10 and enqueue/notification+407 ms. Sampled paired offsets −1/0 are compatible with pinned AOSP16 RTC conversion and exact elapsed alarm-store admission, not evidence of continuous constant offset. No retroactive pass.
- Short-only raw exactly−1 exception requires actual unchanged registered elapsed ≥ app monotonic deadline (relative0..100 ms), exact own wake0 and all other original clauses, sampled −1/0 and actual nearest absent/identity→present RTC/elapsed bracket, existing boot/host chronology; preserve signed raw value. No −2, negative registration/receiver/post or missing proof. Nonnegative and original full long paths unchanged.
- Replay prior private host and exact event/notification/PID in persisted post phase; actual measurement≥180 and same positive note. Separate closed private inspection marker required before original scoped cleanup. Any qualification failure remains red; no Doze/prewake or release claim.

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

### Native previous values fill only empty fields
- `CaptureFillEmptyTest`: typed load, repetitions, zero and measured rest survive; only empty fields are filled by set position; other exercises and capture fields are unchanged; legacy field names are read; a submitted capture is refused.
- The web action still replaces values and is unchanged here. The full previous-session feature (PR 134) remains separate. The pure test passed in ordinary run 52861011871; installed journeys are still required.

### Crono candidate first complete build
- Ordinary run 52861011871 on `4d9051b` compiled; 91 of 92 native tests passed. `CronoCut1SharedRowVisualTest` failed; its log hides the assertion by design.
- The pinned measured caption had received full width after an overflow, while the same caption in the set row had not. The row caption now uses the same full width; text, typography and assertions are unchanged. Ordinary run 52862233605 on `a62263e` confirmed it: 92 of 92 native tests, lint and both builds passed. No installed journey is implied.

### Independent compact keyboard shadow
- The manual `local_shadow_normal` job, after its unchanged normal proof and restoration, runs `NativeCompactShadowJourneyTest` at 320 dp/150% in its own processes on the same prepared draft (12/13/14 kg).
- Real injected touches start set 1 and then set 2 (a real 12-second rest). The third load field must be whole, with a 4 dp margin above both the keyboard window and the native inset, while the pinned timer stays visible. One platform text input changes 14 to 15; two consecutive positive seconds are read under the keyboard; one Back must leave it closed and stable for 500 ms.
- The workout is saved offline, synchronized, read by the independent web peer with the exact hash, then only that session is deleted in a new process and the settings are restored. `validate-compact-shadow.py` accepts only the complete closed receipt.
- It adds to the integrated, focused, physical and alarm gates and replaces none. A failed phase now also prints its already redacted public status in the job log; verdicts are unchanged.

### Focused default: one short drag for a partly visible later row
- With the Crono row heights, one platform page (387 px at 320 dp/150%) carried the already partly visible third row 9 px past the opposite edge, so the focused navigation rejected itself. No product action or timer was involved.
- Only `verifyTimerDefaultFocused`, only for rows 2/3 already clipped at the bottom and at most once per reveal, now uses an ordinary short 120 dp finger drag. The original slots, five-second deadline, complete row, 48 dp, stability, owner and generation checks still decide; captured loads and repetitions must not change. The validator bounds it to two drags. All older source controls run on the byte-identical previous source through a pinned inverse.

### Final candidate product rules and stricter compact proof
- Independent review of `42fbf53` rejected it: the notice was its own list item, so without permission a starting or ending rest shifted every following index and moved the user one exercise. The notice now lives inside the first item. `RestWithoutPermissionTest` starts and cancels a rest on the fourth exercise with notifications off and requires that same row to stay on screen; it also opens the real settings intent, covers a silenced end-of-rest channel, notification language, another routine while a workout is open, readable failures and Home with a saved draft. `EditorRecreationTest` proves that a rest notification asks before discarding a changed routine.
- `FinalCandidateRulesTest`, `CronoCut1AlertPermissionVisualTest` and `EditorRecreationTest` cover the missing-permission notice beside a complete pinned counter (320 dp/150%, ES/EN), saved versus in-progress Home labels, readable pending changes and the question before an edited routine is abandoned. A rest is never blocked by a missing permission; it is announced.
- `USE_EXACT_ALARM` replaces the settings switch from Android 13; `SCHEDULE_EXACT_ALARM` remains only up to API 32. The alarm gates are unchanged and must pass again on these exact bytes.
- In the compact job the host first really revokes `POST_NOTIFICATIONS`; `verifyMissingAlertNotice` starts a rest with one real touch and requires the notice and its 48 dp button inside the pinned timer, then touches that button, requires the Android permission or settings screen and returns with ordinary Backs to the same rest. Permission is granted again before the timed journey.
- Each visible second may lag the same rest's monotonic clock by at most one second and never lead it, within a read of at most three seconds; the field must keep the full height measured before the keyboard, and the receipt binds the real 320x640 screen, keyboard size, pin position and exact touch count. The third load uses the platform SET_TEXT action on the focused editor with the real keyboard open; individual keys are not proven.
- `check-local-physical-route.py` pins the order of the compact steps up to `shadow_proved=1` and the exact bytes of the whole job script, so removing, commenting or softening a step or a shared helper fails unless the pinned value changes in the same diff. Public phase words come only from closed names; their shape also rejects UUIDs and digits, but is not proof against every letter run. Kotlin messages hide runner paths.
- Not proven here: granting the permission through that screen, the signed release over the installed previous version, a real Firebase account and a physical phone.
- The native workflow restores and keeps already fetched Gradle and Robolectric files in the free GitHub cache, also after an interrupted run. Two attempts on `232098a` stopped before any test at one Maven Central HTTP 429; downloading less replaces repeated attempts. Repository URLs, versions, tests, timeouts and verdicts are unchanged, and a cache failure never decides the result.

### Last session beside each exercise
- `PreviousExerciseTest`, `CaptureFillEmptyTest` and `RestWithoutPermissionTest` cover the read-only line with the newest confirmed session of the exact same exercise, mode and load: grouped loads, missing values, other years, ES/EN decimals, and a fill that changes only empty fields and looks like typed text. The search runs with the local state read, never while drawing, and nothing is offered without a match.
- Rest notifications follow the phone language until one is chosen, a silenced end-of-rest channel counts as no alert in the workout and in Settings, stored developer texts are never shown, and a saved workout still syncing is named as such.
- `42fbf53`, `232098a` and `8d02ca3` keep their own receipts. This cut changes the app, so every installed gate must pass again on its exact commit.
- The build diagnostic names an HTTP 429 as `rateLimited`. The integrated run on `5bc7599` stopped before any Gradle task, so it proves nothing about the app.
- Before the single authorised real-service run, a disposable branch rehearses the installed-release script, from the actual 0.1 source to this version, against the runner's own Firebase emulators. Only the endpoints, their cleartext permission, the QA argument and the old production-only 403 check differ. It is not live evidence. Its first run found a stale step in the English phase and no app defect.
- The second rehearsal passed the upgrade, cold alarm, sync, compact and English phases and stopped in the long compact clock journey: its finger-drag path kept a five-second budget from before the taller Crono rows. The installed journey now uses the same accessibility paging as the local integrated gate. Only how the list scrolls changes; every tap, clock, alert, keyboard, refusal, lock, draft, save and web assertion stays. Physical drags at 320 dp/150% remain proven by the separate mandatory compact job, not by this phase.
- In that phase the row correction after a start may be zero when a page already left the row visible, as in the local gate, but the run fails at its end, after removing its records, unless the normal or compact start showed one real positive correction. The host also requires the paging receipts.
- The fourth rehearsal passed every phase in nine minutes, including upgrade, English, long clock, web read/edit and cleanup. Review then made the last-session line skip sessions that only hold a note, follow repeated exercises, include what this phone saved offline, and never copy a blank count or a load that could not be saved.
- One integrated run then failed before its short drag: the harness compared the exact text of the running "Medido" row in two reads, so a second ticking between them rejected the lane. Path, bounds, role and flags stay exact; only that row's own seconds may now move forward, by at most five.
- A red cold or long alarm run now prints one closed line with its fixed reason and due-relative numbers in the job log. Before, that reason lived only in the artifact, and two red runs stayed unexplained.
- A third-set start once was not accepted in an integrated run. Reading the app for a cause found a real defect: a tap landing between the end-of-rest alert and the next screen refresh was dropped in silence, because the alert bit alone made it stale. `RestFence.stands` now accepts exactly that difference; another generation, a pause or a second tap stay refused. Whether it caused that run is not proven, so a refused start now records closed facts.
- The starts of sets two and three now need the same 200 ms settled proof as the first one, with the keyboard really gone up to the single tap. A refused start also says whether the window received that touch. There is still no second tap. A pause never uses the alert tolerance.
- With the new line, the next red cold run explained itself: alert 498 ms after its due time, every identity and order clause true, and only the system's wake label 1 ms before due. The rule admits that label only when one of the two samples beside the due time shows the same -1 between both clocks, which partly depends on where inside a millisecond each read falls. Accepting any sample of the run would pass more runs, so it was tried, reviewed as a relaxation and withdrawn: that choice belongs to the owner. The rule is unchanged and the line now also counts the offsets seen.
- Two of three parallel rehearsals then failed while typing the refused 501 kg. The app had refused nothing yet and its state was right: admitting accessibility paging in the installed release had also switched on the local gate's node-identity proofs while typing, which stop at the first transient read. The installed journey never had them. It now pages like the local gate but types as before, and still requires the keyboard, the visible value, the refusal, the untouched clock, the unsent draft, the corrected save and the web reading. The local gate keeps every proof and stays mandatory.
- Reusing pieces of the local gate for that ordinary typing met a new limit each time (label on a child node, a whole page for a field cut by a few pixels, a Back reported as failed because no event followed). The installed journey now has one short routine of its own: find the named field, let the list stop, show a partly hidden field with the accessibility action TalkBack uses, one tap that is never repeated, real keyboard, text, visible value and saved draft.
- The first complete rehearsal with that routine passed end to end. Its two neighbours stopped before the timer: one because the killed process was started again by its own package-replaced broadcast, so it must now stay absent for eight seconds before the cold window counts; the other only because the rehearsal server's fixed address stayed reachable in airplane mode. The rehearsal now cuts that address while airplane mode is on. A real host name should not resolve without a network, but that is an expectation, not evidence: only the authorised run proves the offline steps against the real service.
- Typing then passed in three of three. The other two reds were a named button tapped while the saved workout was leaving for Home, and the rest dialogs still using the local node proofs across the 12-second expiry. Every named button of the installed release now has to stand still for 200 ms before its one tap, and its dialogs are ordinary: tap, keyboard, number, close the keyboard, confirm.
- Accessibility reads come from a client-side cache that waits for events. From Android 14 the app tree and keyboard readings clear it first, in both venues. It judges the present screen instead of old data, which can be earlier or later than before. The installed typing also requires that the keyboard does not cover the field, records keyboards that came back on their own, and the host requires exactly four typed values.
- Fresh readings then failed four of five times at one same place and found a real defect. After unlocking inside a workout Android brings the keyboard back; closing it left the list 133 dp short, with an empty band, until something else moved the screen. Compose keeps the last keyboard height when Android cancels its animation. The app now gives the space back after 300 ms with a height reported and no keyboard in the window, and the installed journey requires the full list after every closed keyboard.
- With that fix five of five rehearsals passed end to end. Both reviewers then saw that a height once taken for a leftover was never read again, so a keyboard returning at the same height could cover a field: it is now read for as long as a height is reported. The routine editor and the sign-in screen had never left room for the keyboard; they share the same container now, as does the history search. Save, sign-in and password reset close the keyboard first, because their messages appear at the bottom and were hidden behind it.
- The single authorised installed run against the real service then went red. It passed the 0.1 baseline, compact screens, upgrade and synchronisation, English and the multi-set phase. The normal-size timer probe itself had passed too, but the harness had cut the network in the middle of the synchronisation that opening the app starts. Locally that is over in an instant; against a distant server the request was left waiting for an answer, and a later five-second screen wait ran out. The run stopped there, before its clean-up, so one synthetic account with its routine and workout stayed in the service. Cutting the network on purpose, 2.5 seconds away from the server, reproduced the same missing receipt; at other distances the late notice covered or moved a control instead, so this is the most likely cause of the live failure. Every phase of the new app now lets that first synchronisation finish before it cuts the network. Losing the network in the middle of a synchronisation is therefore not part of the installed journey: the app keeps working, its progress circle may stay for thirty seconds or more, and `WeekClosingTest` proves that a workout is still saved at once. A touch that follows a dialog or menu now waits for the window to have the focus again, which one local run read a moment too early. Rehearsals now also run with a delay on everything the phone sends, and a red installed phase prints its phase, failure class and source lines.
- The 63-minute alarm was red twice on 383b86a, after the same alarm code had been green on four earlier commits. Once its three idle reads straddled the moment Android left deep idle. That exit, and only that, may now be read again once per run while the phone is still asleep, and the second reading has to be out of deep idle; the receipt counts it and the unchanged checks still decide. Once the alert came 528 ms after its time from a closed app, and only the wake label stood one millisecond before the due time, a rounding between two clocks. See the next point for how that is measured now.
- One of some sixty installed rehearsals tapped the rest options once and no menu appeared. The cause is not known. Neither fourteen starts forced around the alert of the previous rest nor 1,200 openings right after a new rest repeated it. The tap is not retried; if it happens again, the receipt says whether the touch reached the app and which windows were on screen.
- The 63-minute alarm compared two clocks. Android fires an alarm clock when its boot clock reaches the registered `whenElapsed`; the gate read the wake in the wall clock, cut to whole milliseconds, and compared it with the wall due. At registration Android turns one into the other with both clocks cut to milliseconds, so the alarm's true time lies less than one millisecond to either side of the wall due, and a wake on time can read one millisecond before it. Three red runs failed in that one clause, with the alert 0.42, 0.53 and 0.66 seconds after its time; between 40% and 51% of their clock samples showed the same label of minus one. They kept no nanoseconds, so that is consistent with the rounding and not a proof of it. The gate now uses one clock and no tolerance: it takes the same wake event with the nanoseconds the log keeps, moves it to the boot clock with the kernel's own offset (`/proc/timer_list`, equal on every CPU and unchanged from before the kill until after the alert), and requires it not to be one nanosecond before `whenElapsed`. That also refuses an early wake whose label looked punctual, which the old rule let through. Against the wall due, a wake less than one millisecond before it can now pass: that is where the alarm itself stands. Everything else is the same: closed app, sleeping device, natural exit from deep idle, same alarm, new process, one alert within five seconds. The 180-second alarm keeps its own earlier rule.
- A second installed run against the real service, authorised once by the owner, passed complete on 8c0ad2e (run 53282420576): 0.1 to 1.0 upgrade, offline alarms, real countdowns, multi-set, web read and edit, and its clean-up. Two invented accounts stay in the service, the first with one routine and one workout. Later commits change no product file; no further live run is authorised.

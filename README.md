# My Workout Tracker

[![Tests](https://github.com/metalfurius/gym/actions/workflows/test.yml/badge.svg)](https://github.com/metalfurius/gym/actions/workflows/test.yml)
[![Lint](https://github.com/metalfurius/gym/actions/workflows/lint.yml/badge.svg)](https://github.com/metalfurius/gym/actions/workflows/lint.yml)
[![CodeQL](https://github.com/metalfurius/gym/actions/workflows/codeql.yml/badge.svg)](https://github.com/metalfurius/gym/actions/workflows/codeql.yml)
[![codecov](https://codecov.io/gh/metalfurius/gym/branch/main/graph/badge.svg)](https://codecov.io/gh/metalfurius/gym)

A modern, responsive workout tracking web app with session management, routine customization, and progress visualization.

## Features

- Comprehensive workout management (routines, sessions, history)
- Saved-workout editing with durable offline changes and explicit conflict/deletion handling
- Multiple views: Dashboard, Session, History, Routine Management, Progress
- Dashboard Daily Hub with quick today stats and sync status
- Weekly consistency streaks in Daily Hub (current streak, best streak, this-week progress)
- Cloud-synced weekly target preference (`app_data/user_preferences`) with offline replay
- Quick Log flow for sub-30s lightweight workout entries
- Activity calendar for monthly workout consistency
- Exercise progress charts with cached historical data
- Strength exercise execution modes (`one_hand`, `two_hand`, `machine`, `pulley`, `other`)
- User authentication with Firebase Auth
- Responsive mobile-friendly interface
- Session continuity for in-progress workouts
- Local-first data optimizations to reduce repeated Firestore reads

## Usage

1. Register or log in.
2. Select a routine.
3. Track sets/reps during your workout.
4. Save the session.
5. Review history and progress charts.

To copy routines between accounts, open **Manage my routines**, export them to the clipboard, and paste that JSON into
**Import routines** while signed in. Imports require a connection and create new copies, so importing the same JSON
again creates duplicates. Training sessions are not part of the routine export.

## Local Preview

Use Node 22.13+ on the Node 22 line (the latest maintained patch matches CI), or Node 24. From the project root:

```bash
npm ci
npm run serve
```

Then open:

- `http://localhost:8080`

## Technical Features

- Firebase Authentication and Firestore database
- Service Worker for offline/static asset caching
- Modular JS and CSS architecture
- Browser storage for in-progress session persistence
- Local-first cache layer (IndexedDB with localStorage fallback)
- Firebase read/write telemetry in the Settings modal

## Roadmap and Quality Policy

Planning docs:

- [CONTRIBUTING.md](CONTRIBUTING.md) - PR-first contribution workflow and major-feature lifecycle policy
- [UPGRADE-PLAN.md](UPGRADE-PLAN.md) - single source of truth for the product and technical roadmap
- [TESTING-PLAN.md](TESTING-PLAN.md) - testing policy and enforcement rules
- [docs/quick-log-daily-hub-readiness.md](docs/quick-log-daily-hub-readiness.md) - acceptance criteria and rollout checklist for the first feature/fun slice
- [docs/exercise-execution-mode-plan.md](docs/exercise-execution-mode-plan.md) - post-cycle plan for one-hand/two-hand/machine/pulley execution modes
- [docs/session-variants-i18n-plan.md](docs/session-variants-i18n-plan.md) - implemented milestone spec for per-session mode/load overrides plus ES/EN language system
- [docs/weekly-consistency-streaks-plan.md](docs/weekly-consistency-streaks-plan.md) - implemented milestone spec for custom weekly consistency streaks (v1)
- [docs/read-optimized-weekly-consistency-plan.md](docs/read-optimized-weekly-consistency-plan.md) - shipped foundations, unmerged local work, and remaining read-reduction acceptance criteria
- [docs/commit-versioning.md](docs/commit-versioning.md) - explicit release preparation and read-only version metadata validation
- [docs/browser-quality-gates.md](docs/browser-quality-gates.md) - isolated, pinned Chromium/Firefox smoke commands and CI matrix
- [docs/eslint-10-migration.md](docs/eslint-10-migration.md) - major linter migration rationale and acceptance boundary

### Published Baseline (reviewed December 4, 2026)

- Published version: **2.8.10**, released December 4 through protected [PR #119](https://github.com/metalfurius/gym/pull/119), after two independent GPT-6.1-Sol xhigh approvals of the identical final source. **1,723 tests / 120 suites / 85.98% statements**, all 20 local groups, 16 required hosted checks and CodeQL passed.
- Objective 7 is delivered: explicit Quick Log/weekly/Hub calculation and application boundaries preserve behavior, wire/queue contracts and read ceilings. Seven new modules install in the 100-asset PWA graph. [Acceptance, publication and evidence limits](docs/module-boundaries-publication-2026-12-04.md).
- Actual v10 delivery purged **103 URLs in five batches** and passed **two 103-response canonical sweeps**, with 202 non-HTML hashes independently matched to Git. All nine main workflows succeeded. Five complete read scenarios / 40 phases equal accepted v9; no billing claim.
- Saved-workout editing remains delivered: original ID/date, typed raw/legacy/goal preservation, durable offline chains and explicit conflict/deletion handling. Its accepted actual Windows/Ubuntu 27/27 evidence is retained; no new backend run is claimed. [Editor evidence](docs/saved-workout-publication-2026-11-29.md).
- Portable backup remains delivered in v2.8.8; restoration remains **design only**. [Backup evidence](docs/backup-publication-2026-11-29.md). Accepted v6 sync (real 60/60 on both hosts), persistent Daily Hub and their account/read contracts remain intact.
- Objective 1's accepted retained installed-v6→v7 journey remains unchanged. [Evidence](docs/publication-v7-installed-2026-11-29.md). The module-upgrade proof uses actual Git source revisions with a synthetic shell/labels; no authenticated production-origin installed-client or physical iOS result is claimed.
- Maintenance and Linux/Windows browser foundations are published. **Physical iOS validation is deferred at the owner’s request**, not run or approved. [Decision](docs/ios-physical-validation-deferral-2026-12-04.md).

### Current Delivery Scope

The owner-approved extension is **native Android (Kotlin/Jetpack Compose)** alongside the permanently maintained PC web and PWA clients. Shared saved sessions, routines and account preferences must remain compatible in both directions. Drafts and rest timers remain device-local. Initial distribution is a personally installed signed APK; Google Play is future scope.

Implementation is in progress. The first new capability is configurable between-set rest notifications with offline/locked-screen validation. Synthetic installed APK acceptance is recorded below; no physical-device alarm acceptance or full cross-client delivery is claimed. [Objective 8 scope, stages and criteria](docs/roadmap/08-android-native.md).

The native Home places Start/Resume first, before sync status and secondary metrics; offline feedback remains visible. The primary control may grow above its 56 dp minimum for large text. A synthetic 320 dp / 150% active-snackbar regression and the full installed journey remain required before acceptance. [Pilot evidence and limits](android/VALIDATION.md).

Native system bars follow the app's own light/dark preference while retaining AndroidX contrast protection. When standard slots cannot fit scaled labels, and on usable widths below 360 dp, the standard Material3 tab items receive widths measured from their actual scaled labels, with at least 48 dp targets and shared spare space. Full centered labels keep their original type size; impossible large-text fits wrap instead of being clipped. The accepted unsigned `0.1.2-pilot` established actual text/target/contrast and installed-journey gates. Crono `0.1.3-pilot` passed the exact synthetic installed and main source gates ([PR #133](https://github.com/metalfurius/gym/pull/133), [installed evidence](https://github.com/metalfurius/gym/actions/runs/52072868125)): quiet forest/lime identity, coherent light mode, numeric workout console and presentation-only rest arc. The next bounded `0.1.4-pilot` candidate shows the locally confirmed previous session by exact exercise variant and set ordinal, with explicit fill-only empty fields and honest incomplete-cache status. It never writes on render, overwrites manual values or adds cloud work. New exact evidence is required; neither pilot is v1.0. [Accepted 0.1.1 evidence and visual findings](android/evidence/2026-12-27-pilot-reliability.md).

Published v2.8.10 and its accepted original objectives remain the web baseline. Physical iOS validation is still owner-deferred, not passed or reopened by Android work.

### Quality Baseline and Remaining Enforcement Work

CI runs the zero-warning lint ratchet, CodeQL, app/offline journeys, no-skips, full gated coverage,
release integrity, canonical transport, and normal/delayed Chromium upgrade fixtures.
[PR #107](https://github.com/metalfurius/gym/pull/107) added eight Linux/Windows browser jobs for Firefox
upgrade, numeric inputs in both browsers and Chromium counting, with exact browser archives and failure
artifacts. [PR #105](https://github.com/metalfurius/gym/pull/105) repaired the reproduced upgrade-fixture race.
The browser fixtures and Firebase mocks do not establish physical-device or live-account acceptance.

The current policy requires at least 70% statement coverage; this maintenance aligns Jest's statements and
lines thresholds with that floor and removes the expired date bypass. `test:coverage` generates reports and
enforces Jest's thresholds; `test:coverage:gate` additionally validates the fresh statement summary after tests
pass. Formatting remains advisory in CI. The local `merge-ready` proposal is not an implemented command.
See [TESTING-PLAN.md](TESTING-PLAN.md) for exact commands, CI jobs and limitations. Objective 4 remains open,
including actual Safari/Home Screen PWA evidence. [Published maintenance evidence](docs/maintenance-evidence-2026-11-27.md) records the completed prerequisites separately.

### How We Ship Major Features

- Use one long-lived draft PR per major feature until merge-safe.
- Track PR stage as `Draft` -> `In Progress` -> `Merge Candidate`.
- Keep dependency/maintenance PRs separate from major feature PRs.
- See [CONTRIBUTING.md](CONTRIBUTING.md) for full workflow and gate rules.

## License and Copyright

(c) [metalfurius] 2025. All Rights Reserved.

This project is licensed for personal and educational use only.

### Restrictions

- Commercial use is prohibited without explicit permission
- Redistribution of source or binary forms is not permitted without prior written consent
- Derivative works are not permitted without prior written consent

### Permissions

- Personal use
- Educational use
- Non-commercial research and development

## Acknowledgments

- Firebase for authentication and database services
- Service Worker for offline capabilities

## Testing

- Unit tests: `tests/unit/*.test.js`
- Integration tests: `tests/integration/*.test.js`
- App-level automated journeys:
  - `tests/integration/app-user-journey.test.js`
  - `tests/integration/app-auth-navigation.test.js`
  - `tests/integration/app-offline-recovery.test.js`
  - `tests/integration/app-offline-retry.test.js`
- Manual browser checks: `tests/manual/*`

From a clean checkout:

```sh
npm ci
npm run test:all
npm run test:app
npm run test:app:offline
npm run release:check
```

`test:all` combines the zero-warning ratchet, no-skips and full gated Jest coverage suite. It includes unit
and integration cases, but real browsers and hosted CodeQL remain separate. Use `test:unit`,
`test:integration`, `test:app:only` or `test:watch` for focused iteration. `lint:errors` runs errors-only lint;
it does not replace the zero-warning ratchet.

Follow [browser setup and commands](docs/browser-quality-gates.md) before `test:e2e:upgrade`,
`test:e2e:upgrade:firefox`, `test:e2e:numeric` and `test:e2e:session-counting`. The canonical regression is
`test:e2e:canonical-transport`. These use temporary fixture profiles, not a personal browser profile.
`production:release:smoke` checks real no-query metadata, headers and asset hashes; protected production
cache mutation is a separate authorized workflow. Full test details are in [tests/README.md](tests/README.md).

### Release and update contract

Every release has one revision, `vX.Y.Z`, recorded in `manifest.json`, `release.json`,
the shell metadata, and `sw.js`. The update button requests fresh URLs for release metadata
and the worker. The worker stages the complete local asset set using fresh URLs, validates
asset SHA-256 hashes against `release.json`, and checks the shell revision before activation.
Cloudflare can rewrite HTML for security and performance, so the shell is checked by revision
rather than by byte hash; JavaScript, styles, icons, and the web manifest are hash-checked.
It reports an error and keeps the installed release if an intermediary returns stale files.
The deployed `_headers` policy documents the no-store intent for canonical metadata. GitHub Pages still emits
its own cache headers, so the main-only `.github/workflows/cloudflare-cache.yml` runs after the Pages
deployment, validates the account-owned token through Cloudflare's account-token endpoint without
printing it, resolves the non-secret account/zone relationship, reconciles the fixed `/gym/` Cache
Rule, purges only the canonical no-query URLs and declared asset set, and verifies the deployed hashes
before the release is considered ready.

An installed client activates a waiting worker through `SKIP_WAITING`, backs up the in-progress
workout, and reloads after activation. A backup is restored only if no current workout exists.
Old revision caches are deleted only after the verified worker activates. Clients stuck on a
previous version can use `/gym/actualizar.html` once to install the verified current release.

Run `npm run release:check` before publishing. The check verifies metadata agreement, every
cached local asset and SHA-256 hash, shell and module references, and two consecutive deterministic
build revisions.

Production verification repeats the no-query canonical check and reuses a previously-installed
client to confirm update activation, preserved workout state, offline recovery, and reconnect
without manual cache clearing.

Transient Cloudflare 403/5xx responses are retried and reported as edge-layer diagnostics; asset,
metadata, service-worker, and Pages disagreements remain hard failures. If Cloudflare returns a
managed challenge to the GitHub Actions runner, the smoke starts an isolated ephemeral Chromium
session to obtain the browser clearance (using an Xvfb-backed headful session on Linux runners),
then fetches the same no-query canonical URLs in that session. A challenge is never treated as a pass,
and all revision, manifest, shell, service-worker,
asset-hash, and response-stability checks still run unchanged.

The installed-client smoke waits for both the replacement controller and application-level session
restoration before checking offline and reconnect behavior.

### Taskify canonical delivery control plane (2026-12-25)

The owner requested reliable unattended Taskify updates before its next web features. The existing
[cache workflow](.github/workflows/cloudflare-cache.yml) adds a fixed `tasks` target for
`metalfurius/Tasks` at case-sensitive `https://codeoverdose.es/Tasks/`, consuming its reviewed
`site-revision.json` and `taskify-release` HTML marker. This is delivery tooling, not a Gym product
release: Gym's cached runtime and revision remain unchanged.

The existing production environment reconciles Tasks through two independent entry paths:

- A main-branch push that includes the cache workflow and/or
  [config/taskify-delivery.json](config/taskify-delivery.json) starts a deterministic delivery request.
  The reviewed request pins the fixed Tasks repository, full commit and expected immutable revision;
  it must still equal current Tasks main. This bootstrap/release handoff does not depend on cron.
- At minutes 17 and 47 each hour, scheduled catch-up independently resolves current Tasks main,
  ignoring any older request marker. Schedules may be delayed or dropped by GitHub.

Both paths require the latest successful Pages deployment of that **exact SHA/deployment ID**. The
workflow checks out target data only, never executes Tasks scripts, and independently validates the
complete local runtime asset and exact query-reference graph before cache mutation.

A reviewed marker/workflow push performs the fixed Tasks rule reconciliation and bounded URL-only
purge once for that run, even if a particular CDN edge would already serve the current revision.
A fresh sample from one edge is not proof that every edge is fresh: on December 25, the
[first push handoff](https://github.com/metalfurius/gym/actions/runs/51790614115) passed both sweeps
and skipped mutation while independent canonical requests still returned stale HTML. Push handoff
therefore uses the existing explicit delivery path, not the scheduled read-first optimization.

Scheduled catch-up still tries two canonical sweeps first. A locally current sample writes
`mutation: skipped-already-current` without reading/using the Cloudflare token or changing any rule;
it is not a zone-wide freshness attestation or a substitute for a reviewed release handoff. Only a
confirmed HTML/metadata/MIME/hash disagreement triggers scheduled mutation; transport, authorization,
redirect, missing response and superseded-deploy failures do not initiate scheduled mutation.

Every mutation verifies the fixed Tasks rule and purges URL-only batches of at most 25, covering both
bare asset paths and actual version-query references. The final two complete sweeps must match
checked-out HTML/metadata, exact non-HTML hashes and MIME types, with deployment guards before policy
mutation, each purge batch, each sweep and success. A failure of the post-purge smoke is a failed
delivery, not a rollback or proof that no mutation occurred. A successful purge and the workflow's
two sweeps still require independent canonical readback before accepting publication.

All cache targets share one non-cancelling concurrency group so scheduled Tasks delivery cannot race
Gym/portfolio rule ordering. Per-rule POST/PATCH preserves other rules and restricts any new rule to
`/Tasks/`; no zone-wide purge, token transfer, expanded permission, backend or user data change is used.
The existing read-only GitHub token can inspect public Tasks metadata; the existing Cloudflare credential
remains in Gym's production environment, not in Tasks. A fixed manual `tasks` dispatch is also available
with full current commit and expected revision.

For each later Tasks publication, Max prepares a normal Gym PR updating only the fixed request plus its
new knowledge record after the Tasks SHA/revision and Pages deployment are known. Two independent
same-head reviews and green CI still precede merge; no manual login, YAML churn, cross-repository token,
repository-dispatch service or user command is required. A request with a different repository, extra
fields, malformed identity or a superseded SHA fails before any delivery; the declared revision must
then match checked-out metadata before any mutation. A stale marker is not a rollback instruction.

This is an explicit reviewed cross-repository handoff, not a webhook from Tasks: a Tasks merge alone
does not trigger the Gym workflow. If no handoff PR is merged, only scheduled catch-up observes that
release. The marker/workflow push and cron are both Tasks-only operations; the former explicitly reconciles
and purges, the latter reads first. Existing Gym/portfolio dispatch and Gym Create Release routing
remain unchanged. GitHub Actions itself may still queue or fail a run, so an accepted merge is not a
guarantee of completion time. Skip annotations must
not be used on delivery-request commits. See [GitHub trigger filters](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/trigger-a-workflow)
and [schedule limitations](https://docs.github.com/en/actions/how-tos/troubleshoot-workflows).

The Tasks contract PR must land before this control-plane integration. Before declaring delivery,
two independent final-SHA reviews and all checks are required in both repositories, followed by
actual push/scheduled/dispatch success and canonical verification. Synthetic tests and CI do not establish
that the production token has the required capability or that an installed Android client updated.
Already-open/browser-cached Taskify clients need a separate safe client-updater slice; no Taskify service
worker or private data caching is added here.

# Module boundaries acceptance and v2.8.10 publication

**Objective 7 is accepted and published**, December 4, 2026 UTC. Objectives 1, 2, 3, 5 and 6 remain delivered.
**Objective 4 is still open** for actual physical iOS Safari and Home Screen PWA evidence.

## Exact source, independent reviews and normal merge

- Accepted baseline: `6f927ce3e58e4617ac613aefa857688dae439a17` / v2.8.9, including the editor documentary closure.
- Reviewed source: [5e28b59](https://github.com/metalfurius/gym/commit/5e28b59eb123bdb9494970e59718faaa4f178f1e).
- Normal protected [PR #119](https://github.com/metalfurius/gym/pull/119) squash merge: `14770d04d37ff2b31da4879e6ec2b599ec986172`, December 4 at 15:55:00Z.
- Reviewed and merged tree: `5ba4a4c8bd1c5affab3ba115fe3afaf83eac42f4`; every Git blob matches, with the expected baseline parent.
- Two distinct independent **GPT-6.1-Sol / xhigh** judges formally approved that identical source, MOD-01 through MOD-06, before merge. A report SHA-256: `d830eb75fcbfe2e22d39ed2c6d2a48235212fc540c0fb7d817d05ab278806214`; B: `551948e09ed2038a9da39953884dc28b0b8441eb82987a78655ae1762474e886`. Neither consulted the current counterpart.

[Immutable originals, per-file hashes and standalone verifier](../Validation%20Evidence/2026-12-04-modules-published-v10/README.md)
preserve the complete root/native/hosted/parity evidence, both reviews and independent probes, failed initial
diagnostics, exact merge and original production ZIP/JSON. The final acceptance packet deliberately retains
formalObjectiveApproval=false and published=false as its pre-verdict creation state. Later verdicts establish
implementation approval; the subsequent actual artifact and this record establish publication.

The original individual [plan and six criteria](roadmap/07-module-boundaries.md) remain unchanged. The older
unaccepted local branch was not merged wholesale. Its useful feature delta was integrated onto the accepted
baseline while retaining every later outbox, Hub, backup and editor correction. The
[ownership/import map](module-boundaries-integration.md) and [pure boundary map](module-boundaries-foundation.md)
retain their original pre-review implementation notes, now explicitly labeled historical.

## Completion criteria and evidence

| Criterion | Accepted evidence |
| --- | --- |
| MOD-01 | Four pure cores behind all 19 compatibility exports/five constants; explicit weekly-preference and Hub factories; app DOM adapters/delegates; once-only replay initialization. Independent AST graph audits find no transitive app/auth-UI dependency in either manager and only core-to-core imports. Fourteen moved function bodies match the accepted baseline after explicit dependency substitutions. |
| MOD-02 | 228 typed pure-output comparisons across ES/EN and three time zones match immutable accepted main and the retained historical oracle. Eleven complete actual-app document/descriptor/UI phases match. Raw/legacy aliases, unknown fields, same-day distinct identities, deduplication, goals, null-safe metrics, true zero and measured-duration behavior remain intact. |
| MOD-03 | Old/new descriptor fixtures, tied logical clocks, causal targets, unknown-base conflicts, account changes/return, durable overlays and recomputation retain ownership/order/timestamps. Observed conflict IDs and atomic receipt acknowledgement remain; a rejected dispatch does not cancel durable intent. Shared and native outbox restart/reconnect/race/negative checks pass. |
| MOD-04 | All five full read-scenario objects / 40 phases exactly match accepted v9, including request distributions, document counters, labels and telemetry reconciliation. Fresh presentation adds zero session reads; empty/latest/expiry/overlap/truncation behavior is bounded. Native Hub offline cache/completeness checks and all idle-repair guards, including session.edit, pass. |
| MOD-05 | All seven imported new modules are cached and hashed among 100 local assets. Release/two-build and native normal/delayed/immutable-source upgrades pass, with exact workout preservation and offline restart. The immutable-source case installs original v9/base then v10/reviewed source; synthetic labels/shell remain explicit. Separate real-app Hub process restarts execute the new module graph offline. |
| MOD-06 | Full diff stays within behavior-preserving responsibilities, equivalent test mocks, documentation/QA and coherent release metadata. All 20 root groups finish with expected exits, all 16 required hosted checks pass and exact-tree CodeQL has zero results. Quick Log/preferences/history/progress/export/editor/offline journeys and retained negative controls pass. |

## Verification scope and retained failures

Root source validation: **1,723 tests / 120 suites / zero failures, errors or skips / 85.98% statements**.
The 20 groups cover clean install, lint/no-skips, backup/editor/native-driver positive and negative checks,
app/offline/full coverage, Hub/outbox positive and negative checks, normal/delayed/immutable-source upgrades and
release integrity. The deliberate corrupt-copy driver negative correctly exits 1 with its expected error and
clean teardown; expected failures are not presented as successful product runs.

All nine PR workflow runs explicitly bind to source 5e28b59. CodeQL analysis **2317946329** binds merge
`a16bf8750ade62e9a591727166c5dac587b4538f` to the baseline/source parents and identical tree, zero results,
empty error and no open PR alerts. Judge A independently ran 116 focused tests, typed/read parity and static
checks. Judge B independently ran all 1,723 tests, pure/typed/read parity and static checks. Both separately
validated graph/cache/source blobs and the final native/hosted packet.

The first port diagnostic remains **failed: four suites / 38 tests, with 1,685 passing**. Four tests still mocked
the previous auth getter location. Adding the equivalent auth-state mock, without changing assertions, made
all 48 focused tests pass; the final frozen source then passed all shared checks. The local global format
check remains exit 1 / 102 warned files under the unchanged advisory policy. Judge B's external verifier typo
and failed diagnostic log are retained alongside its correction; they did not change application source or
conceal a failed product test.

Pure/typed/read comparisons use the repository Firebase transport mocks in actual application modules. Their
counters are **not billing or live backend measurements**. Native tests use owned isolated profiles and synthetic
SDK data. The source update records original Git app hashes/manifests for v9 and v10, while retaining the
runner's **v2.7.0/v2.7.1 fixture labels and shell**. It is not an authenticated production-origin installed-client
journey. Separate actual-app offline Hub loading supports MOD-05. November fixture clocks are scenario inputs;
the checks ran December 4. No new actual-service writes, physical iOS run or installed v9-to-v10 user journey is claimed.
Accepted actual sync/editor/backup evidence remains in its original ledgers.

## Actual deployment, purge and canonical verification

[Pages workflow 47370101350](https://github.com/metalfurius/gym/actions/runs/47370101350) deployed the exact merge.
Deployment **8290404090**, status **23960070338**, succeeded at **15:57:10Z**.
[Cache workflow 47370216919](https://github.com/metalfurius/gym/actions/runs/47370216919) then passed on that same target/control SHA.

[Artifact 15859531484](https://github.com/metalfurius/gym/actions/runs/47370216919/artifacts/15859531484):
**21,178 bytes**, SHA-256 `426695681073394d286390011da278180706842a2e768a59bf11219e3073f3fd`,
matched GitHub metadata **before** strict single-file extraction. The retained JSON is **214,613 bytes**, SHA-256
`2159b4081ee86038ecaea361b073c0a2d4be8d997f32c191b0cc2b4a6ffd9a9b`.

Independent offline reconciliation checks the exact source/merge tree and base, every release asset against Git,
**103 canonical purge URLs / five 25-or-fewer-URL batches**, two successful **103-response** sweeps, deep release
metadata equality and **202 non-HTML response hashes**. HTML uses revision validation because the CDN transforms it.
Both transports are cloudflare-challenge-browser. Sweep starts are **11,741 ms** apart; the separately reported
inter-sweep wait is **5,922 ms**. All **nine ordered checkpoints** (ready, five batches, two sweeps, before-success)
bind the same successful deployment/status/target. All **nine original main workflows** completed successfully;
initial in-progress snapshots remain historical, alongside the terminal record.

## Remaining objective

QA-05 physical iOS remains not run. The December 4 local inventory found no present Apple device, inspection
bridge process or bridge command. It does not prove a Safari/PWA result, and desktop/mobile viewport or emulated
WebKit evidence cannot close that criterion. The roadmap keeps objective 4 as its only active priority.

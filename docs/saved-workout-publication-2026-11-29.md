# Saved-workout editing acceptance and v2.8.9 publication

Published November 29, 2026 UTC; publication evidence independently reconciled December 4. **Objective 6 is accepted and published.** This record captures its PR #118 closure. Objective 7 was subsequently [accepted and published as v2.8.10](module-boundaries-publication-2026-12-04.md); objective 4 physical iOS remains open.

## Reviewed source and normal merge

- Baseline: `1b2213f3cd00a6784d4d11c2c0d87eb6a0e50664` (accepted v2.8.8 and its documentary closure).
- Reviewed final source: [9f2f887](https://github.com/metalfurius/gym/commit/9f2f887e26b094c1246272ea45a59f66ab56b52f).
- Normal protected [PR #115](https://github.com/metalfurius/gym/pull/115) squash merge: `dd9096ed62f3ffd9d40d1176f46aba47ed9ad0b5`, November 29 at 17:57:21Z.
- Reviewed and merged Git tree: `e9e1713c8200c90e780d7e4b3157f91f743127ca`; all Git blobs are identical.
- Two distinct independent **GPT-6.1-Sol / xhigh** judges formally approved that identical source, EDIT-01 through EDIT-07, before merge. A final report SHA-256: `564f1d424012c255ea994bf2415821df58e37861c26c2472afedc0cf16a7d8e0`; B: `60839c57461b4d18bb077f2b36fb4672b67428e536c0ba435a4980d7c914506f`.

[Immutable originals, per-file hashes and standalone verifier](../Validation%20Evidence/2026-12-04-editor-published-v9/README.md) preserve full source/acceptance packets, both reviews, actual-service traces, exact merge and original production ZIP/JSON. The pre-verdict packet deliberately retains formalObjectiveApproval=false; later final verdicts approve the implementation, while this publication record supplies the subsequent deployment evidence. Earlier failed candidates retain their original status.

## Completion criteria and scope

| Criterion | Accepted evidence |
| --- | --- |
| EDIT-01 | Allowed paths validate decimal/comma/signed bodyweight loads, whole reps, notes/labels and measured duration. Raw before/after checks preserve document/session ID, original date, owner/routine and counts. |
| EDIT-02 | Typed raw authority preserves unknown fields, int64/special numeric/timestamp values, legacy names/types/load aliases and goals. Measured duration is distinct from a routine goal. Untouched malformed data remains inspectable; view-only aliases do not rewrite it or invent measurements. |
| EDIT-03 | Real durable offline chained edits survive an offline owned-profile restart, reconnect exactly once and keep immutable IDs/payloads. Receipts/heads, queue failure/recovery and cold-cache/acknowledgement transitions were checked independently. |
| EDIT-04 | Two real clients hold different baselines, detect the concurrent change, inspect current/local values and resolve with a fresh operation. Remote deletion retains/copies the local draft without recreating the document; ABA account fencing and exact clipboard content are checked. |
| EDIT-05 | History list/detail, Progress selectors/chart/stats/table, previous-workout suggestions, calendar and Daily Hub agree with raw server data. Both final business views contain six sessions; month/week/day counts are six and queues empty. No duplicate is created by editing. |
| EDIT-06 | Actual native keyboard actions, focus/cancel/error/status observations and ES/EN DOM values pass on Windows and Ubuntu, with matching server results and public clipboard checks. Actual embedded PNG clips are not legible dialog visual evidence and are excluded from visual claims; synthetic native visual coverage is separate. |
| EDIT-07 | Exact-source shared/native/negative/release/upgrade gates, controlled read parity and all required hosted checks pass; independent judge probes cover legacy cold reads, null neighbors, true0/unavailable per-metric values and same-set volume. |

## Actual paired execution

[Workflow 46290583811](https://github.com/metalfurius/gym/actions/runs/46290583811), run UUID `310d1cd4-d020-4e48-aba9-3abe7a21ed2a`, exact H9/v2.8.9/93 assets. Windows A and independent Ubuntu B each completed **27/27 ordered phases** using the actual Firebase11.6.1 SDK/auth/Firestore against their owned loopback candidate origins. This is actual-account/backend evidence, **not production-origin UI, a physical phone or an installed-PWA upgrade journey**. Calendar fixture instants are March 5/12, 2027; they are test scenario clocks, not execution dates.

Both final results report passed, primaryError=null and cleanupErrors=[]. B job 141433052288 and evidence upload succeeded. [Artifact 15321703548](https://github.com/metalfurius/gym/actions/runs/46290583811/artifacts/15321703548):66,387 bytes, SHA-256 `1cb0f819869259138062a58f4ae5c1f971fb503cbffa098f9090fcd0c7dc0344`, verified before strict four-entry extraction. Both judges independently reconciled61raw snapshots, six typed before/after transitions, nine receipts (seven applied, one conflict, one deleted), five head observations, chained intents, copies and eight dependent-surface observations.

Final warm-cache intervals reported zero application reads/writes and zero session events/documents in both clients; these are instrumentation observations, not billing. Normal UUID-scoped cleanup plus a subsequent read-only enumeration confirmed **0 sessions / 0 routines, counter 105→126 without reset**. Immutable receipts/heads/control and frozen outcomes remain. This is the November 29 observation, not a new December 4 backend cleanup.

## Source gates and read budget

All **19 root gate groups** passed: npm ci; zero-warning lint; no skipped tests; backup positive/negative; editor positive/negative; native driver positive and deliberate corrupt-copy negative (expected exit 1 with matching error and clean teardown); app/offline journeys; full coverage; Hub and outbox positive/negative; normal and1,500 ms-delayed upgrades; two-build/release integrity. **1,711 tests /117 suites /85.86% statements**. All **16 required hosted checks** succeeded after the actual run.

Raw workflow metadata ties all nine PR runs to head9f2f887. CodeQL analysis 2272330016 binds merge 179bbdf316bdc72d0354e8c09f1c44a46ad6384f to baseline 1b2213f and H9, identical tree, zero results/error/open PR alerts. This is source-scoped security evidence, not a suppression or admin bypass.

Fresh accepted-v8 versus H9 measurements cover five fixtures / 40 phases with identical telemetry labels, request/document distributions and reconciliations, weekly query cycles2→2 and zero fresh-cache session reads. The transport is controlled SDK mocks with actual app modules; it does not claim measured billing savings.

## Actual production publication

- Pages run 46292462716: deployment 8149064141, successful status 23443659360 at 17:58:30Z, exact reviewed descendant dd9096e.
- [Cache workflow 46292503542](https://github.com/metalfurius/gym/actions/runs/46292503542): **96 URLs / four purge batches**, two **96-response** canonical HTTPS sweeps. All 200/v2.8.9/passed, without query cache-busters. The starts are 11,928ms apart; reported wait since the preceding sweep is 5,816ms. Eight checkpoints name the same successful deployment/status/target.
- Independently reconciled **188 non-HTML response hashes** against immutable Git blobs; HTML uses revision checks because CDN transformation changes its bytes. Live release metadata deeply equals reviewed release.json, **v2.8.9/93 cached assets**.
- [Artifact 15322492225](https://github.com/metalfurius/gym/actions/runs/46292503542/artifacts/15322492225): ZIP 19,784 bytes, SHA-256 `6fbcc7b41157b44fb9df4d219fb4473c8ebecc9b80db0dfc908f267be42cc266`, verified before extraction. Original JSON 199,363 bytes, SHA-256 `125d1878bbbef2539e173ede427be217f22e26dea7cb17e2d3f2b5f539d0574a`. Transport: cloudflare-challenge-browser.
- All nine original main workflows succeeded: Pages, Create Release, cache delivery, Tests, CodeQL, Firestore Rules, Browser Gates, Lint and Format Check. Their exact-head metadata was rechecked December 4. No separate installed-v8→v9 or physical iOS proof is claimed.

The independent verifier handles canonical responses as a dictionary, including the empty root-path key. The initial ad hoc array lookup and PowerShell object conversion failed during verification, not deployment; using the actual dictionary schema completes reconciliation without rerunning production or the actual27 test.

## Preserved failures and remaining roadmap

Four earlier actual attempts remain failed: H2 A1/B2, H3 A0/B0, H5 A1/B2 and H6 A4/B4 of27. H4,H7,H8 were never dispatched. Their routine/auth/capture/alias regressions, original failed gates/probes, conservative cleanup and limitations stay in the dated ledgers. H8's mandatory native replay gate remains failed; its later13 diagnostic passes did not override it. The reviewed H9 QA-only barrier resolved the demonstrated coalescing mechanism and then passed a fresh complete19 gates and actual27; no deadline/oracle/protocol/allocator relaxation occurred.

[Current roadmap](../UPGRADE-PLAN.md): objective 4 actual Safari/Home Screen remains open; module boundaries (7) are the next independent implementation while device access is unavailable. Keep all accepted sync, Hub, backup and editor contracts as its baseline. Backup restoration implementation, social features and nutrition remain deferred.

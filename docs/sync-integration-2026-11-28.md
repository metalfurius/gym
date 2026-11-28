# Objective 2 integrated verification, November 28, 2026

**Latest status: unpublished write-retention/Hub integration; no final acceptance.** Both cc389d4 and c872d97 were rejected. The latest policy below supersedes local cancellation certificates; actual60 has not started on either rejected head.

**Unpublished v2.8.6; final acceptance remains open.** Baseline is main
`3cf38202e5974acf97d0b2926ca365acf7019eba` (published v2.8.5). This record prepares one frozen source for full
checks, independent reviews and the extended real-account run. It does not substitute authoring fixtures or
the older real 47-phase run for final acceptance.

## Integrated corrections

| Component | Immutable author source | Scope and recorded checks |
| --- | --- | --- |
| Private QA artifact output | `8da62faf1c3609e0be938e926d240839b1d37722` | Exclusive private allocation and retained descriptors; 18 real filesystem regressions; genuine CodeQL 32/33 removed by actual analysis on integrated ancestor `991c96f` |
| Monotonic conflict metadata | `50c1aea40f9075d13ac2702b521e43be062542ac` | Known canonical week survives stale producers and cold restore; contradictory weeks fail closed; fresh owner/week resolution preconditions; 16 regressions |
| Offline explicit resolution | `8c91a2bdf5ddd56b42fe542725300f794b9f529e` | Immutable observed conflict IDs; one atomic local batch accepts the replacement and resolves only eligible observed conflicts; 13 regressions and native abort/unknown-commit recovery |
| Extended real QA driver | `3732b0ce88302d45354bc72b0ca8b00d8141d7ad` | 60 phases, all original 47 phase objects retained; authoring checks only, no actual backend execution of these additions yet |

The offline-resolution baseline reproduces a coherent server revision 6/conflict receipt 6, then an explicit
Settings change queued from base 6. Before correction its applied receipt 7 left the old conflict pending.
The [new descriptor contract](weekly-observed-conflict-resolution.md) binds only the conflicts actually observed
by that user for that week. Direct acceptance and replay share the same atomic acknowledgement path. A storage
abort or uncertain commit retains enough durable intent to recover the original receipt after a cold restart;
later conflicts and other owners/weeks are preserved. Legacy descriptors without the optional field remain readable.
No Firestore payload, server policy, journal version, dependency ordering or original timestamp was changed.

The dated component ledgers preserve earlier failures, incomplete interrupted output and corrected fixture
assumptions. Their individual test totals are component evidence, not a claimed full run of this integrated head.
Root checked all component Git blob hashes. Attribute conflicts were resolved by retaining each scoped rule;
PNG artifacts were restored from exact original blobs. The QA security test's expected phase count changed from
47 to 60; no assertion was removed. One redundant EOF blank in a console lint artifact was normalized, with its
original bytes/hash retained in the QA authoring manifest.

## Required final evidence

The new real scenarios add an offline strength capture and Quick Log, cold restart with exact IDs/dates/payloads,
exactly-once replay and both-client surface checks; a mixed-week queue where one chain conflicts while the other
progresses, followed by an offline explicit replacement; and cold offline readback after deletion. Both UIs must
also reload and agree with the final server baseline after cleanup. Real SDK/auth/Firestore, independent Windows
and Ubuntu hosts, native storage, fixed synthetic UIDs, new UUID, matching clean SHA and an unfrozen calendar pair
remain mandatory. No policies, counters, receipts or frozen outcomes may be reset for a retry.

The [historical 47-phase run](real-sync-47-2026-11-27.md) remains valid only for source `949c791`; judge B's scoped
assessment and its three coverage gaps are retained. That run and native fixtures complement the final run;
they do not close SYNC-01 through SYNC-07 or approve this source.

The actual backend was freshly read on November 28: exact separately reviewed rules source
`96c0f5bbbde95808b666c62586ad5caa507f3dfe7007c65d6d4c9f97de24c451`, 12,878 bytes; ruleset
`000a8e44-8c4a-44f2-8c77-7eb222f7aee4`. The successful actual Rules API release response reports server update
time `2026-11-27T18:02:01.679414Z`. The source remains the editor server component from `618cacce`, ahead of
main's base rules file. Its limited two-judge deployment approval does not approve an editor/frontend merge.

Root's combined QA tooling run passed 147 tests in 8 suites on integrated `875d7f8`, with lint, release integrity
and clean-source guards passing. Ancestor `991c96f` passed all 16 required hosted checks, including 1,182 tests,
82.03% statements, Linux filesystem cases and actual CodeQL. These are precisely scoped prior results. The final
integrated source still needs its own full gates and real 60-phase result, followed by two independent
**GPT-6.1-Sol xhigh** approvals of the identical frozen SHA. Run artifacts and immutable CI references must be
attached to that review record without changing source during execution.

Production publication and the retained OS-installed v2.8.5 PWA's actual update/offline/reconnect journey are
subsequent delivery evidence. A fresh November 28 cold/offline readback preserved its exact workout contents,
latest pre-update autosave timestamp and visible v2.8.5 footer/meta. Physical iOS remains a separate open quality
gate; no device result is inferred from desktop Chromium or native fixtures.

## Follow-up after independent rejection of cc389d4

Both independent GPT-6.1-Sol xhigh judges returned **REQUEST_CHANGES** on
`cc389d42320ecf6bf11949203505cca06ceb08b0`. Its 11 root gates (82 suites / 1,257 tests, 82.29% statements) and all
16 actual required hosted checks passed, but three reproduced correctness/evidence findings remained. Passing
checks did not override either rejection. No real 60-phase run was started on that rejected source.

| Correction | Immutable isolated source | Scope |
| --- | --- | --- |
| Invocation-bound rejection recovery | `16e39c38311ede8a0e9178be6ca62750512b4a33` | A trusted pinned-SDK no-commit proof and durable settlement of only the current cache tickets are required before automatic session cancellation; unknown outcomes retain the original intent. See [the contract](session-rejection-proof.md). |
| Warm Progress offline completeness | `4a984ce79cf119e84a5a9cb5ebb6f50b59e0a051` | Offline observation downgrades session/chart memory and updates the public notice immediately; retained data, ES/EN, cached navigation, refreshed reconnect and account isolation have five public-application regressions. |
| Complete original session oracle | `3dcc49399cd5476bd98c1c4e7a2ecbc3f8ed558b` | Independent typed/frozen queue payload precedes replay and cold restart; raw REST comparison checks every field before adopting observed hashes and again after reload. Only the actual fechaIso-to-fecha transform is allowed. |

The [rejection ledger](../Validation%20Evidence/2026-11-28-rejected-session-barriers/),
[Progress ledger](../Validation%20Evidence/2026-11-28-progress-offline-completeness/) and
[full-payload ledger](../Validation%20Evidence/2026-11-28-live-qa-full-payload/) retain the independent baseline
probes, failed/partial authoring attempts and precisely scoped final checks. Progress passed 83 suites / 1,262
tests (82.42%) and a pinned native local upgrade fixture. The oracle passed 189 focused tests (147 existing plus
42 new). Those individual results are neither a combined-head result nor actual Firebase acceptance.

The updated source and component-integrity manifests identify the combined code bytes without referring to
their own later documentation commit. Full source gates, required CI and two fresh independent reviews must
match the resulting frozen SHA. Both code audits precede the real run; formal objective acceptance still
requires its actual same-source 60-phase result. No receipt, policy, counter or frozen outcome may be reset.

Both judges independently verified alert 34 as a contextual false positive: the validated closed UUID is
serialized as a JavaScript literal for direct CDP evaluation, with no HTML sink. It was dismissed with that
recorded rationale, not suppressed in source/configuration. Genuine artifact-race alerts 32/33 were corrected
in code and removed by actual analysis; baseline open alerts 17/18/19/22/23 remain separately identified. The
new frozen head still requires its own actual CodeQL check and merge-parent/tree verification.

A second read-only check at `2026-11-28T18:46:12.464Z` captured successful fixed-project Rules API release
and ruleset response bodies from a new owned background Console tab. Both the active release ID/update time
and the actual rules source hash/12,878 bytes matched the reviewed editor server component. This additional
record makes no new UI editor hash claim: its strict top-level CodeMirror probe was terminated after the
authoritative API read, and its own tab was closed. No account write or user-browser closure occurred.

## Superseding follow-up: durable write retention

The c872d97 checkpoint passed all 11 root gates (86 suites / 1,327 tests / 82.57%) and16 actual required hosted checks, but both independent audits requested changes. A proved in two native tabs that a sibling could commit the same intent after a local rejection proof and before terminal cancellation. Both judges separately proved the Hub warning could disappear offline through fresh RAM. Neither reported a false historical finalization from that Hub issue.

The same-intent race was then reproduced with the actual Settings handler and transactional weekly utility: serverrevision 6 / stale denied-proof snapshot 6, sibling receipt 7 / target 5 with lost ACK, followed by an incorrect cancellation that stranded the previously observed conflict. The new policy retains all five durable account write types on errors in both common execution and direct Settings; only routines.fetch retains its former read-error cancellation. A local NoCommit proof now settles only its own cache tickets and never terminalizes an intent.

| Component | Immutable isolated checkpoint | Scope |
| --- | --- | --- |
| Session intent retention | `8ef3dcd060fcbfb123c6d8409a729277f6820c4b` | No automatic cancellation; six dispatcher variants and three native mutation cases with original identity/receipt recovery |
| Hub completeness/cache validation | `fb6c6c08ba14d21730cde0f902cc83d0233472f7` | Immediate offline notice,8 public regressions, durable snapshot validation before online RAM reuse |
| Weekly intent retention | `447ce3ffb5a96e6ecbe0d59b0c6bb1fa18a62142` | Common five-write policy and direct Settings preserve intent/observed IDs; native multitabreceipt 7 replay accepts/resolves without revision 8 |
| Normal observer integration | `716e6191482b2ad24cd78299bb6d489070c56ad6` | Removes the extra manual connectivity refresh; exact author-supplied auth-only fixture passes on the combined app |

The [new integration ledger](../Validation%20Evidence/2026-11-28-objective2-write-retention/) records 96 source/rules entries and422 component object checks, exact app composition and84focused passing tests across 8 suites. Individual full/native checks remain scoped to their components. Both rejected candidates and all failures remain historical; neither green checks nor these fixtures substitute for the new frozen head, its own complete gates, the real60 run and both identical-SHA approvals.

The five-write policy, attempt-only cleanup and normal-observer cache recovery are dependencies for later goals. Saved-edit REST must retain its own durable intent and supply its own attempt proof for cache cleanup; MOD-07 must preserve this policy and the direct Settings path. Payloads, original timestamps, observed conflict identities, queue wire format and backend schemas remain unchanged.

November28 real acceptance follow-up: both judges requested changes on `dbdb4e6` after the actual Windows/Ubuntu run failed its final paired gate (A59/60, B60/60 then peer failure). Both independently reproduced a pending routine refresh erasing a newer selection. The correction preserves a still-valid choice when cache/server results apply, with explicit empty/removed/account-switch cases. The [failed real60 record](../Validation%20Evidence/2026-11-28-real60-failed-dbdb/) retains originals and both verdicts; the [selection correction](../Validation%20Evidence/2026-11-28-routine-selection-refresh/) records baseline2FAIL/4PASS and candidate6PASS plus focused39PASS. This reproduced race is a plausible explanation, not a proven unique cause of the recorded timeout. A new frozen head, all gates, both renewed reviews and a complete same-source real60 remain required. No objective is closed.

# Daily Hub integration onto accepted public v2.8.6

This unpublished objective-3 candidate is composed onto exact published main
**affa033a845b38fffd2c153e2203dc0c06124bea**, using only the old feature delta
ac5f08e4f75e741e77abbb6aced8a4758121425b..56e5f1f0ee72ca5194f60c04f9940e1099098cca.
An attempted ordinary rebase and then a squash merge were discarded in this owned worktree:
main had squashed the sync changes, so an ordinary merge base included obsolete sync ancestry.
The feature-only three-way patch is the composition authority. Original checkouts remain untouched.

The new version is **v2.8.7 / 76 cached assets**, currently unpublished. All durable write, NoCommit,
weekly conflict, full payload and routine-selection fixes of accepted e55/public affa remain inherited.
The only new app integration corrections are a guarded idle repair when a rejected retained session
attempt evicts the derived snapshot without an accepted mutation, and a limited-data notice while
an invalidated snapshot is being refreshed. Accepted ACK events do not duplicate reads. The repair
requires verified queue view, current owner/scope, online idle dispatcher, no executing/staged/unknown/
acknowledgement entries, an owned retained session intent and no persisted snapshot. Session/edit
integration must add its future type to this gate when objective6 introduces it.

## Reproduced integration regressions and corrections

- First composition: 68/69 passed; existing rejected-session-barriers recovery found an absent durable
  snapshot after NoCommit and normal authentication replay. Its source test was not changed.
- A discarded broad memory-cache hypothesis caused an additional memory-only regression and did not
  fix recovery. The probe remains failed; the utility change was reverted.
- Targeted idle repair passed all 49 tests in its three focused suites, including read measurement.
- Combined check: 82/83 passed; the existing connectivity test found a falsely complete notice while
  an invalidated fetch was pending. The fetcher now downgrades completeness before its first await,
  guarded by its current account/generation, and restores complete presentation only on verified result.
- The final focused subset executed 77 tests across six suites, all passing. The initially requested
  sync-completeness filename did not exist; the actual app-sync-completeness suite remains part of
  the required final full gate. No absent suite is counted as a pass.

## New current-main measurement

Both sources use the same mock SDK, app harness, fixed calendar, fixtures and navigation sequence.
Baseline modules were extracted from immutable **affa033**, not relabeled from the checkout.
Candidate app/helper hashes identify the final runtime source; final source manifests use Git buffers.

| Fixture | Weekly queries baseline to candidate | Returned documents baseline to candidate | Latest queries baseline to candidate |
| --- | --- | --- | --- |
| 3 recent | 5 to 2 | 15 to 6 | 0 to 0 |
| Empty | 5 to 2 | 0 to 0 | 3 to 2 |
| 3 old only | 5 to 2 | 0 to 0 | 3 to 2 |
| Exactly 1,500 | 5 to 2 | 7,500 to 3,000 | 0 to 0 |
| 1,501 | 5 to 2 | 7,505 to 3,002 | 0 to 0 |

Every candidate fresh-navigation phase has zero incremental session queries and returned documents.
The baseline already achieves zero in those fresh phases; the measured saving is login overlap and
expired overlap. Protocol/counter, preferences, History/routine and calendar costs and telemetry
reconciliation are retained in comparison JSON. These are controlled measurements, **not a bill**.

## Acceptance boundary

This ledger records pre-freeze composition, failed probes, corrected focused checks and measurement.
Required full frozen-head checks, native Hub restart/negative, native outbox26/negative, upgrade,
release integrity, hosted CI/CodeQL and both independent exact-head reviews must still pass before
merge. Final PR artifacts identify that SHA; no self-referential final evidence commit is claimed.
The snapshot browser fixtures use native storage and synthetic SDK, not a live backend or physical
mobile device. Older renewal ledgers remain historical. The actual real60 accepted predecessor and
v6 publication are recorded in [their ledger](../2026-11-28-sync-published-e55/).

The first full frozen-head attempt on 0900fb8 stopped at lint: newly archived historical helper scripts
were being treated as project executables (6 errors / 149 warnings). Their original bytes are now
archived as `.js.txt` / `.mjs.txt`, with original names and hashes retained. No lint configuration or
product/source bytes changed. The original failed lint and gate-state remain in this ledger; final
full checks must run again on the resulting new candidate SHA.

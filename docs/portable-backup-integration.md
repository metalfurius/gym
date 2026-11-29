# Portable backup integration on accepted v7

Status November 29: **accepted and published v2.8.8** through PR #113 after both exact-head reviews. [Final source, criterion results, actual publication and limitations](backup-publication-2026-11-29.md).

The following integration entries retain the results and pending gates at their original checkpoints. Their future-tense statements are historical; the final record above supersedes those statuses.

The base is accepted/published v2.8.7 main407beb6; the P0 closure document merge is e652bde. Only the old objective3-to5 feature delta (56e5f1f..1718ff8) was applied; old ancestry did not replace the accepted sync/Hub foundations. One local-first-cache signature conflict was resolved by retaining the accepted attempt-only NoCommit proof and adding the backup generation wrapper.

The implementation adds raw typed Firestore REST export of the captured owner's sessions, routines and preferences; bounded repeated full enumerations expose observed stability without claiming an atomic snapshot. Local-only files remain incomplete. Settings offers ES/EN accessible prepare/cancel/download states. Restore is **design only**, specified in [format and restore design](portable-backup-format.md).

Accepted per-intent retention, attempt-only NoCommit cleanup, unknown older attempt fences, original capture/session IDs/dates, latest valid routine selection and the v7 shared Daily Hub generation/idle repair remain prerequisites. Backup cache keys participate in the same owner lock and receipt-backed invalidation fences. Preference/routine backup invalidation releases its eviction lock before RPC so concurrent transactions can still race normally.

Initial focused integration: 187 tests / 10 suites PASS, lint ratchet PASS. Provisional local v2.8.8 metadata contains 84 cached assets; nothing has been published. Final immutable head, required shared/native/read-budget gates, renewed live scope and both exact-head reviews remain outstanding.

Historical actual backend evidence is retained separately: [paginated typed transport](../Validation%20Evidence/2026-11-27-objective5-live/README.md) at source 51302b9, and [ES/EN actual download/UI](../Validation%20Evidence/2026-11-27-backup-live-ui/README.md) at source 548e75c. These are scoped historical results, not whole-current-application acceptance. At initial f9, all seven backup core modules were byte-identical to those historical checkpoints. The successor changes only the application adapter to exclude the known routines.fetch read retry from pending-mutation metadata and UI count observation; the other six modules and the raw codec/repository/service remain unchanged. This does not make the whole current application identical. Renew the current actual UI/account/cache-adapter scope with the guarded real-service runner described in tests/README.md. No old failure has been relabelled.

## Initial frozen-candidate findings and follow-up

Initial f9c707 remained unpublished. Its full gate run stopped at coverage with 21 failed assertions (1,489 passed / 1,510 total): two retained NoCommit/cancellation suites still expected four cache groups instead of the new five. The follow-up asserts all five exact protected prefixes and their common attempt identity, retains original mutation/receipt/intent checks, and verifies receipt recovery clears all five. Those two suites now pass 33/33 cases.

Two further permanent regressions reproduced a metadata/presentation defect: a durable routines.fetch read retry was counted as an excluded pending write and invalidated a prepared file. Both failed before the adapter correction and pass afterward; actual owned writes remain counted and foreign-owned data remains excluded. The combined focused follow-up passes 41 tests across three suites. Full successor gates and both final exact-head approvals are still required.

The first actual current-source run passed four downloads with unchanged domain readbacks, but its whole-section screenshots clipped the lower summary. The guarded capture now scrolls the modal, records visible geometry, resizes only its owned headless window, and takes a separate summary image asserting every collection/as-of row is visible. Renew that actual-service run on the frozen successor; the original images/results stay retained.

Hosted f9 CodeQL also found incomplete regex removal of external script tags in the synthetic browser harness. The successor structurally parses trusted fixture HTML with parse5 7.3.0 (already locked, now explicitly declared for that tool), preserving local app modules and inserting the bootstrap without regex sanitization. Three focused parser cases pass; hosted reanalysis must confirm alert55 fixed, without dismissal. Both original phase-1 rejections, initial gate failure, parser oracle correction, and the aligned a727 actual-UI result are in the [renewal ledger](../Validation%20Evidence/2026-11-29-objective5-renewal/README.md).

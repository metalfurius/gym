# Portable backup integration on accepted v7

Status November 29: current-main integration in progress, unpublished; objective 5 remains open.

The base is accepted/published v2.8.7 main407beb6; the P0 closure document merge is e652bde. Only the old objective3-to5 feature delta (56e5f1f..1718ff8) was applied; old ancestry did not replace the accepted sync/Hub foundations. One local-first-cache signature conflict was resolved by retaining the accepted attempt-only NoCommit proof and adding the backup generation wrapper.

The implementation adds raw typed Firestore REST export of the captured owner's sessions, routines and preferences; bounded repeated full enumerations expose observed stability without claiming an atomic snapshot. Local-only files remain incomplete. Settings offers ES/EN accessible prepare/cancel/download states. Restore is **design only**, specified in [format and restore design](portable-backup-format.md).

Accepted per-intent retention, attempt-only NoCommit cleanup, unknown older attempt fences, original capture/session IDs/dates, latest valid routine selection and the v7 shared Daily Hub generation/idle repair remain prerequisites. Backup cache keys participate in the same owner lock and receipt-backed invalidation fences. Preference/routine backup invalidation releases its eviction lock before RPC so concurrent transactions can still race normally.

Initial focused integration: 187 tests / 10 suites PASS, lint ratchet PASS. Provisional local v2.8.8 metadata contains 84 cached assets; nothing has been published. Final immutable head, required shared/native/read-budget gates, renewed live scope and both exact-head reviews remain outstanding.

Historical actual backend evidence is retained separately: [paginated typed transport](../Validation%20Evidence/2026-11-27-objective5-live/README.md) at source 51302b9, and [ES/EN actual download/UI](../Validation%20Evidence/2026-11-27-backup-live-ui/README.md) at source 548e75c. These are scoped historical results, not whole-current-application acceptance. All seven backup core modules are byte-identical to both historical checkpoints; this does not make the whole current application identical. Renew the current actual UI/account/cache-adapter scope with the guarded real-service runner described in tests/README.md. No old failure has been relabelled.

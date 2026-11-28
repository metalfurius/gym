# Daily Hub renewal on the corrected sync and isolated fixture foundation

Local, unpublished renewal based on exact sync checkpoint
`ac5f08e4f75e741e77abbb6aced8a4758121425b`. Previous Hub checkpoint
`b458deec0b0ada8c549c6b80e3daa5d19c6b9434` is retained as
`codex/backup-roadmap-03-before-ac5-20261127-b458`. The rebased source parent
is `66d35c44d61ee1c9dc3a01082ddf3cf5014a8717`; final index manifests identify
the bytes measured before this evidence commit. No roadmap objective is closed.

The session manager and offline manager are byte-identical to ac5, including
original prepared-capture payload/context recovery after a routine changes or is
deleted, readonly form/raw guards, routine identity checks, canonical legacy
conflict week metadata and original-timestamp fallback. Both app resume callers
retain their awaited restoration. The V3 journal/order/storage foundation is
unchanged. The snapshot helper is byte-identical to the previous Hub checkpoint.

The current 26-scenario isolated outbox runner/verifier and bootstrap are retained
from ac5. The obsolete single-origin weekly restart and old diagnostic wrapper
from the 9a renewal were dropped when resolving the rebase; their historical
source/evidence manifests and all failed runs remain unchanged. The new fixture
keeps each genuinely concurrent/cold scenario's complete profile and data and
verifies retained journal hashes, while separating unrelated origins. Its
180-second signal and four-minute CI limits remain unchanged.

Executed with Node v24.12.0 / Windows and pinned native Chromium 158.0.8127.36.
Jest/coverage completed before native browsers. Transport is synthetic SDK/mock
Firestore with actual app modules and native browser storage, not a live account
or Firebase billing measurement. No emulator or external service was started.

| Check | Result | Evidence |
| --- | --- | --- |
| `npm ci`, lint ratchet, no skipped tests | Exit 0 | `npm-ci.txt`, `lint.txt`, `no-skips.txt` |
| Focused snapshot, actual app, durable capture and offline-manager regressions | 4 suites / 109 tests passed | `focused.txt` |
| Complete coverage gate | 79 suites / 1,192 tests passed; statements 81.33%, minimum 70% | `coverage.txt`, `coverage-summary.json`, `full-junit.xml` |
| App / offline recovery and retry | Exit 0 / exit 0 | `app.txt`, `offline.txt` |
| Immutable ac5 versus candidate read matrix | Same five fixtures; weekly queries 5 to 2; no fresh candidate session queries; documents, minimum units and metadata separate | `baseline.json`, `candidate.json`, `comparison.json` |
| Native Hub and outbox, each positive and actual cleanup negative; PWA upgrade; release integrity; multiple-pending probe | Final exit/status records in `gate-results.json` and `native-command-exits.json` | Adjacent logs and complete native artifacts |

The explicit multiple-pending probe retains the older unknown RPC after another
mutation succeeds and blocks cache persistence/finalization. Owner, empty result,
30-second TTL, injected calendar clock, completeness, offline cold restoration,
inflight/ABA and bounded-query behaviors remain in the focused/full/native
checks. Local metadata remains v2.8.6 / 76 cached assets, without a version bump.

Only this new directory contains renewed evidence. Earlier 660/353/9a records,
including their failed deadline runs, retain their original source and scope.
Canonical manifests use Git index LF bytes with BOM retained and binary PNGs.
Final integrated CI/CodeQL, exact-SHA independent reviews, real two-client/device
acceptance and publication remain parent-owned. This work performs no service,
credential, push or merge operation.

# Pure calculation boundaries

**Subsequent accepted publication:** objective 7 is accepted and published as v2.8.10 through PR #119.
[Both exact-source approvals, completed criteria, final evidence and actual deployment](module-boundaries-publication-2026-12-04.md).

The implementation note below is retained as its **pre-review historical checkpoint**. Its candidate/pending
statements describe when it was authored; they are not the current publication status. Initial failures and
synthetic/live limits remain unchanged.

Current integration baseline: accepted main `6f927ce3e58e4617ac613aefa857688dae439a17`, published v2.8.9.
This objective-7 candidate is not yet accepted or published. See the [integration record](module-boundaries-integration.md)
and [unchanged acceptance criteria](roadmap/07-module-boundaries.md).

| Module | Responsibility and explicit inputs |
| --- | --- |
| `js/utils/quick-log.js` | Compatibility facade: preserves all 19 export names and five constants; supplies the existing default clock and current language/locale |
| `js/utils/quick-log-capture.js` | Notes, payload parsing and wire model creation; supplied time, copy and timestamp factory |
| `js/utils/weekly-consistency.js` | Targets, local calendar weeks/window, timeline and streak metrics; supplied date, sessions, targets and frozen outcomes |
| `js/utils/daily-hub-state.js` | Pure presentation state assembly; supplied date, data, translation and locale |
| `js/utils/session-calculation-inputs.js` | Shared text/date parsing and persisted session identity/deduplication |

The four cores import only one another. The isolation fixture executes them while ambient clock, DOM, storage,
navigator and network access throw. Required direct-core dates must be valid; the facade retains existing caller
fallback behavior. Calendar boundaries stay local. Cache elapsed time remains separate from the calendar clock.

The frozen corpus `docs/evidence/pure-calculations-baseline-51302b9.json` retains its original unpublished
historical source identity. It is not evidence that that old source was accepted. The current comparison must
also execute immutable accepted main with the identical fixtures:

```sh
node scripts/pure-calculation-parity.mjs --baseline 6f927ce3e58e4617ac613aefa857688dae439a17
```

This checks typed outputs, export signatures and constants across Spanish/English and UTC/Paris/Los Angeles.
The original oracle cannot be rewritten from a newer baseline. Historical results cannot replace renewed checks
on the final candidate. No wire fields, numeric normalization, persistence, queue policy, completeness authority
or product behavior change belongs to this extraction.

# Progress offline completeness correction — 2026-11-28

Scope: correction to judge B's public application counterexample on base cc389d42320ecf6bf11949203505cca06ceb08b0. This is a source/test checkpoint, not a publication or a real Firebase acceptance run.

The original judge probes are preserved as inert .txt files. baseline.txt and baseline-results.json record the unchanged public probe failing on the base. fixed-original.txt/results record that exact probe passing with the correction. The five final public application regressions use the application's actual modules and the repository's simulated Firebase boundary; they establish UI behavior, not a service or device result.

The application now marks warm session and chart memory incomplete when it observes offline connectivity. The status is refreshed synchronously from the application's connectivity listener and rechecked whenever completeness is displayed. Warm data, selected exercise and filters remain available. A reconnect alone does not restore a completeness claim: the existing online invalidation/refetch must replace the limited data. No extra server read is added to offline navigation.

Covered: immediate offline status, ES/EN navigation/language changes, cached chart access before an offline event, reconnect with a coherent simulated remote session/counter/receipt, and account isolation. The small app-core mock extension exposes the added integration export. release.json is regenerated without a version change.

Two expanded-test fixture mistakes and their failed logs/results are retained: the first placed every session on one day while expecting three daily chart points; the next inherited the previous case's metric selection. The final fixture uses distinct days and explicitly chooses its starting metric. Neither correction changed application code. See harness-correction.json.

run-gates.ps1, gate-state.json and their command logs record the full local validation. Upgrade smoke uses the pinned native Chrome executable with a new owned profile and a local fixture; it is not an installed-PWA or actual backend acceptance result. No goal is closed by this checkpoint.

Completed authoring gates: 83 suites / 1,262 tests passed; statements 82.42% (70% required). App, offline, lint, no-skips, pinned native Chromium upgrade and two-build release checks passed. The final source receives a new combined review and real acceptance after integration with the other corrections. canonicalization.json records every original/canonical byte hash; the two judge source copies, judge result and PNGs remain exact.

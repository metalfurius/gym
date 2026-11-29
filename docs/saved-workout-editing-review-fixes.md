# Saved-workout editing: preliminary review corrections

Status: local correction candidate; publication, final dependency rebase, final
CI and two independent approvals on the final exact SHA remain open. Both
preliminary reviews requested changes on
`1cac4a576393a329bb772367da5e2a530fcc53dd`. The earlier
[validation record](saved-workout-editing-validation.md) and its evidence remain
historical; this record covers the subsequent corrections.

## Corrected causes

| Cause | Correction | Regression evidence |
| --- | --- | --- |
| A changed bodyweight load left `totalWeight` stale; removing `pesoTotal` could reveal the stale fallback | Recompute the canonical derived total and existing `totalWeight`/`total_load`; remove all known derived totals when saved bodyweight is unverifiable; retain unrelated typed fields | Valid/invalid bodyweight tests exercise detail, Progress and suggestions, plus actual engine REST round trips |
| A pending note-only legacy exercise replaced canonical visual name/type with a raw alias array | Normalize the visual overlay through the existing session normalizer, retaining extra display fields and keeping the raw source separate | Actual detail, Progress and suggestion consumers keep a legacy strength exercise; encoded raw aliases, int64 and negative zero remain unchanged |
| Selecting branch A after opening B still copied prefilled B JSON | Regenerate Copy from the selected raw branch and current typing; clear stale copy results; confirm a dirty branch switch; explain that saving creates a new edit | ES/EN component tests and native keyboard B → A → Copy, unsaved copy, Keep, discard-and-switch back to B |
| Signed-load validation used fewer legacy load aliases than capture/display | Use the shared load resolver with identical nullish precedence and whitespace/case rules | All supported raw aliases accept negative and positive bodyweight corrections, while non-null canonical external/malformed modes cannot fall through to a bodyweight alias |

Copying unsaved input produces `{document, changes, sourceOperationId}`. A
pristine selection produces the encoded raw Document. Neither changes an
already persisted operation or claims to be a cloud backup.

## Verification scope

Commands use Node `v22.23.5` on Windows. Native Chromium uses a fresh, owned
temporary profile, loopback REST fixture and Firebase SDK mocks; it is not live
Firebase evidence. The Firestore emulator runs the actual rules engine on
loopback with synthetic data. No account, credential, deployed rules or live
backend was changed. The unpublished app version remains v2.8.5; asset metadata
is regenerated without a version bump.

| Check | Result | New local evidence |
| --- | --- | --- |
| Focused patch/editor/real legacy visual consumers | 3 suites / 65 tests passed before formatting | `tmp-edit-review-regressions.log` |
| Expanded native editor journey | Passed after final runtime formatting; legacy signed bodyweight aliases, note-only pending detail, three immutable offline edits/cold reload, selected-branch copy and dirty switch, existing conflict/deletion/ABA checks | `tmp-edit-review-native-final.log`; `tmp/browser-gates/saved-workout-2026-11-27T15-42-13-753Z-24652/` |
| Real native negative | Verifier passed; deliberately corrupted raw unknown field makes the child runner exit 1 and retain failed JSON/PNG/trace | `tmp-edit-review-native-negative.log`; `tmp/browser-gates/saved-workout-2026-11-27T15-42-25-783Z-3948/negative/` |
| Actual rules engine and strict reporter | 30 tests passed, zero failed/cancelled/skipped/TODO; includes the original atomic 400-set case plus two new legacy derived-alias REST cases | `tests/firestore/tmp-edit-review-rules.log` |
| Actual app integration | 8 suites / 9 tests passed | `tmp-edit-review-app.log` |
| App offline recovery/retry | 2 suites / 2 tests passed | `tmp-edit-review-offline.log` |
| Chromium PWA upgrade | Passed A → B with saved-session preservation and offline/reconnect assertions | `tmp-edit-review-upgrade.log`; `tmp/upgrade-smoke/2026-11-27T15-42-13-700Z-10996/` |
| Lint, no-skips and release integrity | Lint ratchet zero, no skipped tests, explicit changed `.mjs` lint, two-build check; v2.8.5 / 90 assets, no version bump | `tmp-edit-review-lint.log`, `tmp-edit-review-no-skips.log`, `tmp-edit-review-release-write.log`, `tmp-edit-review-release-check.log` |
| Complete coverage gate after the serializer test-contract correction | 83 suites / 1,194 tests passed; statements 83.75%, required >=70% | `tmp-edit-review-coverage-final.log` |
| Whitespace and final file manifest | `git diff --check` passed; changed-file SHA-256 values and evidence paths captured before parent commit | `tmp/objective06-review-fixes-handoff.json` |

The first added native harness run referenced a nonexistent history module and
failed with retained diagnostics. It was corrected to open the actual History
detail button; that failure is not counted as a successful gate. The final
journey retains its original assertions and adds the review regressions without
manual timing sleeps or a reduced transport path.

The first coverage run found that two existing partial serializer mocks omitted
the newly reused normalizer export. Both now expose the actual normalizer rather
than an identity stub; their 37 tests pass in
`tmp-edit-review-consumer-contracts.log`. Final coverage is rerun after that test
contract correction and passes as recorded above. The runtime sources were unchanged after the passing
native/engine runs above.

Real editor saves on the published service, objective 2/3 integration after the
parent rebase, target devices and two real clients remain outside this local
record. No iOS or final EDIT completion claim is made.

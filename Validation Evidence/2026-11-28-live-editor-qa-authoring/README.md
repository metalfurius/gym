# Reviewable editor QA authoring logs

This is an evidence-only supplement to `585552e5a32b6516adbf2afc7d05dadeaffd0c20`. The twelve source
fingerprints, original `evidence.json` and four native result/trace files from that commit are preserved.
No product code, service, credential, browser profile or dependency changed for this supplement. No test suite
or native probe was rerun. This record is not an acceptance review or live Firebase evidence.

[The manifest](log-manifest.json) maps every one of the eleven ignored raw `tmp*.log` references in the
original [evidence file](evidence.json) to a versioned [canonical text copy](logs/). It also includes the five
previously executed post-commit checks of exact clean SHA `585552e5a32b6516adbf2afc7d05dadeaffd0c20`.
Each entry records the raw path, SHA-256 and byte count, the canonical path, SHA-256 and byte count, and the
precise newline/BOM and terminal-padding conversion. All raw inputs remain untouched outside this evidence directory.

Canonicalization decodes valid UTF-8, removes a leading UTF-8 BOM if present, converts CRLF or lone CR to LF,
removes spaces/tabs at line ends, and reduces redundant empty lines at EOF to the existing final newline.
It preserves messages, table values, leading indentation, interior line breaks and ANSI sequences; it does not
redact content or append a missing final newline. The scoped
`.gitattributes` fixes evidence text to LF; a standalone PNG is binary (`-text`). The existing screenshots
remain embedded as base64 PNG in the native trace JSON; no PNG was extracted or added.

## Validation chronology

| Stage | Stored log | Observed result and scope |
| --- | --- | --- |
| WIP full coverage | [WIP coverage](logs/tmp-editor-final-full-coverage.txt) | 95 suites / 1423 tests, 84.28% statements, 112.867 s. This preceded the final snapshot-age guard/runtime metadata and final allocator-test LF normalization. It is not relabelled as a frozen-head run. |
| Final WIP guards | [Focused guards](logs/tmp-editor-handoff-focused.txt), [allocator LF check](logs/tmp-editor-allocator-canonical-focused.txt) | 5 suites / 86 tests, then 42 focused tests. These checked the final guards and portable allocator checksum before committing. The working tree was still WIP. |
| Exact clean source SHA | [Validation guard](logs/tmp-editor-postcommit-validate.txt) | The no-services `--validate-run` output names exact SHA `585552e5a32b6516adbf2afc7d05dadeaffd0c20`. |
| Post-commit full coverage | [Frozen-source coverage](logs/tmp-editor-postcommit-full-coverage.txt) | Previously executed after that commit: 95 suites / 1423 tests, 84.28% statements, 111.217 s. This is separate from the 112.867 s WIP run. |
| Post-commit shared guards | [Lint](logs/tmp-editor-postcommit-lint.txt), [no-skips](logs/tmp-editor-postcommit-no-skips.txt), [release](logs/tmp-editor-postcommit-release.txt) | Previously executed on that same clean SHA. Lint/no-skips and v2.8.6 / 93-asset two-build integrity passed; source version was not bumped. |
| Native component fixtures | [Positive](logs/tmp-editor-native-final-positive.txt), [negative](logs/tmp-editor-native-final-negative.txt) | Authoring probes of the real editor component/keyboard/clipboard with a local service read boundary. Positive passed; intentional corrupt Copy failed with recorded exit 1. They do not prove SDK/Firebase or two-host acceptance. |

The original `evidence.json.validationOrder` still explicitly distinguishes WIP coverage from later focused
guards. This supplement exposes those complete log contents and the already-existing post-commit logs; it
does not silently replace the original record or imply that these checks ran on this later evidence-only
commit. The manifest's `validatedSourceSha` always identifies `585552e` for the post-commit checks.

Real Windows A / Ubuntu B editor acceptance, the final integrated application/CI and two independent
exact-final-SHA judge approvals remain open. See the unchanged
[authoring ledger](../../docs/live-editor-qa-authoring-2026-11-28.md) and
[operator guide](../../docs/live-editor-qa.md).

# Portable backup renewal: original f9 findings

These are retained intermediate results, not approval of the current candidate.

- Original frozen f9c707: five gates passed, full coverage command failed (21 assertions expected4/received5; 1,489 passed/1,510 total). Later root gates were not run on that stopped attempt.
- Five-prefix proof/cancellation follow-up: 33 cases pass, with exact five-prefix/attempt/mutation assertions; no intent retention or unknown-attempt guarantee was relaxed.
- Two new read-retry regressions fail before the application-adapter correction and pass after it; combined focused follow-up41/3suites passes. The baseline used a name filter (six existing tests excluded by that filter, not static skipped tests or a gate waiver).
- Initial actual f9 SDK/auth/Firestore UI run: four downloaded files and unchanged raw domain readbacks pass; whole-section images have a known lower-summary crop. They remain original, not final visual proof.

The manifests hash original bytes. The raw data archive is binary in Git to preserve CRLF logs and exact original artifacts; scripts here have inert .txt suffixes. Current source and restore design: [integration](../../docs/portable-backup-integration.md), [format](../../docs/portable-backup-format.md). Renew final gates and actual UI evidence outside the frozen source, and obtain two independent GPT-6.1-Sol/xhigh approvals of the identical final head before merge.

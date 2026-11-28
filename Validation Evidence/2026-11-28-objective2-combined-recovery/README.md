# Combined session-retention and Hub verification

Application parent: 2f0e056a206462cee970120676a1a4b4ffd6618a. The only executable change in this checkpoint removes an extra manual connectivity refresh from the rejected-session integration test. Its bytes now exactly match the auth-only fixture preserved by the session author. No application source changes here.

The normal auth/replay observer now repopulates the invalidated durable Hub snapshot through the integrated Hub cache validation. The test verifies retained session1, intentpending1/no terminal cancellation, no pending cache barriers, cold offline count1, then receipt acceptance with revision2 exactly once. Eight additional public Hub tests passed in the same command:2suites/9tests,5.554seconds. This is actual app code using simulated Firebase, not real Firebase or a final integrated-head acceptance run.

results.json/focused.txt and evidence.json preserve outcomes, raw/canonical hashes and exact test-source hash. Full final gates, both renewed same-SHA reviews and actual60 remain required.

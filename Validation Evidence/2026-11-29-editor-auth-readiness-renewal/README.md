# Editor initial-auth readiness renewal

**Objective 6 is still unaccepted and unpublished.** H3 source 682ac74ad486315b6946b976a0e6b4aa01fb26ff / tree5488990fb398f1ffd289aadd1e2b30e25762f587 completed all19root groups,1683tests/116suites/85.37%,16requiredCI and CodeQL2271999754 with0results. Both independent code audits were ready, never formal acceptance. Its new real run UUID34f5d262-7337-4931-a606-49d43ad85e54 then failed **0/27 in both roles**. No normal capture or edit ran.

[109 original byte records](originals.zip) are indexed by [manifest](originals-manifest.json) and [archive identity](archive-identity.json). ZIP242288bytes, SHA-256 b300d0e52f4273d1147e058046bcb0cf10323b9719fd468212a9e2cacb36cd06; all2229964uncompressed bytes were independently verified against the manifest. Run python verify-originals.py.txt to verify without extracting. Archived scripts use inert text extensions.

## Observed failure and limits

Workflow46279242077, Ubuntu job141397419274, failed with QA_TIMEOUT:verified-authenticated-owner. Windows failed with the propagated QA_PEER_FAILED:fixtures-before-browser-auth. That owner predicate combines correct UID and visible dashboard: it cannot by itself distinguish sign-in failure from incomplete application initialization. Retained traces contain method names, not DOM/auth errors, request URLs/statuses or console payloads. B recorded98requests/98responses, no loadingFailed or Runtime.exceptionThrown and one frame navigation. This does not establish successful auth or a unique root cause.

The actual Ubuntu artifact15316484849 is6527bytes, SHA-2561133b4cb3bef9a70cc3f45952d36030204313350130a533931de20bf8cf93ffe, verified before strict four-entry extraction. Both original results, all prerequisites and two independent REQUEST_CHANGES diagnoses remain unchanged in the archive.

Both routine-stored authorities now have valid createdAt Timestamp fields and both verify against exact requested typed data. All four unchanged seed-session authorities also verify. The previous missing-createdAt problem was corrected; this second failure did not test routine selection, capture or editing.

## Independent reproduction and cleanup

Each judge independently reproduced a preparation race using the real auth.js and QaBrowser.login with explicitly synthetic DOM/SDK: the HTML auth view begins visible, but the initial onAuthStateChanged(null) callback resets the form. If it arrives between field filling and the click, a credential can be erased and no sign-in call occurs. Draining that callback before filling passes. A separate control shows that correct UID plus rejected app initialization also yields the same false combined predicate. These demonstrate mechanisms, **not the exclusive cause of this live failure**. Exact probes, results and original diagnoses are retained separately for both judges.

Normal failed-run cleanup conservatively retained four own-UUID seed sessions and two referenced routines. Separately executed postfailure cleanup required full current==retained==creation authority before each public deletion; only then were unreferenced routines removed with exact typed authority and updateTime CAS. It passed, cleanupErrors empty, sessions/routines absent, counter **78→79→80→81→82**, never reset. Creation receipts remained unchanged; deletion receipts remain. This cleanup used a fresh owned profile and a read-only initial SDK auth readiness barrier before filling the login. It is not an actual27 pass. A separate read-only preflight wrapper initially compared BigInt74n to Number74; that retained assertion failure was fixed in the wrapper without changing H3 or writing domain/control data.

## Scoped successor

Only EditorBrowser adds an initial real SDK readiness barrier before delegating the existing public login. It imports the actual app/auth modules and awaits the documented [Auth.authStateReady](https://firebase.google.com/docs/reference/js/auth.auth#authauthstateready) promise. The accepted shared sync helper and all93cached runtime/release assets remain unchanged. No direct sign-in/private mutation, SDK substitution, request interception, deadline increase, backend reset or automatic hidden retry is added.

On login failure, a best-effort allowlisted record distinguishes initial readiness from public login and classifies SDK/app owner as none/primary/other/unexpected, plus project-match, view/error/field presence, button/online booleans and fixed document-ready-state values. It never persists field values, account IDs, error text, console, URLs, headers or exception payloads. Diagnostic failure retains the original error.

The first four new regressions fail against unchanged H3. After implementation all four pass; two additional cases verify readiness rejection and strict result allowlisting. Current focused result: **25PASS/four suites**, zero-warning lint and npmci pass. These VM/SyntheticModule/DOM results are explicitly synthetic, not live acceptance. The first23PASS result and original4FAIL are retained.

Renew the shared six core checks, affected helper/native positive and genuine negative controls, release integrity, exact requiredCI/CodeQL and both independent code audits. Unchanged runtime, rules and untouched browser/harness checks may be inherited only with explicit Git-object equality and original head attribution. A fresh UUID/calendar and new real27/27 in both roles with clean teardown, followed by both formal approvals on the identical final SHA, remain mandatory. Physical iOS remains a separate open objective.

# v2.8.7 publication and retained installed-client acceptance

Recorded November 29, 2026 (Europe/Paris); the observed journey timestamps are November 28 UTC.
This record updates current status. Earlier failed attempts remain failed and retained.

## Reviewed source and publication

Objective 3's reviewed head was `1fb4f899158040d4426321be655eedf8b54340ad`, based on published
`affa033a845b38fffd2c153e2203dc0c06124bea`. Two independent **GPT-6.1-Sol xhigh** final reviews approved
that identical head before the normal protected squash merge in [PR #111](https://github.com/metalfurius/gym/pull/111).
Published main `407beb6c6a443ac94db8f2fd0572576d5db4560b` has the identical tree
`b08942db992eabd10900f745ddbfafb38e95f6ef`; no admin merge or gate bypass was used.
The archived certificate, both reports and completed tree verification are in the [evidence ledger](../Validation%20Evidence/2026-11-29-published-v7-installed/).

Reviewed-head validation passed **1,421 tests / 96 suites / 83.40% statements**, all 13 local gate groups
and all 16 required hosted checks. Both native Hub and 26-phase outbox controls passed; their deliberate
negative controls failed as expected. Normal/delayed Chromium upgrade and two-build release checks passed.
The first hosted Windows/Firefox upgrade failed before its owned browser context started; the original log
and artifact are retained. The requested failed-job retry actually reran all eight browser matrix jobs;
all eight passed on the unchanged head. CodeQL analyzed the matching merged tree; new alerts 53/54 have
fixed PR instances without dismissal. Earlier 0900/ec0 rejections and verification-oracle corrections remain
in their original ledgers and this archive.

Daily Hub now persists per-owner snapshots, reuses fresh empty/nonempty results and deduplicates reads,
with durable shared generation/invalidation fences and honest partial/offline completeness. The five-fixture
comparison uses immutable published AFFA as baseline: repeated weekly-query cycles fall **5 to 2**; fresh-cache
navigation adds **zero session queries/documents**. Exact-1,500 document reads fall **7,500 to 3,000** and
1,501-document reads **7,505 to 3,002** in that defined matrix. Protocol/preference/telemetry costs are recorded
separately. These measurements do not establish a billing reduction. Accepted objective-2 sync/NoCommit,
account, original payload/date, routine selection and unknown-attempt fences remain prerequisites.

## Actual delivery

[Pages run 46197569492](https://github.com/metalfurius/gym/actions/runs/46197569492) deployed the exact merged SHA.
Deployment **8136669126**, status **23399433941**, succeeded at **22:38:11Z**.
[Cache delivery run 46197611742](https://github.com/metalfurius/gym/actions/runs/46197611742) verified the owner/account
token and effective Gym rule order, performed **four purge batches / 79 URLs**, then passed **two complete
79-response canonical sweeps** of v2.8.7, without query/fragment substitutes. All 76 declared asset hashes
and matching shell/manifest/worker revisions were checked. The observed sweep interval was **5,766 ms**
(required 5,000). All eight deployment checkpoints identified the same successful deployment.

[Artifact 15284406782](https://github.com/metalfurius/gym/actions/runs/46197611742/artifacts/15284406782) ZIP SHA256:
`75601db3295a13284d578b8eab7df05e45752e6199981ee92362ea45ce86d023` (verified before extraction).
Raw production JSON SHA256: `3bc06d84447f6f55bc547bc14bdbe05f675d727dc746e1cfc4ff45ad7addada1`.
All nine main workflows passed. Raw per-URL metadata and root's Git-byte verification are archived.

## Real retained installed PWA: v6 to v7

Windows, host Chrome **158.0.8127.37**, OS-registered standalone PWA. A distinct public-v6 installation and
capture were prepared while v6 was genuinely published, before v7's merge/deployment. This same profile,
installation and original capture were retained throughout; no storage clear, reseed, reinstall, unregister,
fresh-profile substitution or emergency-page update was used. The pre-update DNS-denied cold offline run
passed before publication. The OS shortcut points to that original profile/app ID.

Original capture `session-b00957b9-3670-498e-acde-22621ff5e30f`, timestamp **1795902306849**:
bodyweight **76.2**, sets **64.5×8, 61.3×9, 58.8×10**, pulley/external variants, goals, rest values and the
UUID-labelled notes. The persisted baseline already rounded entered 61.25/58.75 to 61.3/58.8 through existing
one-decimal validation; the update did not alter them. The reused synthetic routine's old v5-v6 label does
not make this the earlier failed v5 capture.

| Observation | Actual result |
| --- | --- |
| First update attempt | Failed: the initial helper did not answer the public button's native confirm. Preserved. |
| Update attempts 2–4 | Failed after the original 90-second limit: native update/register promises pending, still v6. Original capture preserved. Removing auto-attach, debugger pause, network emulation and the ServiceWorker CDP domain did not resolve it. |
| Read-only window diagnostic | Offscreen normal window, logical visibility hidden; delegated startup update and nonce register both pending. |
| Scheduling control | Same retained app/profile; four documented Chrome automation scheduling flags made logical visibility visible. Normal public startup automatically advanced v6 → v7 in the recorded checkpoints, with the exact original draft in all eight. No manual registration, update dispatch, reload or button action in this run. |
| Resulting v7 verification | Standalone, active reviewed v7 controller, only cache v7; all original rendered fields and full draft/capture ID/timestamp exact. Authoritative server still had zero sessions / revision 0. |
| Cold restart after update | Same installed profile; all network DNS denied plus page offline, **without the scheduling flags**. Cached owner/routine initialized; Resume displayed every original field. Zero successful noncached HTTP responses. |
| Public offline save | Exactly one Save click, original capture ID and complete payload persisted to the durable outbox; real submission date 2026-11-28T23:14:41.431Z. No network success or manual dispatcher. |
| Reconnect | Close offline process, reopen same app normally online. Normal auth/startup replay produced durable accepted ACK, exactly one server session with the complete original payload/date, revision **0 → 1**, immutable create receipt changed=true/revision=1. |
| Another cold online reopen | No Save or manual replay invocation; accepted ACK and exact server payload/session remained, revision still **1**, no duplicate. |

The four scheduling flags were `--disable-features=CalculateNativeWinOcclusion`,
`--disable-backgrounding-occluded-windows`, `--disable-renderer-backgrounding`, and
`--disable-background-timer-throttling`. They changed only the owned automation launch; product source,
time limits, security protections and stored data were unchanged. This grouped control does **not** isolate
one flag or prove the exclusive cause of earlier hangs; relaunch/time also differed. The observed actual
transition and later offline/save/reconnect data are the acceptance evidence.
[Official automation flag descriptions](https://github.com/GoogleChrome/chrome-launcher/blob/main/docs/chrome-flags-for-tools.md#task-throttling).

The original older **installed-v5 → v6 attempt remains failed**, with its profile and evidence retained.
This separate genuine prior-release v6 → v7 journey does not retroactively repair or prove that lost capture.
The backup slot's normal matching-owner removal during auth is distinguished from the owner/legacy capture
slots; preservation assertions use the immutable original owner draft and rendered fields.

## Owned fixture cleanup

After both independent phase-1 evidence reviews completed, the public History delete action removed only
the newly saved synthetic session at **23:23:10Z**. Authoritative readback found zero sessions and revision
**2**, the original create receipt unchanged, and an immutable delete receipt changed=true/revision=2.
No counter reset, receipt deletion, direct backend write, original routine deletion or profile reset occurred.
The owned Chrome process exited0 with no cleanup errors. The profile remains retained.

## Scope and remaining work

P0 delivery and the real prior-release installed-client criteria now have observed passing evidence;
closure of this documentation still requires the two independent reviews of its final SHA before merge.
Objective 2 remains accepted/published in v6; objective 3 is accepted/published in v7. The real installed
journey uses the actual published tree and a synthetic account. Application regression gates remain the
reviewed source's gates, rather than being relabelled as tests of this documentation-only commit.

**Actual Safari / iOS Home Screen PWA evidence remains open** under objective 4. Windows Chromium does not
satisfy it. Objectives 5 (portable backup), 6 (saved-workout editing) and 7 (module boundaries) remain local,
unpublished and require renewed integration, actual acceptance where specified and two same-head approvals.
The separately reviewed editor backend deployment is not editor frontend acceptance. No restore feature,
iOS result, forced real lost-ACK result, billing saving or completion of the whole roadmap is claimed.

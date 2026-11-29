# Actual backup UI and download evidence, November 27

**Passed historical desktop scope; objective 5 remains open.** Actual source
`548e75c6df016d83875ec88de436739e9e13f71d`, provisional v2.8.6 with 84 assets. The real Firebase SDK,
authentication and Firestore were used from an isolated owned Chrome context; this is not emulator evidence.
The seven backup UI/application/state/repository/service/codec/translation modules are byte-identical at the
later `1718ff8fa433e91d5dfd4c79da6cc3896191c37f` checkpoint. [Exact comparison](source-comparison.json).
That comparison does not declare the whole application or its later dependency integration identical.

## Observed behavior

- ES and EN keyboard preparation/download produced actual JSON files. Independent raw server readback matched
  every stored preference field and server document create/update time. The designated primary account had
  zero sessions, zero routines and one preference document; counts and owner scope matched.
- With CDP network offline, the cloud option was disabled. The downloaded local-only file identified itself
  as incomplete and retained the locally available owner/preference data with the expected raw values.
- Escape cancelled an actual cloud preparation, reset busy/download state and returned focus. Logout cleared
  the prepared file and summary and disabled preparation. Switching to the other designated test account
  produced a complete empty export with missing preferences and no primary-account data.
- The primary account's raw sessions, routines and preference document were unchanged after the UI sequence;
  its queue was verified empty. First UI authentication on the other account activated its canonical protocol
  policy and zero session counter; those bootstrap writes are distinct from the read-only exporter.
- The owned browser context was disposed, the loopback helper stopped and in-memory credentials cleared.
  [Final result](result.json) is authoritative. `work-in-progress.json` is an earlier retained intermediate
  snapshot, not a statement that a helper or test remains running.

The first ES download using a forward-slash Windows CDP path was cancelled. That event remains in the result.
The native Windows path with `allowAndName` then completed; four successful downloaded files were independently
parsed: [cloud ES](cloud-es.json), [cloud EN](cloud-en.json), [local-only EN](local-only-en.json) and
[other empty EN](other-empty-en.json). The screenshots are cropped to the backup section, without account email.

## Integrity and acceptance limits

[Raw/canonical manifest](raw-canonical-manifest.json) verifies the original fourteen byte hashes. Repository
JSON uses LF and PNG bytes are unchanged. Root rechecked all hashes and scanned JSON for JWTs, API keys and
non-redacted credential fields; none were found. Only fixed synthetic test-account domain data is included.

This UI run covers empty-cloud/preferences, actual downloads, ownership, cancellation and honest offline
presentation. It does not itself demonstrate a populated multi-page UI export. The separate
[actual transport proof](../2026-11-27-objective5-live/README.md) covers populated pagination, typed values,
equal dates, concurrent changes and cleanup; native large-data UI fixtures remain a separate kind of evidence.
No physical iOS, OS-installed PWA upgrade, restore-history implementation, final-source acceptance or publication
is claimed. Rebase onto the accepted dependencies, refresh final checks/live scope and obtain both independent
Sol 6.1 xhigh approvals of the identical final implementation SHA before completing this objective.

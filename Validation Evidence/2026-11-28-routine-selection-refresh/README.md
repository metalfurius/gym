# Preserve a newer routine selection during refresh

Parent source dbdb4e6b6c339603b71cce624698751061ea411b was rejected after [actual real60](../2026-11-28-real60-failed-dbdb/). A delayed cache/server routine read rebuilt the selector, erased a newer choice and disabled Start. Both judges independently reproduced this race; its unique causality in the recorded timeout is not proven.

Only js/app.js changes runtime behavior. Both guarded result paths preserve the current choice at application time if the ID still exists. Removed routines and intentional empty choices stay disabled. Auth initialization still clears selection and old-owner result guards are unchanged. No retry, timeout, test criterion, write policy, backend, dependency or asset-count change. Generated release metadata refreshes the app hash within unpublished v2.8.6/75assets.

Root independently authored six public-app regressions: cache/server preserve latest choice and allow capture; each removes an unavailable choice; empty stays empty; pending A cannot replace B even with matching IDs. Identical test source produced baseline2FAIL/4PASS and corrected6PASS. Focused app/auth/language/capture/sync checks pass6suites/39tests in21.116s. Lint exits0. These are synthetic SDK/local checks, not full frozen-head gates or successful real60. Original failed logs/JSON remain retained.

The source manifest uses Git buffers and verifies every existing protected source against the parent. New frozen-head gates, both renewed same-SHA reviews and complete paired real60 remain mandatory; no objective is closed.

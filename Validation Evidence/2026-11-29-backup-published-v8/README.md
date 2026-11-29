# Accepted backup and actual v8 publication originals

This documentation-only ledger preserves **146 original files / 51,313,880 uncompressed bytes** in [originals.zip](originals.zip), SHA-256 `2043ff3211432501cc7b9d47464c79be59fac80425315acb6ac9779636a6d4fd`. [originals-manifest.json](originals-manifest.json) lists every entry's exact original bytes and SHA-256.

The archive contains the frozen 8da0f44 source packet and all 135 artifacts (root gates, complete JUnit, actual-service UI/downloads, read comparisons and hosted checks), two final independent GPT-6.1-Sol/xhigh verdicts, their certificate and merge proof, plus immutable actual-production ZIP/JSON and all nine terminal main workflow results. It contains no credentials. Dated earlier failure ledgers remain unchanged.

The packet was created before formal verdicts and retains its original pending status. Final verdicts and certificate record both approvals of exact 8da0f44; merged main88894e6 has the identical tree. The source code is committed in PR #113, not duplicated here.

Verify without extracting files: copy [verify-originals.py.txt](verify-originals.py.txt) to a temporary .py path and run it with this directory as its argument. It validates the outer ZIP digest, exact entry set, byte counts and SHA-256 of every original, and the nested immutable production ZIP digest. The archive uses relative inert data paths only.

[Acceptance, criterion scopes, source and production links](../../docs/backup-publication-2026-11-29.md).

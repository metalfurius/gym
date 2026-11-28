# Published v7 and retained installed-client evidence

Current explanatory record: [publication and acceptance](../../docs/publication-v7-installed-2026-11-29.md).

- `pwa-originals-manifest.json`: all 59 original PWA QA artifacts, including setup/failed update attempts, scripts, diagnostics, successful transition, cold offline, save and two online reopens.
- `publication-originals-manifest.json`: 114 original final-source/CI/review/merge/actual-production artifacts; 104 final source gate artifacts retain their original hashes.
- `raw/` is marked `binary` (-text/-diff/-merge) in .gitattributes to preserve original artifact bytes and avoid line-oriented treatment of CRLF logs. Files remain directly readable and hash-verified. Historical JavaScript scripts have a .txt suffix so they are inert evidence, not application modules or new lint input. Original filenames/absolute provenance are retained in the manifests.
- `verify-evidence.mjs.txt` is a read-only reproduction of root's integrity and data-journey oracle. Execute its text as an ES module with its base URL set to this directory; it does not open a browser, change storage or access the backend.

The exact original owner capture/timestamp, all typed/rendered values, standalone old/new controllers/caches, strict DNS-offline behavior, single public Save, durable journal, natural replay ACK and authoritative server payload/counters/receipt are retained. No credential values, tokens or auth stores are included. All data belongs to synthetic QA fixtures. Screenshots crop out the account header.

The old v5 → v6 failure remains failed in [its previous ledger](../2026-11-28-installed-pwa-open/). Update attempts1–4 in this ledger remain failed. The later flags control observed a real transition of the same installed v6 profile and original capture; it does not prove exclusive causality or a specific flag. Physical iOS acceptance remains open.

Two final independent reviews of this documentation/evidence commit are required before merge. No new product implementation or release metadata is included.

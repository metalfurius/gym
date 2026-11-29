# Editor validation renewal

Frozen b7fbe7b root checks completed **all 19 gate groups with terminal exit 0**, including genuine expected-exit-1 controls, 1,668 tests /114 suites /85.37% statements, normal/delayed upgrade and 93-asset release. This does **not** approve or publish b7; actual27 remains unexecuted.

Root independently observed new medium CodeQL alerts56–61 in generated expressions of the paired editor helper. Raw analysis2269987110 and exact-tree merge a939e1a, all six alerts and SARIF are retained. These expressions use direct CDP rather than HTML insertion; an exploitable injection was not established. The successor consistently encodes JSON values as JavaScript literals with HTML delimiter and Unicode-line-separator escaping. No alert is dismissed and hosted reanalysis is still required.

Nine new independent Node VM/JSON roundtrip cases cover statement/script terminators, quotes/backslashes/templates, control/Unicode characters, nested values and unsupported input. Initial encoder authoring accidentally interpreted its escape mapping into literal characters: three tests failed, ten passed across encoder+driver suites. Correcting the source escape strings makes all thirteen pass. Both original logs remain retained. This was a real provisional helper defect found by the new tests, not an oracle change.

Independent judge B also reported two broken historical-ledger links and ambiguous old pending-rebase/version descriptions. The successor labels those records historical, retains the two exact original ledger READMEs as inert text with source SHA/path/hash metadata and links current integration. No old ledger contents or failures are rewritten. The old local commit is not available through the GitHub API, so no unresolvable remote permalink is introduced; its referenced old logs remain outside the current tree. Both phase1 audits and renewed exact-head checks remain mandatory.

[Original byte manifest](originals-manifest.json). Product cached runtime and release93 asset bytes are unchanged by this validation-only correction.

All 16 required hosted b7 checks also completed SUCCESS. This does not waive its six medium CodeQL alerts or missing actual27. The updated native driver positive passed; genuine corrupt-copy negative exited1 for the expected raw mismatch, cleanupErrors empty. The five-fixture/40-phase baseline-v8 comparison preserves all label/phase counters exactly (weekly cycles2→2, fresh navigation adds no session reads). Updated tooling leaves all93 cached assets unchanged.

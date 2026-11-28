import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';

const base = 'cc389d42320ecf6bf11949203505cca06ceb08b0';
const directory = 'Validation Evidence/2026-11-28-rejected-session-barriers';
const root = execFileSync('git', ['rev-parse', '--show-toplevel'], { encoding: 'utf8' }).trim();
const git = (...args) => execFileSync('git', args, { cwd: root, maxBuffer: 64 * 1024 * 1024 });
const index = file => git('show', `:${file}`);
const sha = buffer => crypto.createHash('sha256').update(buffer).digest('hex');
const json = value => Buffer.from(`${JSON.stringify(value, null, 2)}\n`);
const files = git('ls-files', '-z').toString('utf8').split('\0').filter(Boolean);
const baselineFiles = new Set(git('ls-tree', '-r', '--name-only', '-z', base).toString('utf8').split('\0').filter(Boolean));
const release = JSON.parse(index('release.json'));
assert.equal(release.version, '2.8.6');
assert.equal(Object.keys(release.assets).length, 75);
const runtimeDelta = ['js/modules/session-manager.js', 'js/modules/history-manager.js', 'js/utils/local-first-cache.js', 'js/utils/owned-transaction.js', 'js/utils/session-store.js', 'js/utils/offline-manager.js'];
const nativePaths = [
    'outbox-positive-final/result.json', 'outbox-negative-final/result.json',
    'native-rejected/result.json', 'native-unknown/result.json', 'native-split/result.json', 'native-read-denied/result.json', 'negative-rejected/result.json',
];
const nativeInputs = nativePaths.map(file => ({ file: `${directory}/${file}`, value: JSON.parse(index(`${directory}/${file}`)) }));
const sources = [...new Set([
    ...Object.keys(release.assets), ...nativeInputs.flatMap(({ value }) => Object.keys(value.sourceHashesLf)),
    '.gitattributes', 'sw.js', 'release.json', 'package.json', 'package-lock.json', 'jest.config.js', 'eslint.config.mjs',
    'firestore.rules', 'tests/unit/rejected-session-proofs.test.js', 'docs/session-rejection-proof.md', 'tests/integration/rejected-session-barriers.test.js', 'tests/unit/denied-transaction-retry.test.js', 'tests/unit/session-manager.test.js', 'tests/mocks/firebase-firestore.js',
    'scripts/browser-outbox-smoke.mjs', 'scripts/verify-outbox-smoke-negative.mjs',
    'scripts/browser-upgrade-smoke.mjs', 'scripts/browser-smoke-driver.mjs', 'scripts/browser-cdp-target.mjs',
].filter(file => files.includes(file)))].sort();
const sourceRows = sources.map(file => {
    const bytes = index(file);
    const baseline = baselineFiles.has(file) ? git('show', `${base}:${file}`) : null;
    if (!/\.(png|ico)$/.test(file)) assert.equal(bytes.includes(Buffer.from('\r\n')), false, `Noncanonical CRLF in index: ${file}`);
    return { path: file, sizeBytes: bytes.length, sha256: sha(bytes),
        utf8Bom: bytes.subarray(0, 3).equals(Buffer.from([0xef, 0xbb, 0xbf])),
        baseSha256: baseline ? sha(baseline) : null, changedFromBase: !baseline || !baseline.equals(bytes) };
});
const byPath = new Map(sourceRows.map(row => [row.path, row]));
const changedRuntime = sourceRows.filter(row => row.path.startsWith('js/') && row.changedFromBase).map(row => row.path).sort();
assert.deepEqual(changedRuntime, [...runtimeDelta].sort());
const changed = git('diff', '--cached', '--name-only', base).toString('utf8').trim().split('\n').filter(Boolean);
const allowed = new Set([...runtimeDelta, '.gitattributes', 'release.json', 'tests/unit/rejected-session-proofs.test.js', 'docs/session-rejection-proof.md', 'tests/integration/rejected-session-barriers.test.js', 'tests/unit/denied-transaction-retry.test.js', 'tests/unit/session-manager.test.js', 'tests/mocks/firebase-firestore.js']);
assert.deepEqual(changed.filter(file => !allowed.has(file) && !file.startsWith(`${directory}/`)), [], 'Unexpected source or historical evidence delta');
for (const [file, hash] of Object.entries(release.assets)) assert.equal(byPath.get(file).sha256, hash, `Release asset mismatch: ${file}`);
for (const { file, value } of nativeInputs) {
    for (const [source, hash] of Object.entries(value.sourceHashesLf)) assert.equal(byPath.get(source).sha256, hash, `Native source mismatch: ${file} / ${source}`);
    if (value.runnerSha256Lf) assert.equal(value.runnerSha256Lf, sha(index(`${directory}/native-rejection.mjs`)), `Native runner mismatch: ${file}`);
}
const baseline = JSON.parse(index(`${directory}/baseline-rejected/result.json`));
assert.equal(baseline.status, 'failed'); assert.equal(baseline.afterSave.pending.length, 8);
assert.equal(baseline.cold.count, '0'); assert.equal(baseline.cold.cache, null); assert.equal(baseline.cold.pendingCount, 0);
assert.equal(baseline.runnerSha256Lf, sha(index(`${directory}/native-before-format.mjs.txt`)));
for (const [file, hash] of Object.entries(baseline.sourceHashesLf)) assert.equal(byPath.get(file).baseSha256, hash, `Baseline source mismatch: ${file}`);
for (const row of JSON.parse(index(`${directory}/original-input-provenance.json`)).files) {
    assert.equal(index(row.path).length, row.sizeBytes); assert.equal(sha(index(row.path)), row.sha256);
}
const nativeSources = new Set(nativeInputs.flatMap(({ value }) => Object.keys(value.sourceHashesLf)));
const fixtureDelta = ['tests/mocks/firebase-firestore.js'];
const changedNativeFixtures = sourceRows.filter(row => nativeSources.has(row.path) && !row.path.startsWith('js/') && row.changedFromBase).map(row => row.path).sort();
assert.deepEqual(changedNativeFixtures, fixtureDelta);
const protectedSources = [...nativeSources].filter(file => !runtimeDelta.includes(file) && !fixtureDelta.includes(file)).sort();
for (const file of protectedSources) assert.equal(byPath.get(file).changedFromBase, false, `Protected source changed: ${file}`);
const excluded = new Set(['source-manifest.json', 'artifact-manifest.json', 'verification-summary.json'].map(file => `${directory}/${file}`));
const artifactRows = files.filter(file => file.startsWith(`${directory}/`) && !excluded.has(file)).sort().map(file => {
    const bytes = index(file);
    if (!file.endsWith('.png') && !file.includes('/original-inputs/')) assert.equal(bytes.includes(Buffer.from('\r\n')), false, `Noncanonical evidence text: ${file}`);
    return { path: file, sizeBytes: bytes.length, sha256: sha(bytes) };
});
const outputs = {
    'source-manifest.json': { base, provenance: 'Git index buffers; LF text, UTF-8 BOM preserved; binary assets unchanged',
        releaseVersion: release.version, releaseAssets: Object.keys(release.assets).length,
        changedRuntime, changedNativeFixtures, protectedSources, sources: sourceRows },
    'artifact-manifest.json': { base, provenance: 'Only tracked Git index artifacts in this evidence directory',
        excludes: [...excluded].sort(), artifacts: artifactRows },
    'verification-summary.json': { status: 'passed', base, sources: sourceRows.length, artifacts: artifactRows.length,
        releaseAssets: 75, nativeSourceProofs: nativeInputs.map(({ file }) => file),
        baselineProof: { runId: baseline.runId, status: baseline.status, pendingRows: 8, coldCount: 0, terminalQueue: 0, sourceRef: base },
        changedRuntime, changedNativeFixtures, protectedSources, sourceMismatches: [], artifactMismatches: [], historicalEvidenceChanges: [],
        scope: 'Local integrity proof only; invocation-bound no-commit rejection and exact-receipt recovery; no candidate live acceptance' },
};
for (const [file, value] of Object.entries(outputs)) {
    const target = `${directory}/${file}`;
    if (process.argv.includes('--write')) fs.writeFileSync(path.join(root, target), json(value));
    else assert.equal(index(target).equals(json(value)), true, `Generated manifest differs from staged bytes: ${target}`);
}
console.log(JSON.stringify({ status: 'passed', action: process.argv.includes('--write') ? 'wrote manifests; stage them and run again' : 'verified staged manifests',
    sources: sourceRows.length, artifacts: artifactRows.length, releaseAssets: 75, protectedSources: protectedSources.length,
    changedRuntime, liveAcceptance: 'pending root exact-head validation' }));

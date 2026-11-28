import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs/promises';

const dir = 'Validation Evidence/2026-11-28-session-cancel-race';
const base = 'c872d978bd1504869ee1802b82b242af5f4cb9d2';
const git = (...args) => execFileSync('git', args, { maxBuffer: 32 * 1024 * 1024 });
const files = git('ls-files', '-z').toString().split('\0').filter(Boolean);
const bytes = file => git('show', `:${file}`);
const sha256 = data => crypto.createHash('sha256').update(data).digest('hex');
const row = file => { const data = bytes(file); return { path: file, bytes: data.length, sha256: sha256(data) }; };
const release = JSON.parse(bytes('release.json').toString('utf8'));
const extras = ['sw.js', 'release.json', 'package.json', 'package-lock.json', 'jest.config.js', 'docs/session-rejection-proof.md',
    'tests/unit/session-cancel-race.test.js', 'tests/unit/rejected-session-proofs.test.js', 'tests/unit/denied-transaction-retry.test.js',
    'tests/unit/session-manager.test.js', 'tests/unit/offline-manager.test.js', 'tests/unit/local-first-cache.test.js',
    'tests/integration/rejected-session-barriers.test.js', 'tests/mocks/firebase-firestore.js', 'tests/mocks/firebase-state.js',
    'tests/browser/outbox-app-bootstrap.js', 'tests/browser/outbox-app-environment.js', 'tests/utils/sync-protocol-fixture.js',
    'scripts/browser-outbox-smoke.mjs', 'scripts/verify-outbox-smoke-negative.mjs', 'scripts/browser-upgrade-smoke.mjs',
    'scripts/browser-smoke-driver.mjs', 'scripts/browser-cdp-target.mjs', 'scripts/owned-browser-process.mjs', 'firestore.rules'];
const sourceFiles = [...new Set([...Object.keys(release.assets), ...extras])].sort();
assert(sourceFiles.every(file => files.includes(file)));
const changedRuntime = ['js/modules/history-manager.js', 'js/modules/session-manager.js', 'js/utils/local-first-cache.js',
    'js/utils/offline-manager.js', 'js/utils/owned-transaction.js', 'js/utils/session-store.js'];
const actualRuntime = git('diff', '--cached', '--name-only', base, '--', 'js').toString().trim().split('\n').filter(Boolean).sort();
assert.deepEqual(actualRuntime, [...changedRuntime].sort());
const protectedFiles = ['js/app.js', 'js/progress.js', 'js/utils/account-scope.js', 'js/utils/cache-mutation-lock.js',
    'js/utils/durable-outbox.js', 'js/utils/outbox-order.js', 'js/utils/outbox-journal-storage.js', 'js/utils/session-mutations.js',
    'js/utils/sync-protocol.js', 'tests/mocks/firebase-firestore.js', 'tests/browser/outbox-app-bootstrap.js', 'tests/browser/outbox-app-environment.js',
    'scripts/browser-outbox-smoke.mjs', 'scripts/verify-outbox-smoke-negative.mjs', 'scripts/browser-upgrade-smoke.mjs', 'firestore.rules'];
for (const file of protectedFiles) assert(bytes(file).equals(git('show', `${base}:${file}`)), `${file} changed unexpectedly`);
const sources = { base, mode: 'Exact Git index bytes; LF canonicalization by Git attributes; BOM retained, binary bytes unchanged',
    changedRuntime, protectedUnchanged: protectedFiles, files: sourceFiles.map(row) };
const excluded = new Set(['source-manifest.json', 'artifact-manifest.json', 'verification.json'].map(file => `${dir}/${file}`));
const artifacts = { base, mode: sources.mode, excludedSelfReferentialFiles: [...excluded],
    files: files.filter(file => file.startsWith(`${dir}/`) && !excluded.has(file)).sort().map(row) };
for (const [file, data] of [['source-manifest.json', sources], ['artifact-manifest.json', artifacts]]) await fs.writeFile(`${dir}/${file}`, `${JSON.stringify(data, null, 2)}\n`);
const releaseMismatches = Object.entries(release.assets).filter(([file, expected]) => sha256(bytes(file)) !== expected);
assert.deepEqual(releaseMismatches, []);
const candidate = JSON.parse(bytes(`${dir}/native-candidate/result.json`).toString());
const nativeMismatches = Object.entries(candidate.sourceHashesLf).filter(([file, expected]) => sha256(bytes(file)) !== expected);
assert.deepEqual(nativeMismatches, []);
const original = JSON.parse(bytes(`${dir}/original-inputs/provenance.json`).toString());
for (const input of original.inputs) assert.equal(sha256(bytes(input.copy)), input.sha256);
const proof = { status: 'passed', base, sourceFiles: sources.files.length, artifactFiles: artifacts.files.length, runtimeFilesChanged: changedRuntime.length,
    protectedUnchanged: protectedFiles.length, releaseVersion: release.version, cachedAssets: Object.keys(release.assets).length,
    releaseMismatches: 0, nativeSourceMismatches: 0, exactOriginalInputs: original.inputs.length, scope: 'Staged Git bytes only; no source/head self-reference' };
await fs.writeFile(`${dir}/verification.json`, `${JSON.stringify(proof, null, 2)}\n`);
console.log(JSON.stringify(proof));

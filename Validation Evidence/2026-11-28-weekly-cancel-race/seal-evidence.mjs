import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs/promises';
const base = '8ef3dcd060fcbfb123c6d8409a729277f6820c4b', dir = 'Validation Evidence/2026-11-28-weekly-cancel-race';
const git = (...args) => execFileSync('git', args, { maxBuffer: 32 * 1024 * 1024 });
const bytes = file => git('show', `:${file}`);
const hash = value => crypto.createHash('sha256').update(value).digest('hex');
const tracked = git('ls-files', '-z').toString().split('\0').filter(Boolean);
const row = file => { const value = bytes(file); return { path: file, bytes: value.length, sha256: hash(value) }; };
const release = JSON.parse(bytes('release.json').toString());
const extra = ['.gitattributes', 'sw.js', 'release.json', 'package.json', 'package-lock.json', 'jest.config.js', 'eslint.config.mjs',
    'docs/session-rejection-proof.md', 'tests/unit/weekly-cancel-race.test.js', 'tests/integration/settings-weekly-cancel-race.test.js',
    'tests/unit/weekly-preferences.test.js', 'tests/unit/weekly-observed-resolution.test.js', 'tests/unit/session-cancel-race.test.js',
    'tests/unit/outbox-journal-v3.test.js', 'tests/integration/app-sync-accounts.test.js',
    'tests/mocks/firebase-firestore.js', 'tests/mocks/firebase-state.js', 'tests/browser/outbox-app-bootstrap.js', 'tests/browser/outbox-app-environment.js',
    'scripts/browser-outbox-smoke.mjs', 'scripts/verify-outbox-smoke-negative.mjs', 'scripts/browser-upgrade-smoke.mjs', 'firestore.rules'];
const sourceFiles = [...new Set([...Object.keys(release.assets), ...extra])].sort(); assert(sourceFiles.every(file => tracked.includes(file)));
const changedRuntime = git('diff', '--cached', '--name-only', base, '--', 'js').toString().trim().split('\n').sort();
assert.deepEqual(changedRuntime, ['js/app.js', 'js/utils/offline-manager.js']);
const protectedUnchanged = ['js/modules/session-manager.js', 'js/modules/history-manager.js', 'js/utils/session-store.js',
    'js/utils/local-first-cache.js', 'js/utils/owned-transaction.js', 'js/progress.js', 'js/utils/durable-outbox.js', 'js/utils/outbox-order.js',
    'js/utils/outbox-journal-storage.js', 'js/utils/weekly-preferences.js', 'js/utils/account-scope.js', 'js/utils/sync-protocol.js',
    'tests/mocks/firebase-firestore.js', 'tests/browser/outbox-app-bootstrap.js', 'tests/browser/outbox-app-environment.js',
    'scripts/browser-outbox-smoke.mjs', 'scripts/verify-outbox-smoke-negative.mjs', 'scripts/browser-upgrade-smoke.mjs', 'firestore.rules'];
for (const file of protectedUnchanged) assert(bytes(file).equals(git('show', `${base}:${file}`)), `Unexpected change in ${file}`);
const omitWeeklyHelper = data => {
    const text = data.toString('utf8'), start = text.indexOf('async function saveWeeklyTargetPreference('), end = text.indexOf('function setupWeeklyTargetSettingsControls()');
    assert(start > 0 && end > start); return text.slice(0, start) + text.slice(end);
};
assert.equal(omitWeeklyHelper(bytes('js/app.js')), omitWeeklyHelper(git('show', `${base}:js/app.js`)));
const sources = { base, mode: 'Exact staged Git bytes; LF canonicalization, BOM retained and binary bytes unchanged', changedRuntime,
    protectedUnchanged, appOnlyWeeklySaveHelperChanged: true, files: sourceFiles.map(row) };
const excluded = new Set(['source-manifest.json', 'artifact-manifest.json', 'verification.json'].map(file => `${dir}/${file}`));
const artifacts = { base, mode: sources.mode, excludedSelfReferentialFiles: [...excluded], files: tracked.filter(file => file.startsWith(`${dir}/`) && !excluded.has(file)).sort().map(row) };
const releaseMismatches = Object.entries(release.assets).filter(([file, value]) => hash(bytes(file)) !== value); assert.deepEqual(releaseMismatches, []);
const native = JSON.parse(bytes(`${dir}/native-candidate/result.json`).toString());
const nativeMismatches = Object.entries(native.sourceHashesLf).filter(([file, value]) => hash(bytes(file)) !== value); assert.deepEqual(nativeMismatches, []);
for (const [file, value] of [['source-manifest.json', sources], ['artifact-manifest.json', artifacts]]) await fs.writeFile(`${dir}/${file}`, `${JSON.stringify(value, null, 2)}\n`);
const result = { status: 'passed', base, sourceFiles: sources.files.length, artifactFiles: artifacts.files.length,
    runtimeFilesChanged: changedRuntime.length, protectedUnchanged: protectedUnchanged.length, appOnlyWeeklySaveHelperChanged: true,
    releaseVersion: release.version, cachedAssets: Object.keys(release.assets).length, releaseMismatches: 0, nativeSourceMismatches: 0 };
await fs.writeFile(`${dir}/verification.json`, `${JSON.stringify(result, null, 2)}\n`); console.log(JSON.stringify(result));

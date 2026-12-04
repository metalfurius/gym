import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { execFileSync, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const args = process.argv.slice(2);
const baseline = args[args.indexOf('--baseline') + 1];
const destination = args[args.indexOf('--output') + 1];
assert.ok(args.includes('--baseline') && /^[a-f\d]{40}$/.test(baseline), 'Pass --baseline FULL_IMMUTABLE_SHA');
assert.ok(args.includes('--output') && destination, 'Pass --output EVIDENCE_DIRECTORY');
const output = path.resolve(root, destination);
fs.mkdirSync(output, { recursive: true });
const tempRoot = path.join(root, 'tmp');
fs.mkdirSync(tempRoot, { recursive: true });
const source = fs.mkdtempSync(path.join(tempRoot, 'module-boundaries-'));
const hash = bytes => crypto.createHash('sha256').update(bytes).digest('hex');
const hashSource = file => hash(fs.readFileSync(file, 'utf8').replace(/\r\n?/g, '\n'));
const harness = path.join(root, 'tests/integration/module-boundaries-parity.test.js');
const comparisonPath = path.join(output, 'comparison.json');
const comparison = { status: 'running', billingClaim: false, liveClaim: false,
    harnessSha256Lf: hashSource(harness), sources: [], phases: [], cleanupErrors: [] };
fs.writeFileSync(comparisonPath, `${JSON.stringify(comparison, null, 2)}\n`);
let failure;
try {
    const archive = execFileSync('git', ['archive', baseline, 'js', 'index.html'], { cwd: root, maxBuffer: 30_000_000 });
    execFileSync('tar', ['-xf', '-', '-C', source], { input: archive });
    const results = [];
    for (const [label, sourceRoot] of [['baseline', source], ['candidate', root]]) {
        const artifact = path.join(output, `${label}-typed.json`);
        const result = spawnSync(process.execPath, ['--experimental-vm-modules', 'node_modules/jest/bin/jest.js',
            '--runInBand', '--runTestsByPath', 'tests/integration/module-boundaries-parity.test.js'], { cwd: root,
            env: { ...process.env, MODULE_BOUNDARIES_SOURCE_ROOT: sourceRoot, MODULE_BOUNDARIES_PARITY_OUTPUT: artifact },
            encoding: 'utf8', maxBuffer: 10_000_000 });
        fs.writeFileSync(path.join(output, `${label}-test.txt`), `${result.stdout || ''}${result.stderr || ''}`);
        process.stdout.write(`${label}: exit ${result.status}\n`);
        assert.equal(result.status, 0, `${label}: inspect its retained test log`);
        const bytes = fs.readFileSync(artifact); const parsed = JSON.parse(bytes);
        assert.equal(parsed.status, 'characterized-mock');
        results.push({ label, parsed, artifactSha256: hash(bytes), source: label === 'baseline'
            ? { kind: 'immutable-git-archive', commit: baseline, appSha256Lf: hashSource(path.join(sourceRoot, 'js/app.js')) }
            : { kind: 'worktree', parentHead: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: root, encoding: 'utf8' }).trim(),
                appSha256Lf: hashSource(path.join(sourceRoot, 'js/app.js')) } });
    }
    assert.deepEqual(results[1].parsed, results[0].parsed, 'Typed documents/queue descriptors/UI must match the immutable baseline');
    Object.assign(comparison, {
        sources: results.map(({ label, source, artifactSha256 }) => ({ label, ...source, artifactSha256 })),
        phases: results[0].parsed.phases.map(phase => ({ name: phase.name, sha256: hash(JSON.stringify(phase)) })),
        notes: ['Deterministic cryptographic-ID adapter and frozen clock are test fixtures only.',
            'All production modules and Firebase transaction reducers execute; the transport is the repository mock.',
            'Types, undefined values, legacy fields, original logical timestamps and owner isolation remain in the compared records.'] });
} catch (error) { failure = error; }
finally {
    try {
        assert.ok(path.resolve(source).startsWith(`${path.resolve(tempRoot)}${path.sep}`));
        fs.rmSync(source, { recursive: true });
    } catch (error) {
        comparison.cleanupErrors.push(error.message);
        failure = failure ? new AggregateError([failure, error], 'Parity and cleanup failed') : error;
    }
    comparison.status = failure ? 'failed' : 'exact-typed-parity-mock';
    if (failure) comparison.error = failure.stack || failure.message;
    fs.writeFileSync(comparisonPath, `${JSON.stringify(comparison, null, 2)}\n`);
}
if (failure) throw failure;
console.log(`Exact typed parity: ${comparison.phases.length} application phases`);

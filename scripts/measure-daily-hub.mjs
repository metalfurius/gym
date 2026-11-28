import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';
import { execFileSync, spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const args = process.argv.slice(2);
const baseline = args.includes('--baseline') ? args[args.indexOf('--baseline') + 1] : null;
const outputIndex = args.indexOf('--output');
const output = path.resolve(root, outputIndex >= 0 ? args[outputIndex + 1] : 'tmp/daily-hub-measurement.json');
const temporaryRoot = path.join(root, 'tmp');
fs.mkdirSync(temporaryRoot, { recursive: true }); fs.mkdirSync(path.dirname(output), { recursive: true });
function removeFixture(directory) {
    const resolved = path.resolve(directory);
    if (!resolved.startsWith(`${path.resolve(temporaryRoot)}${path.sep}`)) throw new Error('Unsafe fixture cleanup path');
    fs.rmSync(resolved, { recursive: true });
}
let fixture;
let failure;
try {
    let sourceRoot = root;
    if (baseline) {
        if (!/^[a-f\d]{40}$/.test(baseline)) throw new Error('A baseline requires its full immutable commit SHA');
        fixture = fs.mkdtempSync(path.join(temporaryRoot, 'daily-hub-source-'));
        const archive = execFileSync('git', ['archive', baseline, 'js', 'index.html'], { cwd: root, maxBuffer: 20_000_000 });
        execFileSync('tar', ['-xf', '-', '-C', fixture], { input: archive });
        sourceRoot = fixture;
    }
    const hashText = file => crypto.createHash('sha256').update(fs.readFileSync(file, 'utf8').replace(/\r\n?/g, '\n')).digest('hex');
    const helper = path.join(sourceRoot, 'js/utils/daily-hub-snapshot.js');
    const hashes = { appSha256Lf: hashText(path.join(sourceRoot, 'js/app.js')),
        snapshotHelperSha256Lf: fs.existsSync(helper) ? hashText(helper) : null,
        measurementHarnessSha256Lf: hashText(path.join(root, 'tests/integration/daily-hub-read-measurement.test.js')),
        mockFirestoreSha256Lf: hashText(path.join(root, 'tests/mocks/firebase-firestore.js')),
        mockStateSha256Lf: hashText(path.join(root, 'tests/mocks/firebase-state.js')) };
    const provenance = baseline ? { kind: 'immutable-git-archive', commit: baseline, ...hashes }
        : { kind: 'worktree', parentHead: execFileSync('git', ['rev-parse', 'HEAD'], { cwd: root, encoding: 'utf8' }).trim(), ...hashes };
    const run = spawnSync(process.execPath, ['--experimental-vm-modules', 'node_modules/jest/bin/jest.js', '--runInBand', '--runTestsByPath',
        'tests/integration/daily-hub-read-measurement.test.js'], { cwd: root, encoding: 'utf8', maxBuffer: 10_000_000,
        env: { ...process.env, DAILY_HUB_SOURCE_ROOT: sourceRoot, DAILY_HUB_SOURCE_PROVENANCE: JSON.stringify(provenance),
            DAILY_HUB_EXPECT_FRESH_ZERO: baseline ? '0' : '1', DAILY_HUB_MEASUREMENT_PATH: output } });
    process.stdout.write(run.stdout || ''); process.stderr.write(run.stderr || '');
    if (fs.existsSync(output)) {
        const evidence = JSON.parse(fs.readFileSync(output, 'utf8'));
        Object.assign(evidence, { runnerExit: run.status, runtime: { node: process.version, platform: process.platform, release: os.release() },
            status: run.status === 0 ? 'measured-mock' : 'failed-partial' });
        fs.writeFileSync(output, `${JSON.stringify(evidence, null, 2)}\n`);
    }
    if (run.status !== 0) throw new Error(`Daily Hub measurement failed with exit ${run.status}`);
    console.log(`Measured ${baseline || 'candidate worktree'}: ${output}`);
} catch (error) {
    failure = error;
} finally {
    if (fixture) {
        try {
            removeFixture(fixture);
        } catch (error) { failure = failure ? new AggregateError([failure, error], 'Measurement and cleanup failed') : error; }
    }
}
if (failure) {
    if (fs.existsSync(output)) {
        const evidence = JSON.parse(fs.readFileSync(output, 'utf8'));
        evidence.status = 'failed-runner'; evidence.runnerError = failure.message;
        fs.writeFileSync(output, `${JSON.stringify(evidence, null, 2)}\n`);
    }
    throw failure;
}

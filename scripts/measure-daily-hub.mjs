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
let measurementDirectory;
let measurement;
let outputDescriptor;
let failure;
try {
    outputDescriptor = fs.openSync(output, 'wx');
    measurementDirectory = fs.mkdtempSync(path.join(temporaryRoot, 'daily-hub-measurement-'));
    const measurementPath = path.join(measurementDirectory, 'result.json');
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
            DAILY_HUB_EXPECT_FRESH_ZERO: baseline ? '0' : '1', DAILY_HUB_MEASUREMENT_PATH: measurementPath } });
    process.stdout.write(run.stdout || ''); process.stderr.write(run.stderr || '');
    measurement = JSON.parse(fs.readFileSync(measurementPath, 'utf8'));
    Object.assign(measurement, { runnerExit: run.status, runtime: { node: process.version, platform: process.platform, release: os.release() },
        status: run.status === 0 ? 'measured-mock' : 'failed-partial' });
    if (run.status !== 0) throw new Error(`Daily Hub measurement failed with exit ${run.status}`);
} catch (error) {
    failure = error;
} finally {
    for (const directory of [fixture, measurementDirectory].filter(Boolean)) {
        try { removeFixture(directory); }
        catch (error) { failure = failure ? new AggregateError([failure, error], 'Measurement and cleanup failed') : error; }
    }
}
if (outputDescriptor !== undefined) {
    try {
        measurement ||= { status: 'failed-runner' };
        if (failure) { measurement.status = 'failed-runner'; measurement.runnerError = failure.message; }
        // Retain the exclusively created descriptor through child execution and
        // cleanup. Replacing the pathname cannot redirect this write.
        fs.writeFileSync(outputDescriptor, `${JSON.stringify(measurement, null, 2)}\n`);
        fs.fsyncSync(outputDescriptor);
        const owned = fs.fstatSync(outputDescriptor, { bigint: true });
        const published = fs.lstatSync(output, { bigint: true });
        if (!published.isFile() || published.ino !== owned.ino || published.dev !== owned.dev || owned.nlink !== 1n) {
            throw new Error('Measurement output identity changed; result is not published');
        }
    } catch (error) { failure = failure ? new AggregateError([failure, error], 'Measurement and publication failed') : error; }
    finally { fs.closeSync(outputDescriptor); }
}
if (failure) throw failure;
console.log(`Measured ${baseline || 'candidate worktree'}: ${output}`);

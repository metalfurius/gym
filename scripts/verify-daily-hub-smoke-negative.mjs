import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import { spawn } from 'node:child_process';
import fs from 'node:fs/promises';
import path from 'node:path';
import process from 'node:process';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const output = path.resolve(process.env.DAILY_HUB_BROWSER_EVIDENCE_DIR || path.join(root, 'tmp', 'daily-hub-cleanup-negative', String(Date.now())));
const runId = crypto.randomUUID();
const child = spawn(process.execPath, [path.join(root, 'scripts/browser-daily-hub-snapshot-smoke.mjs')], {
    cwd: root, env: { ...process.env, DAILY_HUB_BROWSER_EVIDENCE_DIR: output,
        DAILY_HUB_SMOKE_RUN_ID: runId, DAILY_HUB_SMOKE_FORCE_CLEANUP_FAILURE: '1' },
    windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'],
});
let stdout = ''; let stderr = '';
child.stdout.on('data', bytes => { stdout += bytes; }); child.stderr.on('data', bytes => { stderr += bytes; });
const exitCode = await new Promise((resolve, reject) => { child.once('error', reject); child.once('close', resolve); });
await fs.mkdir(output, { recursive: true });
await fs.writeFile(path.join(output, 'stdout.txt'), stdout); await fs.writeFile(path.join(output, 'stderr.txt'), stderr);
const evidence = JSON.parse(await fs.readFile(path.join(output, 'evidence.json'), 'utf8'));
const trace = JSON.parse(await fs.readFile(path.join(output, 'trace.json'), 'utf8'));
assert.equal(exitCode, 1); assert.equal(evidence.runId, runId); assert.equal(evidence.status, 'failed');
assert.equal(evidence.assertionsPassed, true); assert.equal(evidence.error, undefined);
assert.deepEqual(evidence.cleanupErrors, [{ step: 'browser', message: 'Injected Daily Hub cleanup failure' }]);
assert(trace.length > 0);
const verification = { status: 'passed', runId, mode: 'real Chromium child; cleanup exception injected after actual owned-browser close',
    childExitCode: exitCode, evidenceStatus: evidence.status, traceEntries: trace.length, cleanupErrors: evidence.cleanupErrors };
await fs.writeFile(path.join(output, 'negative-verification.json'), `${JSON.stringify(verification, null, 2)}\n`);
console.log(JSON.stringify(verification));

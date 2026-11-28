import assert from 'node:assert/strict';
import { spawn } from 'node:child_process';
import fs from 'node:fs/promises';
import path from 'node:path';

const dir = path.resolve('Validation Evidence/2026-11-28-session-cancel-race');
const child = spawn(process.execPath, [path.join(dir, 'native-race.mjs'), '--negative-cleanup'], { cwd: process.cwd(), env: process.env, windowsHide: true, stdio: ['ignore', 'pipe', 'pipe'] });
let stdout = '', stderr = '';
child.stdout.on('data', data => { stdout += data; }); child.stderr.on('data', data => { stderr += data; });
const code = await new Promise((resolve, reject) => { child.once('error', reject); child.once('close', resolve); });
await fs.writeFile(path.join(dir, 'native-negative-stdout.txt'), stdout); await fs.writeFile(path.join(dir, 'native-negative-stderr.txt'), stderr);
const result = JSON.parse(await fs.readFile(path.join(dir, 'native-negative/result.json'), 'utf8'));
const trace = JSON.parse(await fs.readFile(path.join(dir, 'native-negative/trace.json'), 'utf8'));
assert.equal(code, 1); assert.equal(result.status, 'failed'); assert.equal(result.primaryError, undefined);
assert.equal(result.assertionsCompleted, true); assert.equal(result.scenarios.length, 3);
assert(result.scenarios.every(item => item.assertionsCompleted)); assert.equal(result.serversClosed, true);
assert.deepEqual(result.cleanupErrors, [{ stage: 'cleanup-owner', message: 'Injected cleanup failure after actual owner close' }]);
assert.equal(trace.filter(item => item.method === 'SessionCancelRace.stage' && item.params.runId === result.runId && item.params.stage === 'cleanup-server').length, 3);
const verification = { status: 'passed', runId: result.runId, childStatus: result.status, childExitCode: code, scenarios: 3, serversClosed: true,
    scope: 'Real native child finishes assertions and actual owner close, then injected cleanup error must make final result failed' };
await fs.writeFile(path.join(dir, 'native-negative-verification.json'), `${JSON.stringify(verification, null, 2)}\n`);
console.log(JSON.stringify(verification));

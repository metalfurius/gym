// Executable integration dependency probe. It intentionally fails on immutable
// 660, whose one-record barriers lose an older unknown RPC after another save.
import fs from 'node:fs/promises';
import crypto from 'node:crypto';
import path from 'node:path';
import process from 'node:process';
import { execFileSync } from 'node:child_process';
import { LocalFirstCache } from '../../js/utils/local-first-cache.js';
import { DailyHubSnapshotCache, dailyHubSnapshotKey } from '../../js/utils/daily-hub-snapshot.js';

const values = new Map();
globalThis.localStorage = { get length() { return values.size; }, key: index => [...values.keys()][index] ?? null,
    getItem: key => values.get(key) ?? null, setItem: (key, value) => values.set(key, String(value)), removeItem: key => values.delete(key) };
const owner = 'pending-rpc-probe';
const cache = new LocalFirstCache();
let firstError;
try {
    await cache.withSessionMutation(owner, async () => { throw new Error('S1 RPC acknowledgement unknown'); }, { sessionId: 'S1', kind: 'create' });
} catch (error) { firstError = error.message; }
await cache.withSessionMutation(owner, async () => ({ accepted: true }), { sessionId: 'S2', kind: 'create' });
const helper = new DailyHubSnapshotCache({ cache, getOwnerId: () => owner,
    captureScope: () => ({ userId: owner, generation: 1, revision: 0 }), isScopeCurrent: () => true,
    clock: () => new Date('2026-11-20T12:00:00.000Z') });
const result = await helper.load({ userId: owner, fetcher: async ({ window }) => ({
    sessions: [{ id: 'S2', userId: owner, fecha: new Date('2026-11-19T12:00:00.000Z') }], latestWorkout: null,
    source: 'server', complete: true, canFinalize: true, sessionRevision: 1, weeklyWindowTruncated: false, windowStartIso: window.windowStartIso,
}) });
const cold = new LocalFirstCache();
let persisted = false; let readError = null;
try { persisted = !!await cold.getEntry(dailyHubSnapshotKey(owner), { requireVerified: true }); }
catch (error) { readError = error.code; }
const observed = { renderedSessions: result.sessions.length, durable: result.durable, canFinalize: result.canFinalize, persisted, readError };
const passed = !!firstError && observed.renderedSessions === 1 && !observed.durable && !observed.canFinalize && !observed.persisted;
const evidence = { status: passed ? 'passed' : 'failed-known-dependency', checkoutSha: execFileSync('git', ['rev-parse', 'HEAD'], { encoding: 'utf8' }).trim(),
    backend: false, storage: 'deterministic localStorage adapter; real LocalFirstCache and DailyHubSnapshotCache modules',
    prerequisite: 'Objective 2 independent pending tickets (parent checkpoint 62b71bdf8831b1d5140c2f6103aceca370ad4d7e); rerun after integrating that foundation',
    sequence: ['S1 preflight persisted, RPC acknowledgement unknown', 'S2 preflight, independent RPC accepted, own barrier settled',
        'Hub online server response renders; persistence and finalization must remain blocked for unknown S1'], firstError, observed };
evidence.sourceSha256Lf = Object.fromEntries(await Promise.all(['local-first-cache', 'daily-hub-snapshot'].map(async name => [name,
    crypto.createHash('sha256').update((await fs.readFile(new URL(`../../js/utils/${name}.js`, import.meta.url), 'utf8')).replace(/\r\n?/g, '\n')).digest('hex')])));
if (process.env.DAILY_HUB_PENDING_PROBE_PATH) {
    const output = path.resolve(process.env.DAILY_HUB_PENDING_PROBE_PATH); await fs.mkdir(path.dirname(output), { recursive: true });
    await fs.writeFile(output, `${JSON.stringify(evidence, null, 2)}\n`);
}
console.log(JSON.stringify(evidence, null, 2));
if (!passed) process.exitCode = 1;

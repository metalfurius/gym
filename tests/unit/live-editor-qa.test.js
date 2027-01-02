/** @jest-environment node */
import { describe, expect, it, jest } from '@jest/globals';
import fs from 'node:fs';
import { projectDozeLegacyWorkflow as projectLegacyBrowserWorkflow, legacyBrowserGuard } from '../utils/doze-gates-contract.js';
import os from 'node:os';
import path from 'node:path';
import crypto, { webcrypto } from 'node:crypto';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { calendarFixture, encode, redactor } from '../../scripts/live-sync-qa-protocol.mjs';
import {
    EditorApi,
    EditorCoordination,
    ROOT,
    PRIMARY_UID,
    OTHER_UID,
    fixturePlan,
    ownsFixture,
    safeRaw,
    hash,
    rawId,
    createSeedWrites,
    counterValue,
    verifyRawEdit,
    verifyEditReceipt,
    verifySeedAuthority,
    verifyCreateReceipt,
    telemetryDelta,
    assertWarmBudget,
    sessionReadCeilings,
    coordinationPhase,
} from '../../scripts/live-editor-qa-protocol.mjs';
import { liveEditorPhases, editorChanges } from '../../scripts/live-editor-qa-scenarios.mjs';
import { createEditPayload, projectEdit, encodeEditDocument, editHash } from '../../js/utils/saved-workout-wire.js';
import { runEditorQa } from '../../scripts/live-editor-qa.mjs';

const runId = 'c134b6a6-57bf-4dc2-a597-2dd074e3f662';
const sha = 'a'.repeat(40);
const calendar = calendarFixture();
const plan = fixturePlan(runId, calendar);
const time = '2026-11-28T12:00:00.123456Z';
const later = '2026-11-28T12:00:01.123456Z';
const account = { uid: PRIMARY_UID, email: 'editor-primary@example.invalid', password: 'synthetic-not-credential' };
const checkout = fileURLToPath(new URL('../../', import.meta.url));
const raw = (document = plan.seeds[3]) => safeRaw({ ...structuredClone(document), updateTime: time, createTime: time });
const counter = (revision = '4') => ({
    name: `${ROOT}/users/${PRIMARY_UID}/app_data/session_revision`,
    fields: { revision: { integerValue: revision }, lastSessionId: { nullValue: null } },
    updateTime: time,
});
function intent(document = raw(), changes = editorChanges('online', runId), predecessorOperationId = null) {
    const operationId = 'edit-qa-immutable-operation-00000001';
    return {
        id: operationId,
        descriptor: {
            type: 'session.edit',
            payload: createEditPayload(document, {
                userId: PRIMARY_UID,
                sessionId: rawId(document),
                operationId,
                changes,
                predecessorOperationId,
            }),
        },
    };
}
function receipt(entry = intent(), status = 'applied') {
    const payload = entry.descriptor.payload;
    return raw({
        name: `${ROOT}/users/${PRIMARY_UID}/session_edits/${entry.id}`,
        fields: encode({
            sessionId: payload.sessionId,
            operationId: payload.operationId,
            kind: 'edit',
            status,
            intentHash: hash(payload),
            afterHash: status === 'applied' ? hash(encodeEditDocument(projectEdit(payload)).fields) : null,
            revision: 5,
            baseUpdateTime: payload.baseline.updateTime,
            predecessorOperationId: payload.predecessorOperationId,
            proof: status === 'applied' ? payload.proof : [],
        }).mapValue.fields,
    });
}
function api(fetchImpl = jest.fn()) {
    const value = new EditorApi({
        apiKey: 'synthetic-public-key',
        account,
        clean: redactor(),
        runId,
        plan,
        signal: AbortSignal.timeout(5000),
        fetchImpl,
    });
    value.token = 'synthetic-token-never-export';
    return value;
}
const response = (value, status = 200) => ({ ok: status === 200, status, json: async () => value });
const snapshot = (rows = [], reads = 0, writes = 0) => ({ sessionStartedAt: time, reads, writes, operations: rows });
const readEvent = (operation, count, timestamp = time) => ({ operation, count, timestamp, type: 'read' });

describe('paired editor QA fixture and independent raw oracles (local fixtures, no live backend)', () => {
    it('fixes the two account/project boundaries and separates three public captures from four typed legacy seeds', () => {
        expect(plan.seeds).toHaveLength(4);
        expect(new Set(plan.seedIds).size).toBe(4);
        expect(plan.captures.map(item => item.weight)).toEqual([50.5, 51.5, 52.5]);
        expect(plan.captures.map(item => Date.parse(item.calendarIso))).toEqual(
            [11, 12, 13].map(seconds => Date.parse(calendar.currentCalendarIso) + seconds * 1000)
        );
        for (const seed of plan.seeds) {
            expect(ownsFixture(seed, plan)).toBe(true);
            expect(seed.fields.fecha.timestampValue).toMatch(/\.123456789Z$/);
            expect(seed.fields.unknown.mapValue.fields.negativeZero.doubleValue).toBe('-0');
            expect(seed.fields.unknown.mapValue.fields.int64.integerValue).toBe('9223372036854775807');
            expect(seed.fields.unknown.mapValue.fields.nan.doubleValue).toBe('NaN');
            expect(seed.fields.unknown.mapValue.fields.positiveInfinity.doubleValue).toBe('Infinity');
            expect(seed.fields.unknown.mapValue.fields.negativeInfinity.doubleValue).toBe('-Infinity');
        }
        expect(ownsFixture({ ...plan.seeds[0], name: plan.seeds[0].name.replace(PRIMARY_UID, OTHER_UID) }, plan)).toBe(
            false
        );
        expect(() => fixturePlan('reused-arbitrary-id', calendar)).toThrow('UUID_REQUIRED');
    });

    it('uses the exact application hash including keys whose locale ordering differs', async () => {
        const value = { z: 'last', A: 3, a: 2, _key: 1, nested: { sessionId: 's', operationId: 'o', baseline: {} } };
        // crypto.subtle is the real Node implementation; no hash stub.
        expect(webcrypto.subtle).toBeDefined();
        expect(hash(value)).toBe(await editHash(value));
        expect(hash(intent().descriptor.payload)).toBe(await editHash(intent().descriptor.payload));
    });

    it('requires the canonical two-field counter, exact owner and an int64 increment in one three-write seed commit', () => {
        expect(counterValue(counter('9007199254740993'))).toBe(9007199254740993n);
        const writes = createSeedWrites(plan.seeds[0], counter('9007199254740993'), plan);
        expect(writes).toHaveLength(3);
        expect(writes[0].currentDocument).toEqual({ exists: false });
        expect(writes[1]).toMatchObject({
            currentDocument: { updateTime: time },
            update: {
                fields: {
                    revision: { integerValue: '9007199254740994' },
                    lastSessionId: { stringValue: plan.deletedId },
                },
            },
        });
        expect(writes[2]).toMatchObject({
            currentDocument: { exists: false },
            update: {
                name: `${ROOT}/users/${PRIMARY_UID}/session_mutations/${plan.deletedId}/receipts/create`,
            },
        });
        expect(() =>
            createSeedWrites(
                { ...plan.seeds[0], fields: { ...plan.seeds[0].fields, unplanned: { stringValue: 'x' } } },
                counter(),
                plan
            )
        ).toThrow('CHANGED_SEED_DENIED');
        expect(() => counterValue({ ...counter(), name: counter().name.replace(PRIMARY_UID, OTHER_UID) })).toThrow(
            'COUNTER_OWNER'
        );
        expect(() =>
            counterValue({ ...counter(), fields: { ...counter().fields, arbitrary: { booleanValue: true } } })
        ).toThrow('COUNTER_SCHEMA');
        expect(() => counterValue(counter('-1'))).toThrow('COUNTER_REVISION');
    });

    it('distinguishes documented microsecond seed normalization from any loss of typed raw data', () => {
        const requested = plan.seeds[3];
        const stored = raw(JSON.parse(JSON.stringify(requested).replaceAll('.123456789Z', '.123456Z')));
        const proof = verifySeedAuthority(requested, stored);
        expect(proof.timestampNormalization).toHaveLength(2);
        expect(proof.typedAuthority).toEqual({
            negativeZero: '-0',
            int64: '9223372036854775807',
            timestamp: stored.fields.fecha.timestampValue,
        });
        const rounded = structuredClone(stored);
        rounded.fields.unknown.mapValue.fields.negativeZero.doubleValue = '0';
        expect(() => verifySeedAuthority(requested, rounded)).toThrow('SEED_UNEXPECTED_NORMALIZATION');
        rounded.fields.unknown.mapValue.fields.negativeZero.doubleValue = '-0';
        rounded.fields.fecha.timestampValue = rounded.fields.fecha.timestampValue.replace('123456Z', '123457Z');
        expect(() => verifySeedAuthority(requested, rounded)).toThrow('SEED_UNEXPECTED_NORMALIZATION');
    });

    it.each([0, 1, 2, 3])(
        'validates actual app patch output for legacy bodyweight variant %i and rejects stale aliases',
        index => {
            const before = raw(plan.seeds[index]);
            const changes = index === 0 ? editorChanges('invalidBody', runId) : editorChanges('online', runId);
            const payload = intent(before, changes).descriptor.payload;
            const after = { ...encodeEditDocument(projectEdit(payload)), updateTime: later };
            expect(verifyRawEdit(before, after, changes).identityDatePreserved).toBe(true);
            expect(after.fields.unknown).toEqual(before.fields.unknown);
            const changed = structuredClone(after);
            changed.fields.ejercicios.arrayValue.values[0].mapValue.fields.sets.arrayValue.values[0].mapValue.fields.totalWeight =
                { doubleValue: '77.5' };
            expect(() => verifyRawEdit(before, changed, changes)).toThrow('RAW_UNEXPECTED_CHANGE');
        }
    );

    it.each(['fecha', 'routineId', 'unknown'])(
        'fails the full raw oracle when immutable %s changes despite valid editable values',
        key => {
            const before = raw(),
                entry = intent(before);
            const after = { ...encodeEditDocument(projectEdit(entry.descriptor.payload)), updateTime: later };
            after.fields[key] = key === 'fecha' ? { timestampValue: later } : { stringValue: 'unexpected' };
            expect(() => verifyRawEdit(before, after, editorChanges('online', runId))).toThrow('RAW_UNEXPECTED_CHANGE');
        }
    );

    it('requires immutable operation-bound applied/conflict/deleted receipts and canonical create receipts', () => {
        for (const status of ['applied', 'conflict', 'deleted']) {
            const entry = intent();
            const value = receipt(entry, status);
            expect(verifyEditReceipt(value, entry, status)).toMatchObject({
                operationId: entry.id,
                status,
                revision: '5',
            });
            value.fields.intentHash.stringValue = 'b'.repeat(64);
            expect(() => verifyEditReceipt(value, entry, status)).toThrow('CHANGED_INTENT');
        }
        const value = receipt();
        value.fields.revision.integerValue = '9007199254740993';
        expect(verifyEditReceipt(value, intent(), 'applied').revision).toBe('9007199254740993');
        value.fields.baseUpdateTime.stringValue = later;
        expect(() => verifyEditReceipt(value, intent(), 'applied')).toThrow('BASE_CHANGED');
        const create = raw(createSeedWrites(plan.seeds[0], counter(), plan)[2].update);
        expect(verifyCreateReceipt(create, plan.deletedId, '5').revision).toBe('5');
        expect(() => verifyCreateReceipt(create, plan.deletedId, '6')).toThrow();
        create.fields.changed.booleanValue = false;
        expect(() => verifyCreateReceipt(create, plan.deletedId, '5')).toThrow();
    });

    it('encodes a second immutable edit against the first projection with an explicit predecessor', () => {
        const first = intent(raw(), editorChanges('first', runId));
        const second = createEditPayload(encodeEditDocument(projectEdit(first.descriptor.payload)), {
            userId: PRIMARY_UID,
            sessionId: plan.mainId,
            operationId: 'edit-qa-immutable-operation-00000002',
            changes: editorChanges('second', runId),
            predecessorOperationId: first.id,
        });
        expect(second.predecessorOperationId).toBe(first.id);
        expect(second.baseline.fields.nombreEntrenamiento.stringValue).toContain('Offline first');
        expect(second.baseline.fields.unknown.mapValue.fields.negativeZero.doubleValue).toBe('-0');
        const after = { ...encodeEditDocument(projectEdit(second)), updateTime: later };
        expect(() =>
            verifyRawEdit(raw(), after, [...editorChanges('first', runId), ...editorChanges('second', runId)])
        ).not.toThrow();
    });

    it('requires a retained copy to contain the intended raw projection and never labels that projection a server commit', () => {
        const before = raw(),
            entry = intent(before, editorChanges('stale', runId));
        const projection = encodeEditDocument(projectEdit(entry.descriptor.payload));
        expect(verifyRawEdit(before, projection, editorChanges('stale', runId), { committed: false }).observation).toBe(
            'local-projection-only'
        );
        expect(() => verifyRawEdit(before, projection, editorChanges('stale', runId))).toThrow('EDIT_NOT_COMMITTED');
        expect(() => verifyRawEdit(before, before, editorChanges('stale', runId), { committed: false })).toThrow(
            'RAW_UNEXPECTED_CHANGE'
        );
        projection.updateTime = later;
        expect(() => verifyRawEdit(before, projection, editorChanges('stale', runId), { committed: false })).toThrow(
            'PROJECTION_CHANGED_SERVER_TIME'
        );
    });
});

describe('editor REST adapter restrictions and complete observations (injected HTTP fixture)', () => {
    it('keeps token only in the fixed HTTPS request and does not double-decode document IDs', async () => {
        const transport = jest.fn(async () => response({ fields: {} }));
        const client = api(transport);
        await client.get(`users/${PRIMARY_UID}/sesiones_entrenamiento/literal%2Fñ`);
        const [url, request] = transport.mock.calls[0];
        expect(url.origin).toBe('https://firestore.googleapis.com');
        expect(url.pathname).toContain('literal%252F%C3%B1');
        expect(request.headers.Authorization).toBe('Bearer synthetic-token-never-export');
        expect(request.redirect).toBe('error');
        expect(client.metrics).toEqual({ requests: 1, documentsObserved: 1 });
    });

    it('denies foreign reads and arbitrary application writes before transport', async () => {
        const transport = jest.fn();
        const client = api(transport);
        for (const [method, resource, options] of [
            ['GET', `users/${OTHER_UID}/sesiones_entrenamiento`],
            ['GET', 'runtime_config/arbitrary'],
            ['PATCH', `users/${PRIMARY_UID}/sesiones_entrenamiento/${plan.mainId}`, { data: {} }],
            ['PATCH', `users/${PRIMARY_UID}/app_data/session_revision`, { data: {} }],
            ['DELETE', client.control],
            ['PATCH', `users/${PRIMARY_UID}/routines/${plan.routineId}`, { data: plan.routine }],
            ['DELETE', `users/${PRIMARY_UID}/routines/${plan.routineId}`],
            ['GET', `users/${PRIMARY_UID}/../outside`],
        ]) {
            await expect(client.request(method, resource, options)).rejects.toThrow();
        }
        expect(transport).not.toHaveBeenCalled();
    });

    it('allows only create-only exact fixture routines and version-conditional routine cleanup', async () => {
        const transport = jest.fn(async () => response({ updateTime: time }));
        const client = api(transport);
        await client.request('PATCH', `users/${PRIMARY_UID}/routines/${plan.routineId}`, {
            data: plan.routine,
            query: { 'currentDocument.exists': 'false' },
        });
        await client.request('DELETE', `users/${PRIMARY_UID}/routines/${plan.routineId}`, {
            query: { 'currentDocument.updateTime': time },
        });
        expect(transport).toHaveBeenCalledTimes(2);
        expect(transport.mock.calls[1][1].method).toBe('DELETE');
        await expect(
            client.request('PATCH', `users/${PRIMARY_UID}/routines/${plan.routineId}`, {
                data: { ...plan.routine, name: 'not planned' },
                query: { 'currentDocument.exists': 'false' },
            })
        ).rejects.toThrow('CREATE_ONLY_OR_CAS_REQUIRED');
    });

    it('follows every raw page to EOF and requires two equal complete enumerations including empty', async () => {
        const calls = [];
        const client = api(async url => {
            calls.push(url.searchParams.get('pageToken'));
            return response(
                url.searchParams.has('pageToken')
                    ? { documents: [raw(plan.seeds[1])] }
                    : { documents: [raw(plan.seeds[0])], nextPageToken: 'opaque/%==token' }
            );
        });
        const result = await client.stableSessions();
        expect(result.map(rawId)).toEqual(plan.seedIds.slice(0, 2).sort());
        expect(calls).toEqual([null, 'opaque/%==token', null, 'opaque/%==token']);
        const emptyTransport = jest.fn(async () => response({}));
        expect(await api(emptyTransport).stableSessions()).toEqual([]);
        expect(emptyTransport).toHaveBeenCalledTimes(2);
    });

    it.each(['cycle', 'duplicate', 'token-type', 'endless-empty', 'foreign'])(
        'fails closed on %s pagination',
        async variant => {
            let call = 0;
            const client = api(async () => {
                call++;
                if (variant === 'cycle') return response({ nextPageToken: call % 2 ? 'A' : 'B' });
                if (variant === 'duplicate') return response({ documents: [raw(), raw()] });
                if (variant === 'token-type') return response({ nextPageToken: 42 });
                if (variant === 'foreign') {
                    return response({ documents: [{ ...raw(), name: raw().name.replace(PRIMARY_UID, OTHER_UID) }] });
                }
                return response({ nextPageToken: `different-${call}` });
            });
            await expect(client.sessions()).rejects.toThrow(/EDITOR_QA_/);
            expect(call).toBeLessThanOrEqual(30);
        }
    );

    it('refuses to call three changing enumerations stable', async () => {
        let call = 0;
        const client = api(async () =>
            response({ documents: [{ ...raw(), updateTime: `2026-11-28T12:00:0${++call}Z` }] })
        );
        await expect(client.stableSessions()).rejects.toThrow('UNSTABLE_ENUMERATION');
        expect(call).toBe(3);
    });

    it('uses a separate editor coordination resource and rejects a peer source/calendar/platform mismatch', () => {
        const coord = new EditorCoordination(api(), {
            role: 'A',
            runId,
            sha,
            revision: 'v2.8.6',
            signal: AbortSignal.timeout(1000),
            ...calendar,
        });
        expect(coord.resource).toBe(`users/${PRIMARY_UID}/qa_editor_runs/${runId}`);
        const data = {
            runId,
            sourceSha: sha,
            revision: 'v2.8.6',
            schemaVersion: 1,
            baseCalendarIso: calendar.baseCalendarIso,
            roleB: { sourceSha: sha, platform: 'linux', nonce: 'other-machine' },
        };
        expect(() => coord.verify({ fields: encode(data).mapValue.fields })).not.toThrow();
        for (const changed of [
            { ...data, sourceSha: 'b'.repeat(40) },
            { ...data, baseCalendarIso: calendar.currentCalendarIso },
            { ...data, roleB: { ...data.roleB, platform: 'win32' } },
        ]) {
            expect(() => coord.verify({ fields: encode(changed).mapValue.fields })).toThrow(/QA_PEER_/);
        }
    });
});

describe('application telemetry is bounded and separate from QA verification', () => {
    it('counts each new event once even when multiple timestamps/labels coincide, and permits empty fresh results', () => {
        const old = readEvent('history.pageFetch', 11);
        const before = snapshot([old], 11);
        const after = snapshot(
            [readEvent('dashboard.dailyHub', 7), readEvent('dashboard.dailyHubRevision', 1), old],
            19
        );
        expect(telemetryDelta(before, after)).toMatchObject({
            reads: 8,
            sessionEvents: 1,
            sessionDocuments: 7,
            byLabel: {
                'read:dashboard.dailyHub': { events: 1, documents: 7 },
                'read:dashboard.dailyHubRevision': { events: 1, documents: 1 },
            },
        });
        expect(assertWarmBudget(telemetryDelta(after, after)).sessionEvents).toBe(0);
        expect(() =>
            assertWarmBudget(telemetryDelta(snapshot(), snapshot([readEvent('dashboard.dailyHub', 1)], 1)))
        ).toThrow('WARM_SESSION_QUERY_BUDGET');
    });

    it.each(Object.entries(sessionReadCeilings))(
        'rejects %s above its real query lookahead ceiling %i',
        (label, ceiling) => {
            expect(telemetryDelta(snapshot(), snapshot([readEvent(label, ceiling)], ceiling)).sessionDocuments).toBe(
                ceiling
            );
            expect(() => telemetryDelta(snapshot(), snapshot([readEvent(label, ceiling + 1)], ceiling + 1))).toThrow(
                'SESSION_READ_CEILING'
            );
        }
    );

    it('does not infer a zero budget after telemetry reset, missing history or ring-buffer overflow', () => {
        expect(() => telemetryDelta(snapshot(), { ...snapshot(), sessionStartedAt: later })).toThrow('EPOCH_CHANGED');
        expect(() => telemetryDelta(snapshot([], 10), snapshot([], 9))).toThrow('TELEMETRY_RESET');
        expect(() => telemetryDelta(snapshot(), snapshot([readEvent('history.pageFetch', 1)], 15))).toThrow(
            'WINDOW_INCOMPLETE'
        );
        expect(() =>
            telemetryDelta(snapshot([readEvent('old', 1)], 1), snapshot([readEvent('changed-old', 1)], 1))
        ).toThrow('WINDOW_INCOMPLETE');
    });
});

describe('operator gates and private final artifacts', () => {
    it('keeps peer dependencies in bounded control metadata and full UI/history only in the private evidence', () => {
        const record = {
            action: {
                receipts: [{ operationId: 'known-op', hash: 'a'.repeat(64) }],
                serverChanges: [{ id: plan.mainId, hash: 'b'.repeat(64) }],
                details: 'large private detail '.repeat(10000),
            },
            ui: { owner: 'primary', verified: true, weekRecords: { old: 'full prior weeks '.repeat(10000) } },
            appTelemetry: { operations: Array.from({ length: 200 }, () => readEvent('history.pageFetch', 11)) },
            frozenHash: 'c'.repeat(64),
        };
        const compact = coordinationPhase(record);
        expect(compact.action.receipts).toEqual(record.action.receipts);
        expect(compact.action.serverChanges).toEqual(record.action.serverChanges);
        expect(compact.ui).toEqual({ owner: 'primary', verified: true });
        expect(compact.privateEvidenceHash).toBe(hash(record));
        expect(JSON.stringify(compact).length).toBeLessThan(1000);
        expect(record.action.details).toHaveLength(210000);
        expect(() => coordinationPhase({ ...record, action: { receipts: ['oversized'.repeat(1000)] } })).toThrow(
            'PHASE_TOO_LARGE'
        );
    });

    it('keeps late failure artifacts on retained handles after a real directory swap and never overwrites the junction target', async () => {
        const container = fs.mkdtempSync(path.join(os.tmpdir(), 'gym-editor-qa-swap-'));
        const output = path.join(container, 'private'),
            retained = path.join(container, 'retained'),
            victim = path.join(container, 'unrelated');
        fs.mkdirSync(victim);
        fs.writeFileSync(path.join(victim, 'trace.json'), 'UNRELATED TRACE');
        fs.writeFileSync(path.join(victim, 'result.json'), 'UNRELATED RESULT');
        const previousFetch = globalThis.fetch;
        let redirected = false,
            renameBlocked = false;
        globalThis.fetch = async () => {
            try {
                fs.renameSync(output, retained);
            } catch (error) {
                expect(process.platform).toBe('win32');
                expect(['EPERM', 'EACCES', 'EBUSY']).toContain(error.code);
                renameBlocked = true;
                throw Error('synthetic-delayed-auth-failure', { cause: error });
            }
            fs.symlinkSync(victim, output, process.platform === 'win32' ? 'junction' : 'dir');
            redirected = true;
            await new Promise(resolve => setTimeout(resolve, 25));
            throw Error('synthetic-delayed-auth-failure');
        };
        try {
            const result = await runEditorQa(
                { ...calendar, runId, sha, role: 'A', output },
                { primary: account },
                { release: { revision: 'v2.8.6' }, apiKey: 'synthetic-public-key' }
            );
            expect(result.status).toBe('failed');
            expect(result.cleanupErrors.some(item => item.name === 'private-artifact-identity')).toBe(!renameBlocked);
            // Windows may prevent the rename because both private files are
            // open. POSIX performs the actual swap. Both enforce no overwrite.
            const location = renameBlocked ? output : retained;
            expect(JSON.parse(fs.readFileSync(path.join(location, 'result.json'))).status).toBe('failed');
            expect(JSON.parse(fs.readFileSync(path.join(location, 'trace.json'))).events).toEqual([]);
            expect(fs.readFileSync(path.join(victim, 'trace.json'), 'utf8')).toBe('UNRELATED TRACE');
            expect(fs.readFileSync(path.join(victim, 'result.json'), 'utf8')).toBe('UNRELATED RESULT');
        } finally {
            globalThis.fetch = previousFetch;
            if (redirected) fs.unlinkSync(output);
            fs.rmSync(container, { recursive: true, force: true });
        }
    }, 25_000);

    it('fixes the causal sequence before A saves, cold restarts before reconnect, and never interprets remote actions', () => {
        const phases = liveEditorPhases(),
            names = phases.map(item => item.name);
        expect(phases).toHaveLength(27);
        expect(new Set(names).size).toBe(phases.length);
        expect(names.indexOf('B-captures-base-and-local-draft-before-A')).toBeLessThan(
            names.indexOf('A-commits-remote-version')
        );
        expect(names.indexOf('A-cold-owned-profile-offline')).toBeLessThan(
            names.indexOf('A-reconnect-chain-exactly-once')
        );
        expect(names.indexOf('B-holds-delete-target-draft')).toBeLessThan(
            names.indexOf('A-public-deletes-remote-target')
        );
        expect(() => editorChanges('remote-arbitrary-command', runId)).toThrow('UNKNOWN_FIXED_CHANGE');
        expect(phases.filter(item => item.action === 'surfaces')).toHaveLength(4);
    });

    it('copies the reviewed retained-fd allocator byte-for-byte and preserves both original job bodies', () => {
        expect(
            crypto
                .createHash('sha256')
                // Git may materialize CRLF in a Windows worktree. The reviewed
                // Git blob is byte-identical after its canonical LF conversion.
                .update(fs.readFileSync(new URL('../../scripts/live-sync-qa-artifacts.mjs', import.meta.url), 'utf8').replace(/\r\n/g, '\n'))
                .digest('hex')
        ).toBe('b7e4fec5c8a7314e4eff38ea62dea37f4ad080227a56d70743f5a6a30d3a53e6');
        const workflow = fs
            .readFileSync(new URL('../../.github/workflows/browser-gates.yml', import.meta.url), 'utf8')
            .replace(/\r\n/g, '\n');
        const legacy = projectLegacyBrowserWorkflow(workflow);
        const nativeOnlyGuard = legacyBrowserGuard;
        expect(legacy.split(nativeOnlyGuard)).toHaveLength(2);
        const original = legacy
            .slice(legacy.indexOf('    browser:\n'), legacy.indexOf('\n    real-sync-qa:'))
            .replace(nativeOnlyGuard, '')
            .trimEnd();
        expect(crypto.createHash('sha256').update(original).digest('hex')).toBe(
            'a62d866ea25cf5506169892c265b14141c2b4ea1d19b1c84a77df02255316d96'
        );
        const sync = workflow
            .slice(workflow.indexOf('    real-sync-qa:'), workflow.indexOf('\n    real-editor-qa:'))
            .trimEnd();
        const editor = workflow.slice(workflow.indexOf('    real-editor-qa:'));
        expect(crypto.createHash('sha256').update(legacy.slice(legacy.indexOf('    real-sync-qa:'), legacy.indexOf('\n    real-editor-qa:')).trimEnd()).digest('hex')).toBe(
            'b82b1c386b994977a93ba794e02981fee33a9b25c4322997e9e1fda3083f16e9'
        );
        expect(sync.match(/secrets\.GYM_LIVE_QA_CREDENTIALS_JSON/g)).toHaveLength(1);
        expect(editor.match(/secrets\.GYM_LIVE_QA_CREDENTIALS_JSON/g)).toHaveLength(1);
        expect(editor).toContain(
            "github.event_name == 'workflow_dispatch' && inputs.real_editor_qa == true && github.ref == 'refs/heads/codex/roadmap-06-current'"
        );
        expect(editor).toContain('persist-credentials: false');
        expect(editor).toContain('if: always()');
        expect(editor).toContain('install-linux-browser-sandbox.mjs');
        expect(editor).not.toContain('--no-sandbox');
        const liveStart = editor.indexOf('- name: Run coordinated real editor acceptance role B');
        const liveEnd = editor.indexOf('- name: Upload opt-in real editor evidence');
        expect(editor.slice(0, liveStart)).not.toContain('secrets.');
        expect(editor.slice(liveEnd)).not.toContain('secrets.');
        expect(editor.slice(liveStart, liveEnd).match(/secrets\.GYM_LIVE_QA_CREDENTIALS_JSON/g)).toHaveLength(1);
    });

    it('returns exit 1 without credentials before starting an owned browser or network request', () => {
        const env = { ...process.env };
        delete env.GYM_LIVE_QA_CREDENTIALS_JSON;
        const child = spawnSync(
            process.execPath,
            [
                'scripts/live-editor-qa.mjs',
                '--live',
                '--role',
                process.platform === 'win32' ? 'A' : 'B',
                '--run-id',
                runId,
                '--expected-sha',
                sha,
            ],
            { cwd: checkout, env, encoding: 'utf8', timeout: 15_000 }
        );
        expect(child.status).toBe(1);
        expect(child.stderr).toContain('QA_CREDENTIALS_JSON_REQUIRED');
        expect(child.stdout).toBe('');
    });

    it('reserves private handles before an asynchronous transport failure and writes failed status after independent cleanups', async () => {
        const container = fs.mkdtempSync(path.join(os.tmpdir(), 'gym-editor-qa-test-'));
        const output = path.join(container, 'new-private');
        const originalFetch = globalThis.fetch;
        let transportCalls = 0;
        globalThis.fetch = async () => {
            transportCalls++;
            expect(fs.readdirSync(output).sort()).toEqual(['result.json', 'trace.json']);
            await new Promise(resolve => setTimeout(resolve, 25));
            throw new Error('synthetic-auth-transport-failure');
        };
        try {
            const result = await runEditorQa(
                { ...calendar, runId, sha, role: 'A', output },
                { primary: account },
                { release: { revision: 'v2.8.6' }, apiKey: 'synthetic-public-key' }
            );
            expect(result.status).toBe('failed');
            expect(result.primaryError).toBe('synthetic-auth-transport-failure');
            expect(transportCalls).toBe(1);
            expect(JSON.parse(fs.readFileSync(path.join(output, 'result.json'))).status).toBe('failed');
            expect(JSON.parse(fs.readFileSync(path.join(output, 'trace.json'))).cleanupErrors).toEqual(
                expect.any(Array)
            );
            await expect(
                runEditorQa(
                    { ...calendar, runId, sha, role: 'A', output },
                    { primary: account },
                    { release: { revision: 'v2.8.6' } }
                )
            ).rejects.toThrow();
            expect(transportCalls).toBe(1);
        } finally {
            globalThis.fetch = originalFetch;
            fs.rmSync(container, { recursive: true, force: true });
        }
    }, 25_000);
});

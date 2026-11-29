import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import {
    PROJECT,
    PRIMARY_UID,
    OTHER_UID,
    UUID,
    QaFirebase,
    QaCoordination,
    encode,
    documentData,
} from './live-sync-qa-protocol.mjs';
import { encodeBackupFields, validateBackupTimestamp } from '../js/utils/backup-codec.js';

export { PROJECT, PRIMARY_UID, OTHER_UID };
export const ROOT = `projects/${PROJECT}/databases/(default)/documents`;
const str = stringValue => ({ stringValue });
const int = integerValue => ({ integerValue: String(integerValue) });
const dbl = doubleValue => ({ doubleValue: String(doubleValue) });
const map = fields => ({ mapValue: { fields } });
const array = values => ({ arrayValue: { values } });
// Match the application's wire hash: JavaScript code-point key ordering, not
// locale-dependent ordering (which changes uppercase/underscore comparisons).
const canonicalWire = value =>
    JSON.stringify(value, (_key, item) =>
        item && typeof item === 'object' && !Array.isArray(item)
            ? Object.fromEntries(
                Object.keys(item)
                    .sort()
                    .map(key => [key, item[key]])
            )
            : item
    );
export const hash = value => crypto.createHash('sha256').update(canonicalWire(value)).digest('hex');
export const safeRaw = raw =>
    raw && {
        name: raw.name,
        fields: encodeBackupFields(raw.fields || {}),
        updateTime: validateBackupTimestamp(raw.updateTime),
        ...(raw.createTime ? { createTime: validateBackupTimestamp(raw.createTime) } : {}),
    };
export const rawId = raw => raw.name.slice(raw.name.lastIndexOf('/') + 1);
export const rawData = raw => raw && documentData(raw);
export const scalar = value => value?.stringValue ?? value?.integerValue ?? value?.doubleValue ?? null;
export const number = value => Number(scalar(value));
export const exercise = (raw, index = 0) => raw?.fields?.ejercicios?.arrayValue?.values?.[index]?.mapValue?.fields;
export const set = (raw, index = 0, position = 0) =>
    exercise(raw, index).sets.arrayValue.values[position].mapValue.fields;
export const sameRaw = (left, right) => hash(left) === hash(right);

export function verifyRoutineSeed(document, expected, expectedName) {
    assert(expected.createdAt instanceof Date && Number.isFinite(expected.createdAt.getTime()), 'EDITOR_QA_ROUTINE_TIMESTAMP_REQUIRED');
    assert.equal(document?.name, expectedName, 'EDITOR_QA_ROUTINE_OWNER_ID_MISMATCH');
    const stamp = document?.fields?.createdAt?.timestampValue;
    validateBackupTimestamp(stamp);
    assert.deepEqual(Object.keys(document.fields.createdAt), ['timestampValue'], 'EDITOR_QA_ROUTINE_TIMESTAMP_TYPE');
    assert(stamp.endsWith('Z'), 'EDITOR_QA_ROUTINE_TIMESTAMP_UTC_REQUIRED');
    const fraction = (stamp.split('.')[1] || '').replace('Z', '');
    assert.equal(BigInt(fraction.padEnd(9, '0')) % 1000000n, 0n, 'EDITOR_QA_ROUTINE_TIMESTAMP_PRECISION');
    assert.equal(Date.parse(stamp), expected.createdAt.getTime(), 'EDITOR_QA_ROUTINE_TIMESTAMP_CHANGED');
    const fields = encode(expected).mapValue.fields;
    assert.equal(hash({ ...document.fields, createdAt: fields.createdAt }), hash(fields), 'EDITOR_QA_ROUTINE_FIELDS_CHANGED');
    return { rawHash: hash(safeRaw(document)), requestedCreatedAt: expected.createdAt.toISOString(), storedCreatedAt: stamp };
}

export function fixturePlan(runId, calendar) {
    assert(UUID.test(runId), 'EDITOR_QA_UUID_REQUIRED');
    const routineId = `codex-live-editor-${runId}`;
    const suggestionRoutineId = `${routineId}-body`;
    const seedIds = ['deleted', 'legacy-0', 'legacy-1', 'legacy-2'].map(kind => `${routineId}-${kind}`);
    const bodyName = `QA Editor Pull ${runId}`,
        pressName = `QA Editor Press ${runId}`;
    return {
        runId,
        routineId,
        suggestionRoutineId,
        seedIds,
        mainId: seedIds[3],
        deletedId: seedIds[0],
        bodyName,
        pressName,
        routine: {
            createdAt: new Date(calendar.baseCalendarIso),
            name: `Codex Editor QA ${runId}`,
            exercises: [
                {
                    name: pressName,
                    type: 'strength',
                    sets: 1,
                    reps: '8',
                    rest: '00:30',
                    executionMode: 'two_hand',
                    loadType: 'external',
                },
            ],
            qaEditorRun: runId,
        },
        suggestionRoutine: {
            createdAt: new Date(calendar.baseCalendarIso),
            name: `Codex Editor Body ${runId}`,
            exercises: [
                {
                    name: bodyName,
                    type: 'strength',
                    sets: 1,
                    reps: '8',
                    rest: '00:30',
                    executionMode: 'two_hand',
                    loadType: 'bodyweight',
                },
            ],
            qaEditorRun: runId,
        },
        seeds: seedIds.map((id, index) => {
            const invalid = index === 0,
                load = invalid ? 5 : [0, 1, 3, 5][index];
            const date = new Date(Date.parse(calendar.currentCalendarIso) + (index + 1) * 1000)
                .toISOString()
                .replace('.000Z', '.123456789Z');
            const variant =
                index % 2
                    ? { load_type: str(' BODYWEIGHT ') }
                    : { tipoCarga: { nullValue: null }, loadType: str(' BODYWEIGHT ') };
            return {
                name: `${ROOT}/users/${PRIMARY_UID}/sesiones_entrenamiento/${id}`,
                fields: {
                    userId: str(PRIMARY_UID),
                    sessionId: str(id),
                    routineId: str(suggestionRoutineId),
                    qaEditorRun: str(runId),
                    nombreEntrenamiento: str(`Codex Editor QA ${runId} ${index}`),
                    notas: str('Original · ES/EN'),
                    fecha: { timestampValue: date },
                    pesoUsuario: invalid ? str('legacy-invalid') : dbl(72.5),
                    unknown: map({
                        int64: int('9223372036854775807'),
                        negativeZero: dbl('-0'),
                        nan: dbl('NaN'),
                        positiveInfinity: dbl('Infinity'),
                        negativeInfinity: dbl('-Infinity'),
                        bytes: { bytesValue: 'AAE=' },
                        reference: { referenceValue: `${ROOT}/users/${PRIMARY_UID}/qa_editor_runs/${runId}` },
                        timestamp: { timestampValue: date },
                        mapAlias: map({ original: str('Do not rename · ñ') }),
                    }),
                    ejercicios: array([
                        map({
                            name: str(invalid ? `QA Invalid Body ${runId}` : bodyName),
                            type: str('strength'),
                            ...variant,
                            executionMode: str('two_hand'),
                            objetivoDuracion: str('3 min goal'),
                            duracion: str('legacy 5 km'),
                            notasEjercicio: str('Original exercise'),
                            unknown: int('9007199254740993'),
                            sets: array([
                                map({
                                    peso: dbl(load),
                                    weight: dbl(load),
                                    reps: int(8),
                                    repeticiones: int(8),
                                    pesoTotal: dbl(invalid ? 77.5 : 72.5 + load),
                                    totalWeight: dbl(invalid ? 77.5 : 72.5 + load),
                                    total_load: dbl(invalid ? 77.5 : 72.5 + load),
                                    tiempoDescanso: str('01:30'),
                                    unknown: str('set unknown'),
                                }),
                            ]),
                        }),
                        map({
                            name: str(`QA Run ${runId}`),
                            type: str('cardio'),
                            objetivoDuracion: str('20 min goal'),
                            duration: str('legacy distance'),
                            unknown: str('untouched cardio'),
                        }),
                    ]),
                },
            };
        }),
        captures: [50.5, 51.5, 52.5].map((weight, index) => ({
            weight,
            reps: 8,
            calendarIso: new Date(Date.parse(calendar.currentCalendarIso) + (index + 11) * 1000).toISOString(),
        })),
    };
}

export function ownsFixture(raw, plan) {
    if (!raw || !raw.name.startsWith(`${ROOT}/users/${PRIMARY_UID}/sesiones_entrenamiento/`)) return false;
    return (
        [plan.routineId, plan.suggestionRoutineId].includes(raw.fields.routineId?.stringValue) &&
        (raw.fields.qaEditorRun?.stringValue === plan.runId ||
            exercise(raw)?.nombreEjercicio?.stringValue === plan.pressName)
    );
}

export function counterValue(raw) {
    assert(raw?.name === `${ROOT}/users/${PRIMARY_UID}/app_data/session_revision`, 'EDITOR_QA_COUNTER_OWNER');
    assert.deepEqual(Object.keys(raw.fields).sort(), ['lastSessionId', 'revision'], 'EDITOR_QA_COUNTER_SCHEMA');
    const value = raw.fields.revision?.integerValue;
    assert(
        typeof value === 'string' && /^\d+$/.test(value) && BigInt(value) < 2n ** 63n - 1n,
        'EDITOR_QA_COUNTER_REVISION'
    );
    assert(
        raw.fields.lastSessionId?.nullValue === null || typeof raw.fields.lastSessionId?.stringValue === 'string',
        'EDITOR_QA_COUNTER_LAST_ID'
    );
    validateBackupTimestamp(raw.updateTime);
    return BigInt(value);
}

export function createSeedWrites(raw, counter, plan) {
    assert(plan.seedIds.includes(rawId(raw)) && ownsFixture(raw, plan), 'EDITOR_QA_UNMARKED_SEED_DENIED');
    assert.deepEqual(
        raw,
        plan.seeds.find(item => item.name === raw.name),
        'EDITOR_QA_CHANGED_SEED_DENIED'
    );
    const next = counterValue(counter) + 1n,
        id = rawId(raw);
    return [
        { update: { name: raw.name, fields: encodeBackupFields(raw.fields) }, currentDocument: { exists: false } },
        {
            update: { name: counter.name, fields: { revision: int(next), lastSessionId: str(id) } },
            currentDocument: { updateTime: counter.updateTime },
        },
        {
            update: {
                name: `${ROOT}/users/${PRIMARY_UID}/session_mutations/${id}/receipts/create`,
                fields: {
                    sessionId: str(id),
                    kind: str('create'),
                    changed: { booleanValue: true },
                    revision: int(next),
                },
            },
            currentDocument: { exists: false },
        },
    ];
}

export function verifySeedAuthority(requested, stored) {
    stored = safeRaw(stored);
    assert.equal(stored.name, requested.name, 'EDITOR_QA_SEED_ID_CHANGED');
    const normalized = [];
    const timestampFields = (value, path = '$.fields') => {
        if (!value || typeof value !== 'object') return value;
        if (typeof value.timestampValue === 'string') {
            const original = validateBackupTimestamp(value.timestampValue);
            // Firestore documents microsecond storage precision: truncate only
            // beyond six digits. The returned raw document is the edit baseline.
            const timestampValue = original.replace(/\.(\d{6})\d{1,3}Z$/, '.$1Z');
            if (timestampValue !== original) normalized.push({ path, requested: original, stored: timestampValue });
            return { timestampValue };
        }
        return Array.isArray(value)
            ? value.map((item, index) => timestampFields(item, `${path}[${index}]`))
            : Object.fromEntries(
                Object.entries(value).map(([key, item]) => [key, timestampFields(item, `${path}.${key}`)])
            );
    };
    assert.equal(
        canonicalWire(stored.fields),
        canonicalWire(timestampFields(encodeBackupFields(requested.fields))),
        'EDITOR_QA_SEED_UNEXPECTED_NORMALIZATION'
    );
    assert(stored.createTime, 'EDITOR_QA_SEED_CREATE_TIME_REQUIRED');
    return {
        requestedHash: hash(requested.fields),
        storedHash: hash(stored.fields),
        timestampNormalization: normalized,
        typedAuthority: {
            negativeZero: stored.fields.unknown.mapValue.fields.negativeZero.doubleValue,
            int64: stored.fields.unknown.mapValue.fields.int64.integerValue,
            timestamp: stored.fields.unknown.mapValue.fields.timestamp.timestampValue,
        },
    };
}

export function verifyCreateReceipt(raw, id, revision) {
    assert.equal(
        raw?.name,
        `${ROOT}/users/${PRIMARY_UID}/session_mutations/${id}/receipts/create`,
        'EDITOR_QA_CREATE_RECEIPT_OWNER'
    );
    assert.deepEqual(
        Object.keys(raw.fields).sort(),
        ['changed', 'kind', 'revision', 'sessionId'],
        'EDITOR_QA_CREATE_RECEIPT_SCHEMA'
    );
    assert.equal(raw.fields.sessionId.stringValue, id);
    assert.equal(raw.fields.kind.stringValue, 'create');
    assert.equal(raw.fields.changed.booleanValue, true);
    assert.equal(raw.fields.revision.integerValue, String(revision));
    return { sessionId: id, revision: String(revision), hash: hash(safeRaw(raw)) };
}

export function verifyRawEdit(before, after, changes, { bodyweight = true, committed = true } = {}) {
    before = safeRaw(before);
    after = safeRaw(after);
    assert.equal(after.name, before.name, 'EDITOR_QA_ID_CHANGED');
    assert.equal(after.createTime, before.createTime, 'EDITOR_QA_CREATE_TIME_CHANGED');
    const expected = structuredClone(before.fields);
    for (const change of changes) {
        if (change.field === 'label' || change.field === 'notes') {
            expected[change.field === 'label' ? 'nombreEntrenamiento' : 'notas'] = str(change.value);
            continue;
        }
        const ex = expected.ejercicios.arrayValue.values[change.exerciseIndex].mapValue.fields;
        if (change.field === 'exerciseNotes') {
            ex.notasEjercicio = str(change.value);
            continue;
        }
        if (change.field === 'recordedDurationSeconds') {
            ex.duracionRegistradaSegundos = int(change.value);
            continue;
        }
        const row = ex.sets.arrayValue.values[change.setIndex].mapValue.fields;
        if (change.field === 'reps') {
            row.reps = int(change.value);
            if ('repeticiones' in row) row.repeticiones = int(change.value);
            continue;
        }
        assert.equal(change.field, 'weight', 'EDITOR_QA_ORACLE_PATH');
        const value = Math.round(Number(String(change.value).replace(',', '.')) * 10) / 10;
        row.peso = dbl(Object.is(value, -0) ? '-0' : value);
        if ('weight' in row) row.weight = { ...row.peso };
        if (bodyweight) {
            const saved = Number(scalar(expected.pesoUsuario ?? expected.userWeight));
            if (!Number.isFinite(saved) || saved <= 0) {
                for (const key of ['pesoTotal', 'totalWeight', 'total_load']) delete row[key];
            } else {
                const total = Math.round((saved + value) * 10) / 10;
                row.pesoTotal = dbl(total);
                for (const key of ['totalWeight', 'total_load']) if (key in row) row[key] = dbl(total);
            }
        }
    }
    assert.equal(canonicalWire(after.fields), canonicalWire(expected), 'EDITOR_QA_RAW_UNEXPECTED_CHANGE');
    if (committed) assert.notEqual(after.updateTime, before.updateTime, 'EDITOR_QA_EDIT_NOT_COMMITTED');
    else assert.equal(after.updateTime, before.updateTime, 'EDITOR_QA_PROJECTION_CHANGED_SERVER_TIME');
    return {
        beforeHash: hash(before),
        afterHash: hash(after),
        fieldsHash: hash(after.fields),
        identityDatePreserved: true,
        observation: committed ? 'server-committed' : 'local-projection-only',
    };
}

export function verifyEditReceipt(raw, entry, status) {
    const data = rawData(raw),
        payload = entry.descriptor.payload;
    assert(raw?.name === `${ROOT}/users/${PRIMARY_UID}/session_edits/${entry.id}`, 'EDITOR_QA_RECEIPT_OWNER');
    assert.deepEqual(
        Object.keys(data).sort(),
        [
            'afterHash',
            'baseUpdateTime',
            'intentHash',
            'kind',
            'operationId',
            'predecessorOperationId',
            'proof',
            'revision',
            'sessionId',
            'status',
        ].sort(),
        'EDITOR_QA_RECEIPT_SCHEMA'
    );
    assert.equal(data.sessionId, payload.sessionId);
    assert.equal(data.operationId, payload.operationId);
    assert.equal(data.kind, 'edit');
    assert.equal(data.status, status);
    assert.equal(data.intentHash, hash(payload), 'EDITOR_QA_RECEIPT_CHANGED_INTENT');
    assert.equal(data.predecessorOperationId, payload.predecessorOperationId);
    assert.equal(hash(data.proof), hash(status === 'applied' ? payload.proof : []), 'EDITOR_QA_RECEIPT_PROOF_CHANGED');
    assert(
        status === 'applied' ? /^[a-f0-9]{64}$/.test(data.afterHash) : data.afterHash === null,
        'EDITOR_QA_RECEIPT_AFTER_HASH'
    );
    if (!payload.predecessorOperationId) {
        assert.equal(data.baseUpdateTime, payload.baseline.updateTime, 'EDITOR_QA_RECEIPT_BASE_CHANGED');
    }
    const revision = raw.fields.revision?.integerValue;
    assert(typeof revision === 'string' && /^(0|[1-9]\d*)$/.test(revision), 'EDITOR_QA_RECEIPT_REVISION');
    validateBackupTimestamp(data.baseUpdateTime);
    return {
        operationId: entry.id,
        status,
        revision,
        afterHash: data.afterHash,
        baseUpdateTime: data.baseUpdateTime,
        hash: hash(safeRaw(raw)),
    };
}

export const sessionReadCeilings = Object.freeze({
    'dashboard.dailyHub': 1501,
    'dashboard.dailyHubLatestWorkout': 1,
    'history.pageFetch': 11,
    'history.sessionDetail': 1,
    'calendar.minimumBound': 10,
    'calendar.monthlyActivity': 1501,
    'progress.sessionHistoryFallback': 301,
    'exerciseCache.buildFromHistory': 200,
    'exerciseCache.verifyIntegrity': 10,
});
const sessionLabels = new Set(Object.keys(sessionReadCeilings));
export function telemetryDelta(before, after) {
    assert.equal(after.sessionStartedAt, before.sessionStartedAt, 'EDITOR_QA_TELEMETRY_EPOCH_CHANGED');
    const reads = after.reads - before.reads,
        writes = after.writes - before.writes;
    assert(reads >= 0 && writes >= 0, 'EDITOR_QA_TELEMETRY_RESET');
    const rows = after.operations;
    let prefix;
    for (let count = 0; count <= rows.length; count++) {
        const candidate = rows.slice(0, count);
        if (
            candidate.filter(row => row.type === 'read').reduce((sum, row) => sum + row.count, 0) !== reads ||
            candidate.filter(row => row.type === 'write').reduce((sum, row) => sum + row.count, 0) !== writes
        ) {
            continue;
        }
        const retained = rows.slice(count),
            previous = before.operations.slice(0, retained.length);
        if (hash(retained) === hash(previous)) {
            prefix = candidate;
            break;
        }
    }
    assert(prefix, 'EDITOR_QA_TELEMETRY_WINDOW_INCOMPLETE');
    const byLabel = {};
    for (const row of prefix) {
        assert(
            ['read', 'write'].includes(row.type) && Number.isSafeInteger(row.count) && row.count > 0,
            'EDITOR_QA_INVALID_TELEMETRY'
        );
        if (row.type === 'read' && sessionLabels.has(row.operation)) {
            assert(row.count <= sessionReadCeilings[row.operation], 'EDITOR_QA_SESSION_READ_CEILING');
        }
        const key = `${row.type}:${row.operation}`,
            item = (byLabel[key] ||= { events: 0, documents: 0 });
        item.events++;
        item.documents += row.count;
    }
    return {
        reads,
        writes,
        byLabel,
        sessionEvents: prefix.filter(row => row.type === 'read' && sessionLabels.has(row.operation)).length,
        sessionDocuments: prefix
            .filter(row => row.type === 'read' && sessionLabels.has(row.operation))
            .reduce((sum, row) => sum + row.count, 0),
        measurement: 'application telemetry events/documents; not billing',
    };
}

export function assertWarmBudget(delta) {
    assert.equal(delta.sessionEvents, 0, 'EDITOR_QA_WARM_SESSION_QUERY_BUDGET');
    assert.equal(delta.sessionDocuments, 0, 'EDITOR_QA_WARM_SESSION_DOCUMENT_BUDGET');
    return delta;
}

export function coordinationPhase(record) {
    const pick = (source, keys) =>
        Object.fromEntries(keys.filter(key => source?.[key] !== undefined).map(key => [key, source[key]]));
    const result = {
        action: pick(record.action, [
            'standby',
            'operation',
            'operations',
            'serverChanges',
            'captures',
            'receipts',
            'baseHash',
            'baseUpdateTime',
            'draftHash',
            'sessionId',
            'deletedId',
        ]),
        ui: pick(record.ui, [
            'owner',
            'online',
            'revision',
            'controller',
            'visiblePending',
            'conflicts',
            'verified',
            'staged',
            'unknown',
            'pendingAcks',
            'monthCount',
            'weekly',
        ]),
        frozenHash: record.frozenHash,
        privateEvidenceHash: hash(record),
    };
    // All full details/telemetry/raw copies stay in the retained private files.
    // The shared control document only carries fixed dependency metadata.
    assert(Buffer.byteLength(canonicalWire(result), 'utf8') <= 4096, 'EDITOR_QA_COORDINATION_PHASE_TOO_LARGE');
    return result;
}

export class EditorApi extends QaFirebase {
    constructor(options) {
        super(options);
        this.control = `users/${PRIMARY_UID}/qa_editor_runs/${this.runId}`;
        this.plan = options.plan;
        this.metrics = { requests: 0, documentsObserved: 0 };
    }
    async call(method, resource, { body, query = {}, allowMissing = false } = {}) {
        assert(this.token, 'EDITOR_QA_AUTH_REQUIRED');
        const root = `https://firestore.googleapis.com/v1/${ROOT}`;
        const url = new URL(
            resource === ':commit'
                ? root + ':commit'
                : root + '/' + resource.split('/').map(encodeURIComponent).join('/')
        );
        for (const [key, value] of Object.entries(query)) url.searchParams.set(key, value);
        this.metrics.requests++;
        const response = await this.fetch(url, {
            method,
            signal: AbortSignal.any([this.signal, AbortSignal.timeout(20_000)]),
            redirect: 'error',
            cache: 'no-store',
            headers: { Authorization: `Bearer ${this.token}`, ...(body ? { 'Content-Type': 'application/json' } : {}) },
            ...(body ? { body: JSON.stringify(body) } : {}),
        });
        if (response.status === 404 && allowMissing) return null;
        if (!response.ok) {
            throw Object.assign(new Error(`EDITOR_QA_HTTP_${response.status}`), { status: response.status });
        }
        if (method === 'DELETE') return null;
        const value = await response.json();
        if (method === 'GET') {
            this.metrics.documentsObserved += Array.isArray(value.documents)
                ? value.documents.length
                : value.fields
                    ? 1
                    : 0;
        }
        return value;
    }
    async request(method, resource, { data, query = {}, allowMissing = false } = {}) {
        assert(
            ['GET', 'PATCH', 'DELETE'].includes(method) &&
                !resource.includes('..') &&
                !resource.includes('?') &&
                !resource.includes('#'),
            'EDITOR_QA_RESOURCE_DENIED'
        );
        if (method === 'GET') {
            assert(
                ['runtime_config/sync_protocol', 'runtime_config/saved_edit_protocol'].includes(resource) ||
                    resource.startsWith(`users/${this.account.uid}/`),
                'EDITOR_QA_FOREIGN_READ_DENIED'
            );
        } else {
            assert.equal(this.account.uid, PRIMARY_UID, 'EDITOR_QA_FOREIGN_WRITE_DENIED');
            const routineData =
                resource === `users/${PRIMARY_UID}/routines/${this.plan.routineId}`
                    ? this.plan.routine
                    : resource === `users/${PRIMARY_UID}/routines/${this.plan.suggestionRoutineId}`
                        ? this.plan.suggestionRoutine
                        : null;
            const routine = !!routineData;
            assert(resource === this.control || routine, 'EDITOR_QA_DIRECT_APP_WRITE_DENIED');
            assert(
                resource === this.control
                    ? method === 'PATCH'
                    : method === 'PATCH'
                        ? query['currentDocument.exists'] === 'false' && hash(data) === hash(routineData)
                            && data.createdAt instanceof Date && Number.isFinite(data.createdAt.getTime())
                            && data.createdAt.getTime() === routineData.createdAt.getTime()
                        : !!query['currentDocument.updateTime'],
                'EDITOR_QA_CREATE_ONLY_OR_CAS_REQUIRED'
            );
        }
        return this.call(method, resource, {
            query,
            allowMissing,
            ...(data ? { body: { fields: encode(data).mapValue.fields } } : {}),
        });
    }
    get(resource, allowMissing = false) {
        return this.request('GET', resource, { allowMissing });
    }
    owned(tail, allowMissing = false) {
        return this.get(`users/${this.account.uid}/${tail}`, allowMissing);
    }
    async session(id, allowMissing = false) {
        return safeRaw(await this.owned(`sesiones_entrenamiento/${id}`, allowMissing));
    }
    async sessions() {
        const result = [];
        const seenTokens = new Set();
        let token,
            pages = 0;
        do {
            assert(++pages <= 30, 'EDITOR_QA_LIST_PAGE_LIMIT');
            const page = await this.request('GET', `users/${this.account.uid}/sesiones_entrenamiento`, {
                query: { pageSize: 100, ...(token ? { pageToken: token } : {}) },
            });
            for (const raw of page.documents || []) {
                assert(
                    raw.name.startsWith(`${ROOT}/users/${this.account.uid}/sesiones_entrenamiento/`),
                    'EDITOR_QA_FOREIGN_LIST_ROW'
                );
                result.push(safeRaw(raw));
            }
            assert(
                result.length <= 2000 && (!page.nextPageToken || page.nextPageToken !== token),
                'EDITOR_QA_LIST_NOT_BOUNDED'
            );
            token = page.nextPageToken;
            assert(token === undefined || typeof token === 'string', 'EDITOR_QA_LIST_TOKEN_TYPE');
            if (token) {
                assert(!seenTokens.has(token), 'EDITOR_QA_LIST_REPEATED_TOKEN');
                seenTokens.add(token);
            }
        } while (token);
        assert.equal(new Set(result.map(rawId)).size, result.length, 'EDITOR_QA_DUPLICATE_SERVER_ID');
        return result.sort((a, b) => a.name.localeCompare(b.name));
    }
    async stableSessions() {
        let before = await this.sessions();
        for (let attempt = 0; attempt < 2; attempt++) {
            const after = await this.sessions();
            if (sameRaw(before, after)) return after;
            before = after;
        }
        throw new Error('EDITOR_QA_UNSTABLE_ENUMERATION');
    }
    async seed(raw, counter) {
        assert.equal(this.account.uid, PRIMARY_UID, 'EDITOR_QA_FOREIGN_SEED_DENIED');
        const writes = createSeedWrites(raw, counter, this.plan);
        const response = await this.call('POST', ':commit', { body: { writes } });
        assert.equal(response.writeResults?.length, 3, 'EDITOR_QA_SEED_ACK_INVALID');
        return this.session(rawId(raw));
    }
}

export class EditorCoordination extends QaCoordination {
    constructor(api, options) {
        super(api, options);
        this.resource = api.control;
    }
}

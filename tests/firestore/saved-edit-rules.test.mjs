import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { after, before, beforeEach, test } from 'node:test';
import { initializeTestEnvironment, assertFails } from '@firebase/rules-unit-testing';
import { doc, setDoc, deleteDoc, collection, query, orderBy, getDocs } from 'firebase/firestore';
import { createMockUserToken } from '@firebase/util';
import { fixturePlan, PRIMARY_UID } from '../../scripts/live-editor-qa-protocol.mjs';
import { createSavedWorkoutRepository } from '../../js/utils/saved-workout-repository.js';
import { createEditPayload, projectEdit, encodeEditDocument, editHash } from '../../js/utils/saved-workout-wire.js';

const projectId = 'demo-gym-sync';
const root = `projects/${projectId}/databases/(default)/documents`;
const baseTime = '2026-11-20T10:00:00.123456Z';
const id = suffix => `edit-operation-${suffix.padEnd(25, '0')}`;
const str = stringValue => ({ stringValue });
const map = fields => ({ mapValue: { fields } });
const arr = values => ({ arrayValue: { values } });
const fields = () => ({
    nombreEntrenamiento: str('Original'),
    fecha: { timestampValue: baseTime },
    userId: str('alice'),
    routineId: str('original-routine'),
    pesoUsuario: str('72,5'),
    unknown: map({
        exact: { integerValue: '9223372036854775807' },
        negativeZero: { doubleValue: '-0' },
        fraction: { timestampValue: '2026-11-20T10:00:00.123456789Z' },
        nan: { doubleValue: 'NaN' },
        bytes: { bytesValue: 'AAE=' },
        reference: { referenceValue: `${root}/users/alice/routines/a` },
    }),
    ejercicios: arr(
        Array.from({ length: 20 }, (_, exerciseIndex) =>
            map({
                nombre: str(`Exercise ${exerciseIndex}`),
                tipoCarga: str('bodyweight'),
                modoEjecucion: str('strength'),
                objetivoDuracion: str('20 minutes'),
                duracion: str('5 km'),
                unknown: str('preserved'),
                sets: arr(
                    Array.from({ length: 20 }, () =>
                        map({
                            peso: { doubleValue: '5' },
                            weight: { doubleValue: '5' },
                            pesoTotal: { doubleValue: '77.5' },
                            reps: { integerValue: '8' },
                            repeticiones: { integerValue: '8' },
                            tiempoDescanso: { integerValue: '90' },
                            unknown: str('set preserved'),
                        })
                    )
                ),
            })
        )
    ),
});
let environment;
let host;
before(async () => {
    host = process.env.FIRESTORE_EMULATOR_HOST;
    assert.match(host || '', /^127\.0\.0\.1:\d+$/);
    environment = await initializeTestEnvironment({
        projectId,
        firestore: { rules: await readFile(new URL('../../firestore.rules', import.meta.url), 'utf8') },
    });
});
after(async () => environment?.cleanup());
const scope = uid => ({
    uid,
    assertCurrent() {},
    getIdToken: async () => createMockUserToken({ sub: uid, user_id: uid }, projectId),
});
const localFetch = (url, options) => {
    const parsed = new URL(url);
    assert.equal(parsed.origin, 'https://firestore.googleapis.com');
    return fetch(`http://${host}${parsed.pathname}`, options);
};
const repository = fetchImpl => createSavedWorkoutRepository({ projectId, fetchImpl: fetchImpl || localFetch });
async function adminWrite(tail, value) {
    const response = await fetch(`http://${host}/v1/${root}/${tail}`, {
        method: 'PATCH',
        headers: { Authorization: 'Bearer owner', 'Content-Type': 'application/json' },
        body: JSON.stringify({ fields: value }),
    });
    assert.equal(response.status, 200, await response.text());
}
beforeEach(async () => {
    await environment.clearFirestore();
    await adminWrite('runtime_config/saved_edit_protocol', {
        version: { integerValue: '1' },
        epoch: str('gym-saved-edit-v1'),
    });
    await adminWrite('runtime_config/sync_protocol', { version: { integerValue: '1' }, epoch: str('test') });
    await adminWrite('users/alice/app_data/sync_protocol', { version: { integerValue: '1' }, epoch: str('test') });
    await adminWrite('users/alice/app_data/session_revision', {
        revision: { integerValue: '0' },
        lastSessionId: { nullValue: null },
    });
    await adminWrite('users/alice/sesiones_entrenamiento/s1', fields());
});
async function payload(changes, operation = 'a') {
    const baseline = await repository().read(scope('alice'), 's1');
    return createEditPayload(baseline, { userId: 'alice', sessionId: 's1', operationId: id(operation), changes });
}
const label = value => [{ field: 'label', value }];

test('end-user REST atomic edit keeps raw types, identity, date, goals and all unedited array positions', async () => {
    const repo = repository();
    const owner = scope('alice');
    const before = await repo.read(owner, 's1');
    const changes = [
        { field: 'label', value: 'Edited' },
        { field: 'notes', value: 'Session notes' },
        { field: 'weight', exerciseIndex: 10, setIndex: 10, value: '-2,5' },
        { field: 'reps', exerciseIndex: 10, setIndex: 10, value: '9' },
        { field: 'exerciseNotes', exerciseIndex: 10, value: 'Edited exercise' },
        { field: 'recordedDurationSeconds', exerciseIndex: 10, value: '180' },
    ];
    const intent = await payload(changes);
    const result = await repo.commit(owner, intent);
    assert.equal(result.status, 'applied');
    const after = await repo.read(owner, 's1');
    assert.deepEqual(encodeEditDocument(after).fields, encodeEditDocument(projectEdit(intent)).fields);
    assert.equal(after.name, before.name);
    assert.deepEqual(after.fields.fecha, before.fields.fecha);
    // This emulator normalizes an initial REST -0 seed to +0. Preserve exactly
    // what its read returned; the independent wire/browser fixtures also test
    // a genuine -0 baseline through durable JSON and the actual POST body.
    assert.equal(
        Object.is(
            after.fields.unknown.mapValue.fields.negativeZero.doubleValue,
            before.fields.unknown.mapValue.fields.negativeZero.doubleValue
        ),
        true
    );
    assert.equal(after.fields.unknown.mapValue.fields.exact.integerValue, '9223372036854775807');
    assert.equal(
        after.fields.ejercicios.arrayValue.values[10].mapValue.fields.sets.arrayValue.values[10].mapValue.fields
            .pesoTotal.doubleValue,
        70
    );
    assert.equal(result.receipt.fields.revision.integerValue, '1');
});

test('one user save atomically changes 400 sets in a 20-by-20 workout inside the real engine budget', async () => {
    const changes = Array.from({ length: 20 }, (_, exerciseIndex) =>
        Array.from({ length: 20 }, (_, setIndex) => ({ field: 'reps', exerciseIndex, setIndex, value: '10' }))
    ).flat();
    const intent = await payload(changes);
    let posts = 0;
    const repo = repository((url, options) => {
        if (options.method === 'POST') posts++;
        return localFetch(url, options);
    });
    assert.equal((await repo.commit(scope('alice'), intent)).status, 'applied');
    assert.equal(posts, 1);
    const after = await repository().read(scope('alice'), 's1');
    assert.deepEqual(encodeEditDocument(after).fields, encodeEditDocument(projectEdit(intent)).fields);
});

for (const validBodyweight of [true, false]) {
    test(`legacy load aliases round-trip one atomic edit with ${validBodyweight ? 'synchronized' : 'removed'} derived aliases`, async () => {
        const legacy = fields();
        legacy.pesoUsuario = str(validBodyweight ? '72,5' : 'unverifiable legacy bodyweight');
        const exercise = legacy.ejercicios.arrayValue.values[0].mapValue.fields;
        exercise.load_type = str(' BODYWEIGHT ');
        delete exercise.tipoCarga;
        const set = exercise.sets.arrayValue.values[0].mapValue.fields;
        set.totalWeight = { doubleValue: '77.5' };
        set.total_load = { doubleValue: '77.5' };
        set.customTotal = { integerValue: '9007199254740993' };
        await adminWrite('users/alice/sesiones_entrenamiento/s1', legacy);
        const owner = scope('alice');
        const repo = repository();
        const before = await repo.read(owner, 's1');
        const intent = await payload([{ field: 'weight', exerciseIndex: 0, setIndex: 0, value: '-2,5' }]);
        assert.equal((await repo.commit(owner, intent)).status, 'applied');
        const after = await repo.read(owner, 's1');
        const changed = after.fields.ejercicios.arrayValue.values[0].mapValue.fields;
        const changedSet = changed.sets.arrayValue.values[0].mapValue.fields;
        assert.equal(changed.load_type.stringValue, ' BODYWEIGHT ');
        assert.equal(Object.hasOwn(changed, 'tipoCarga'), false);
        for (const alias of ['pesoTotal', 'totalWeight', 'total_load']) {
            if (validBodyweight) assert.equal(changedSet[alias].doubleValue, 70);
            else assert.equal(Object.hasOwn(changedSet, alias), false);
        }
        assert.equal(changedSet.customTotal.integerValue, '9007199254740993');
        assert.deepEqual(after.fields.unknown, before.fields.unknown);
        assert.deepEqual(encodeEditDocument(after).fields, encodeEditDocument(projectEdit(intent)).fields);
    });
}

test('a single allowed set edit passes independently of the unchanged raw array size', async () => {
    const intent = await payload([{ field: 'reps', exerciseIndex: 10, setIndex: 10, value: '10' }]);
    assert.equal((await repository().commit(scope('alice'), intent)).status, 'applied');
});

test('lost acknowledgement replays one immutable receipt without incrementing twice', async () => {
    let loseReply = true;
    let posts = 0;
    const repo = repository(async (url, options) => {
        const response = await localFetch(url, options);
        if (options.method === 'POST') {
            posts++;
            if (loseReply && response.ok) {
                loseReply = false;
                throw new Error('Synthetic acknowledgement lost');
            }
        }
        return response;
    });
    const intent = await payload(label('Acknowledged later'));
    await assert.rejects(repo.commit(scope('alice'), intent), /acknowledgement lost/);
    assert.equal((await repo.commit(scope('alice'), intent)).replayed, true);
    assert.equal(posts, 1);
    const counter = await localFetch(
        `https://firestore.googleapis.com/v1/${root}/users/alice/app_data/session_revision`,
        { headers: { Authorization: `Bearer ${await scope('alice').getIdToken()}` } }
    );
    assert.equal((await counter.json()).fields.revision.integerValue, '1');
    const different = await payload(label('Different'), 'a');
    await assert.rejects(repo.commit(scope('alice'), different), /reused/);
});

test('two simultaneous edits have one winner and an immutable conflict, preserving the losing draft', async () => {
    const first = await payload(label('First'), 'first');
    const second = await payload(label('Second'), 'second');
    const original = JSON.stringify([first, second]);
    const results = await Promise.all([
        repository().commit(scope('alice'), first),
        repository().commit(scope('alice'), second),
    ]);
    assert.deepEqual(results.map(item => item.status).sort(), ['applied', 'conflict']);
    assert.equal(JSON.stringify([first, second]), original);
    const rejected = results.findIndex(item => item.status === 'conflict');
    assert.equal((await repository().commit(scope('alice'), [first, second][rejected])).status, 'conflict');
});

test('different-session counter contention retries the same intents and both atomic edits apply', async () => {
    await adminWrite('users/alice/sesiones_entrenamiento/s2', fields());
    const repo = repository();
    const owner = scope('alice');
    const intents = await Promise.all(
        ['s1', 's2'].map(async (sessionId, index) =>
            createEditPayload(await repo.read(owner, sessionId), {
                userId: 'alice',
                sessionId,
                operationId: id(`counter-race-${index}`),
                changes: label(`Session ${index}`),
            })
        )
    );
    const results = await Promise.all(intents.map(intent => repo.commit(owner, intent)));
    assert.deepEqual(
        results.map(result => result.status),
        ['applied', 'applied']
    );
    assert.deepEqual(results.map(result => result.receipt.fields.revision.integerValue).sort(), ['1', '2']);
    for (let index = 0; index < 2; index++) {
        assert.equal(
            (await repo.read(owner, `s${index + 1}`)).fields.nombreEntrenamiento.stringValue,
            `Session ${index}`
        );
    }
});

test('explicit predecessor chains anticipated local fields against the exact acknowledged head', async () => {
    const first = await payload(label('Offline A'), 'parent');
    const second = createEditPayload(projectEdit(first), {
        userId: 'alice',
        sessionId: 's1',
        operationId: id('child'),
        predecessorOperationId: first.operationId,
        changes: [{ field: 'notes', value: 'Offline B' }],
    });
    const repo = repository();
    await assert.rejects(repo.commit(scope('alice'), second), error => error.code === 'saved-edit/waiting');
    await repo.commit(scope('alice'), first);
    assert.equal((await repo.commit(scope('alice'), second)).status, 'applied');
    const final = await repo.read(scope('alice'), 's1');
    assert.equal(final.fields.nombreEntrenamiento.stringValue, 'Offline A');
    assert.equal(final.fields.notas.stringValue, 'Offline B');
    assert.equal((await repo.readReceipt(scope('alice'), 's1', second.operationId)).fields.revision.integerValue, '2');
});

test('remote deletion is fenced, never recreated, and fresh conflict resolution uses a new ID', async () => {
    const intent = await payload(label('Retained draft'));
    await environment.withSecurityRulesDisabled(context =>
        deleteDoc(doc(context.firestore(), 'users/alice/sesiones_entrenamiento/s1'))
    );
    assert.equal((await repository().commit(scope('alice'), intent)).status, 'deleted');
    assert.equal(await repository().read(scope('alice'), 's1'), null);
    assert.equal((await repository().commit(scope('alice'), intent)).status, 'deleted');
});

test('owner and deployment checks fail closed before any write', async () => {
    const intent = await payload(label('Forbidden'));
    let posts = 0;
    const repo = repository((url, options) => {
        if (options.method === 'POST') posts++;
        return localFetch(url, options);
    });
    await assert.rejects(repo.commit(scope('bob'), intent), /different owner/);
    await environment.withSecurityRulesDisabled(context =>
        deleteDoc(doc(context.firestore(), 'runtime_config/saved_edit_protocol'))
    );
    await assert.rejects(repo.commit(scope('alice'), intent), /verified server protocol/);
    assert.equal(posts, 0);
});

test('rules reject top-level identity/date/routine, unknown and exercise count tampering atomically', async () => {
    const changes = [
        document => {
            document.fields.fecha = { timestampValue: '2026-11-21T00:00:00Z' };
        },
        document => {
            document.fields.userId = str('bob');
        },
        document => {
            document.fields.routineId = str('other');
        },
        document => {
            delete document.fields.unknown;
        },
        document => {
            document.fields.ejercicios.arrayValue.values.pop();
        },
    ];
    for (let index = 0; index < changes.length; index++) {
        const intent = await payload([{ field: 'reps', exerciseIndex: 0, setIndex: 0, value: '9' }], `tamper${index}`);
        const repo = repository((url, options) => {
            if (options.method === 'POST') {
                const body = JSON.parse(options.body);
                changes[index](body.writes[0].update);
                // Include all altered top-level paths, so the test is an actual
                // malicious replacement rather than an ignored update mask.
                delete body.writes[0].updateMask;
                options = { ...options, body: JSON.stringify(body) };
            }
            return localFetch(url, options);
        });
        await assert.rejects(repo.commit(scope('alice'), intent), error => error.status === 403, `tamper ${index}`);
        assert.equal(await repository().readReceipt(scope('alice'), 's1', intent.operationId), null);
    }
});

test('ledger/head cannot be changed, deleted, nested-bypassed or written for another owner', async () => {
    const intent = await payload(label('Immutable'));
    await repository().commit(scope('alice'), intent);
    const alice = environment.authenticatedContext('alice').firestore();
    const bob = environment.authenticatedContext('bob').firestore();
    for (const db of [alice, bob]) {
        for (const tail of [`session_edits/${intent.operationId}`, `session_edit_heads/s1`]) {
            await assertFails(setDoc(doc(db, `users/alice/${tail}`), { arbitrary: true }));
            await assertFails(deleteDoc(doc(db, `users/alice/${tail}`)));
            await assertFails(setDoc(doc(db, `users/alice/${tail}/nested/bypass`), { arbitrary: true }));
        }
    }
    assert.match(await editHash(intent), /^[a-f0-9]{64}$/);
});

test('real editor QA routine fixtures are discoverable by the application createdAt query', async () => {
    const plan = fixturePlan('23f19b4c-5b27-452e-a09d-1e9c20b7df82', {
        baseCalendarIso: '2026-12-25T12:00:00.000Z', currentCalendarIso: '2027-01-01T12:00:00.000Z',
    });
    const db = environment.authenticatedContext(PRIMARY_UID).firestore();
    const routines = collection(db, 'users', PRIMARY_UID, 'routines');
    await setDoc(doc(routines, plan.routineId), plan.routine);
    await setDoc(doc(routines, plan.suggestionRoutineId), plan.suggestionRoutine);
    const missing = { ...plan.routine };
    delete missing.createdAt;
    await setDoc(doc(routines, 'explicit-missing-created-at-control'), missing);
    const selected = await getDocs(query(routines, orderBy('createdAt', 'asc')));
    assert.deepEqual(selected.docs.map(row => row.id).sort(), [plan.routineId, plan.suggestionRoutineId].sort());
    for (const row of selected.docs) assert.equal(row.data().createdAt.toMillis(), plan.routine.createdAt.getTime());
});

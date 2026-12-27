import { mkdir, writeFile } from 'node:fs/promises';
import { encodeBackupFields, decodeBackupFields } from '../js/utils/backup-codec.js';
import { createEditPayload, editHash, projectEdit } from '../js/utils/saved-workout-wire.js';
import { computeWeeklyConsistencyMetrics } from '../js/utils/weekly-consistency.js';

process.env.TZ = 'UTC';
const values = [
    '{"zero":{"doubleValue":-0},"large":{"doubleValue":1e23},"tiny":{"doubleValue":5e-324},"maxInt":{"integerValue":"9223372036854775807"},"time":{"timestampValue":"2026-12-20T10:11:12.123456789Z"}}',
    '{"unknown":{"mapValue":{"fields":{"2":{"stringValue":"two"},"10":{"stringValue":"ten"},"01":{"stringValue":"zero-one"},"4294967294":{"booleanValue":true},"4294967295":{"nullValue":null},"__proto__":{"stringValue":"retained"}}}},"special":{"doubleValue":"NaN"},"literal":{"stringValue":"\\u0000é\\n東京"}}',
    '{"geo":{"geoPointValue":{"longitude":-0.0,"latitude":45.12345}},"array":{"arrayValue":{"values":[{"referenceValue":"projects/test/databases/(default)/documents/a/literal%2Fid"},{"bytesValue":"SGVsbG8"},{"doubleValue":"-Infinity"},{"mapValue":{}}]}}}',
];
const fields = {
    userId: { stringValue: 'owner' }, sessionId: { stringValue: 'session-1' },
    fecha: { timestampValue: '2026-12-19T11:12:13.123456Z' }, routineId: { stringValue: 'routine-1' },
    nombreEntrenamiento: { stringValue: 'Original' }, pesoUsuario: { doubleValue: 70.25 },
    unknown: JSON.parse(values[1]).unknown,
    ejercicios: { arrayValue: { values: [{ mapValue: { fields: {
        nombreEjercicio: { stringValue: 'Sentadilla' }, tipoEjercicio: { stringValue: 'strength' },
        modoEjecucion: { stringValue: 'two_hand' }, tipoCarga: { stringValue: 'bodyweight' },
        objetivoSets: { integerValue: '3' }, objetivoReps: { stringValue: '8-12' },
        sets: { arrayValue: { values: [{ mapValue: { fields: {
            peso: { doubleValue: 10.25 }, weight: { stringValue: '10,25' }, reps: { integerValue: '8' }, repeticiones: { stringValue: '8' },
            pesoTotal: { doubleValue: 80.5 }, tiempoDescanso: { stringValue: '01:30' }, unknownSet: { integerValue: '9223372036854775806' },
        } } }] } },
    } } }] } },
};
const document = { name: 'projects/test/databases/(default)/documents/users/owner/sesiones_entrenamiento/session-1', fields,
    updateTime: '2026-12-20T10:11:12.123456789Z', createTime: '2026-12-19T10:11:12Z' };
const edits = [];
for (const changes of [
    [{ field: 'label', value: 'Corregido' }, { field: 'notes', value: '  nota conservada\n' }],
    [{ field: 'weight', exerciseIndex: 0, setIndex: 0, value: '-12,25' }, { field: 'reps', exerciseIndex: 0, setIndex: 0, value: '10' }],
    [{ field: 'exerciseNotes', exerciseIndex: 0, value: 'Técnica' }, { field: 'recordedDurationSeconds', exerciseIndex: 0, value: '90' }],
]) {
    const payload = createEditPayload(document, { userId: 'owner', sessionId: 'session-1', operationId: 'edit-operation-00000000000001', changes });
    edits.push({ document: { ...document, fields: encodeBackupFields(document.fields) }, changes, payload,
        intentHash: await editHash(payload), projectedFields: encodeBackupFields(projectEdit(payload).fields), afterHash: await editHash(encodeBackupFields(projectEdit(payload).fields)) });
}
const weekly = [];
for (const input of [
    { now: '2026-12-23T12:00:00Z', weeklyTargetSessions: 3, dates: ['2026-12-21T10:00:00Z', '2026-12-21T15:00:00Z', '2026-12-22T10:00:00Z'] },
    { now: '2026-12-23T12:00:00Z', weeklyTargetSessions: 3, dates: ['2026-12-14T10:00:00Z', '2026-12-15T10:00:00Z', '2026-12-16T10:00:00Z', '2026-12-21T10:00:00Z'] },
    { now: '2026-12-23T12:00:00Z', weeklyTargetSessions: 2, weeklyTargetsByWeek: { '2026-12-14': { targetSessions: 2 } }, weeklyOutcomesByWeek: { '2026-12-14': { sessionCount: 2, activeDays: 1, met: true } }, dates: [] },
]) {
    const sessions = input.dates.map((date, index) => ({ id: `session-${index}`, fecha: new Date(date) }));
    const expected = computeWeeklyConsistencyMetrics({ ...input, now: new Date(input.now), sessions });
    weekly.push({ input, expected });
}
const invalid = [
    { booleanValue: 'true' }, { integerValue: '9223372036854775808' }, { timestampValue: '0000-01-01T00:00:00Z' },
    { timestampValue: '2026-01-01T23:59:60Z' }, { bytesValue: '!' }, { referenceValue: 'users/foreign' },
    { doubleValue: '1e-9999' }, { arrayValue: { unknown: [] } },
];
for (const value of invalid) {
    let rejected = false;
    try { encodeBackupFields({ field: value }); } catch { rejected = true; }
    if (!rejected) throw new Error('Invalid-value oracle did not reject fixture');
}
const result = { source: 'accepted-web-contracts', values: await Promise.all(values.map(async inputJson => {
    const encoded = encodeBackupFields(JSON.parse(inputJson));
    decodeBackupFields(encoded);
    return { inputJson, encoded, hash: await editHash(encoded) };
})), edits, weekly, invalid };
const directory = new URL('../android/app/src/test/resources/', import.meta.url);
await mkdir(directory, { recursive: true });
await writeFile(new URL('web-contracts.json', directory), `${JSON.stringify(result, null, 2)}\n`);
process.stdout.write('Android fixtures generated from the existing web implementations.\n');

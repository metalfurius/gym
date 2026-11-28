import { sessionProofCodec, sealSessionIntent, hashSessionProof } from '../../scripts/live-sync-qa-session-proof.mjs';
import { PRIMARY_UID } from '../../scripts/live-sync-qa-protocol.mjs';

// Independent explicit REST fixture, not the product writer/QA expected encoder.
export function sessionPayloadFixture(index, options) {
    const id = `session-${index}`, queueId = `queue-${index}`;
    const date = index ? '2026-12-11T12:04:00.000Z' : '2026-12-11T12:00:01.000Z';
    const marker = `codexLiveQaRun:${options.runId}:4`;
    const label = index ? `QA ${options.runId} 4` : `Codex QA ${options.runId}`;
    const raw = {
        name: `projects/gymm-178fb/databases/(default)/documents/users/${PRIMARY_UID}/sesiones_entrenamiento/${id}`,
        createTime: '2026-11-28T10:00:00.123456Z', updateTime: '2026-11-28T10:00:00.123456Z',
        fields: {
            userId: { stringValue: PRIMARY_UID }, sessionId: { stringValue: id },
            nombreEntrenamiento: { stringValue: label }, pesoUsuario: { nullValue: null }, fecha: { timestampValue: date },
            ejercicios: { arrayValue: { values: index ? [{ mapValue: { fields: { notasEjercicio: { stringValue: marker } } } }] : [
                { mapValue: { fields: {
                    modoEjecucion: { stringValue: 'pulley' }, tipoCarga: { stringValue: 'external' },
                    sets: { arrayValue: { values: [{ mapValue: { fields: {
                        peso: { doubleValue: 50.5 }, reps: { integerValue: '8' },
                        rawVariant: { mapValue: { fields: { hand: { stringValue: 'left' }, zero: { doubleValue: '-0' } } } },
                    } } }] } },
                } } },
                { mapValue: { fields: { tipoEjercicio: { stringValue: 'cardio' }, objetivoDuracion: { stringValue: '05:00' },
                    duracionReal: { doubleValue: 61.5 }, notasEjercicio: { stringValue: 'measured versus goal' } } } },
            ] } },
            future: { mapValue: { fields: {
                nil: { nullValue: null }, text: { stringValue: '01.00' }, empty: { mapValue: {} },
                leaves: { arrayValue: { values: [{ booleanValue: false }, { integerValue: '0' }, { doubleValue: '-0' },
                    { mapValue: { fields: { nested: { arrayValue: { values: [{ integerValue: '1' }, { stringValue: '1' }, { nullValue: null }] } } } } }] } },
                tags: { mapValue: { fields: { $integer: { stringValue: '9007199254740993' }, $timestamp: { stringValue: '2026-11-28T00:00:00.123456789Z' } } } },
            } } },
        },
    };
    const sessionData = {
        userId: PRIMARY_UID, sessionId: id, nombreEntrenamiento: label, pesoUsuario: null, fechaIso: date,
        ejercicios: index ? [{ notasEjercicio: marker }] : [
            { modoEjecucion: 'pulley', tipoCarga: 'external', sets: [{ peso: 50.5, reps: 8, rawVariant: { hand: 'left', zero: -0 } }] },
            { tipoEjercicio: 'cardio', objetivoDuracion: '05:00', duracionReal: 61.5, notasEjercicio: 'measured versus goal' },
        ],
        future: { nil: null, text: '01.00', empty: {}, leaves: [false, 0, -0, { nested: [1, '1', null] }],
            tags: { $integer: '9007199254740993', $timestamp: '2026-11-28T00:00:00.123456789Z' } },
    };
    if (index) { sessionData.quickLog = { source: 'quick_log' }; raw.fields.quickLog = { mapValue: { fields: { source: { stringValue: 'quick_log' } } } }; }
    else { sessionData.routineId = `codex-live-qa-${options.runId}`; raw.fields.routineId = { stringValue: sessionData.routineId }; }
    const entry = { id: queueId, ownerId: PRIMARY_UID, timestamp: 1234 + index,
        descriptor: { type: index ? 'quicklog.save' : 'session.save', payload: { userId: PRIMARY_UID, sessionId: id, sessionData } } };
    const captured = sessionProofCodec().capture(entry, PRIMARY_UID);
    const metadata = { id: queueId, type: entry.descriptor.type, owner: 'primary', status: 'pending', timestamp: entry.timestamp,
        sessionId: id, sessionFechaIso: date, sessionPayloadHash: hashSessionProof(captured.payload), sessionExpectedHash: hashSessionProof(captured.expectedServer) };
    const proof = sealSessionIntent(captured, metadata, PRIMARY_UID);
    const { fechaIso, ...rest } = sessionData;
    return { entry, captured, proof, metadata, raw, row: { id, data: { ...rest, fecha: { $timestamp: fechaIso } } } };
}

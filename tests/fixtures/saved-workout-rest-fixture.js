import { savedWorkoutDocument } from './saved-workout-fixture.js';
import { encodeEditDocument } from '../../js/utils/saved-workout-wire.js';

// Independent, deterministic loopback CAS fixture. It is not a substitute for
// the real security-rules emulator or for end-user production verification.
export function createSavedWorkoutRestFixture({ uid = 'mock-user-1' } = {}) {
    const root = 'projects/gymm-178fb/databases/(default)/documents';
    const user = `${root}/users/${uid}`;
    const documents = new Map();
    let clock = 0;
    const time = () => `2026-11-20T12:00:${String(++clock).padStart(2, '0')}.123456Z`;
    const clone = value => (value ? JSON.parse(JSON.stringify(value)) : null);
    const put = (name, fields) => documents.set(name, { name, fields: clone(fields), updateTime: time() });
    const string = stringValue => ({ stringValue });
    put(`${root}/runtime_config/saved_edit_protocol`, {
        version: { integerValue: '1' },
        epoch: string('gym-saved-edit-v1'),
    });
    put(`${root}/runtime_config/sync_protocol`, {
        version: { integerValue: '1' },
        epoch: string('gym-sync-v1-2026-11'),
    });
    put(`${user}/app_data/sync_protocol`, { version: { integerValue: '1' }, epoch: string('gym-sync-v1-2026-11') });
    put(`${user}/app_data/session_revision`, { revision: { integerValue: '0' }, lastSessionId: { nullValue: null } });
    put(`${user}/sesiones_entrenamiento/s1`, encodeEditDocument(savedWorkoutDocument(uid)).fields);
    const response = (status, value) => ({ status, body: value });
    const failed = (status, code) => response(status, { error: { status: code } });
    const same = (a, b) => JSON.stringify(a) === JSON.stringify(b);
    const preserved = fields =>
        Object.fromEntries(
            Object.entries(fields).filter(([key]) => !['nombreEntrenamiento', 'notas', 'ejercicios'].includes(key))
        );
    return {
        uid,
        documents,
        writes: [],
        mode: 'normal',
        get session() {
            return clone(documents.get(`${user}/sesiones_entrenamiento/s1`));
        },
        get revision() {
            return Number(documents.get(`${user}/app_data/session_revision`).fields.revision.integerValue);
        },
        remote({ label, notes, remove = false } = {}) {
            const name = `${user}/sesiones_entrenamiento/s1`;
            const current = documents.get(name);
            if (remove) documents.delete(name);
            else
            {put(name, {
                ...current.fields,
                ...(label ? { nombreEntrenamiento: string(label) } : {}),
                ...(notes ? { notas: string(notes) } : {}),
            });}
            put(`${user}/app_data/session_revision`, {
                revision: { integerValue: String(this.revision + 1) },
                lastSessionId: string('s1'),
            });
        },
        handle(url, options) {
            const parsed = new URL(url);
            const name = parsed.pathname.slice('/v1/'.length).split('/').map(decodeURIComponent).join('/');
            if (options.headers.Authorization !== 'Bearer synthetic-request-only')
            {return failed(401, 'UNAUTHENTICATED');}
            if (
                !name.startsWith(user + '/') &&
                !name.startsWith(root + '/runtime_config/') &&
                name !== root + ':commit'
            )
            {return failed(403, 'PERMISSION_DENIED');}
            if (this.mode === 'unavailable') return failed(503, 'UNAVAILABLE');
            if (options.method !== 'POST')
            {return documents.has(name) ? response(200, clone(documents.get(name))) : failed(404, 'NOT_FOUND');}
            if (name !== root + ':commit') return failed(400, 'INVALID_ARGUMENT');
            const body = JSON.parse(options.body);
            const writes = body.writes;
            this.writes.push(clone(body));
            if (!Array.isArray(writes) || ![1, 4].includes(writes.length)) return failed(400, 'INVALID_ARGUMENT');
            for (const write of writes) {
                const current = documents.get(write.update?.name);
                const precondition = write.currentDocument;
                if (!write.update?.name.startsWith(user + '/') || !precondition)
                {return failed(403, 'PERMISSION_DENIED');}
                if (
                    (precondition.exists === false && current) ||
                    (precondition.updateTime && current?.updateTime !== precondition.updateTime)
                )
                {return failed(409, 'FAILED_PRECONDITION');}
                if (write.update.name.includes('/session_edits/') && current) return failed(409, 'ALREADY_EXISTS');
            }
            if (writes.length === 4) {
                const [session, counter, head, receipt] = writes.map(write => write.update);
                const before = documents.get(session.name);
                if (
                    !before ||
                    !same(preserved(before.fields), preserved(session.fields)) ||
                    session.name !== `${user}/sesiones_entrenamiento/s1` ||
                    counter.fields.revision.integerValue !== String(this.revision + 1) ||
                    counter.fields.lastSessionId.stringValue !== 's1' ||
                    head.fields.lastOperationId.stringValue !== receipt.fields.operationId.stringValue ||
                    receipt.fields.revision.integerValue !== counter.fields.revision.integerValue
                )
                {return failed(403, 'PERMISSION_DENIED');}
            }
            const writeResults = writes.map(write => {
                put(write.update.name, write.update.fields);
                return { updateTime: documents.get(write.update.name).updateTime };
            });
            if (this.mode === 'corrupt-unknown' && writes.length === 4)
            {delete documents.get(writes[0].update.name).fields.unknown;}
            return response(200, { writeResults, commitTime: writeResults.at(-1).updateTime });
        },
    };
}
